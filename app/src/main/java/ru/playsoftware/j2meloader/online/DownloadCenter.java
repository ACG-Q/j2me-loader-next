package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.playsoftware.j2meloader.config.Config;
import ru.playsoftware.j2meloader.util.StorageDirs;
import ru.playsoftware.j2meloader.util.Constants;

/**
 * 下载队列。
 *
 * 设计取舍：
 * - 并发 2（jar 平均只有几十 KB，并发再高只会把站点惹毛）；
 * - 失败自动重试 1 次，指数退避 600ms；
 * - 支持 Range 续传，但**先探测 206**：站点实测不支持 Range（返回 200 全量），
 *   所以拿到 200 时必须截断重写，并把该 host 记进"不支持续传"黑名单，下次不再试探；
 * - 进度回调节流 120ms，避免 60KB 的小文件也刷几十次 UI；
 * - 队列持久化到 SharedPreferences，进程被杀后重新排队（正在下载的降级为排队）。
 *
 * 注意：这里没有前台 Service。App 被系统回收后下载会中断，重进应用会继续排队。
 */
public final class DownloadCenter {

	private static final String TAG = "DownloadCenter";

	public static final int STATE_QUEUED = 0;
	public static final int STATE_RUNNING = 1;
	public static final int STATE_DONE = 2;
	public static final int STATE_FAILED = 3;
	public static final int STATE_CANCELED = 4;

	private static final String PREF = "online_downloads";
	private static final String KEY_QUEUE = "queue_v1";
	private static final String KEY_NO_RANGE = "no_range_hosts";

	private static final int MAX_CONCURRENT = 2;
	private static final int MAX_ATTEMPTS = 2;
	private static final int TIMEOUT_MS = 30000;
	private static final long NOTIFY_INTERVAL_MS = 120;

	private static volatile DownloadCenter instance;

	public interface Listener {
		void onUpdate(DownloadRecord record);

		void onCompleted(DownloadRecord record, File file);
	}

	private final Context context;
	private final SharedPreferences prefs;
	private final Gson gson = new Gson();
	private final Object lock = new Object();
	private final Map<String, DownloadRecord> records = new LinkedHashMap<>();
	private final Set<String> cancelled = new HashSet<>();
	private final Set<String> noRangeHosts = new HashSet<>();
	private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
	private final Handler main = new Handler(Looper.getMainLooper());
	private final ExecutorService pool = Executors.newFixedThreadPool(MAX_CONCURRENT, r -> {
		Thread t = new Thread(r, "online-download");
		t.setDaemon(true);
		return t;
	});

	private DownloadCenter(Context context) {
		this.context = context.getApplicationContext();
		this.prefs = this.context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
		restore();
	}

	public static DownloadCenter get(Context context) {
		if (instance == null) {
			synchronized (DownloadCenter.class) {
				if (instance == null) {
					instance = new DownloadCenter(context);
				}
			}
		}
		return instance;
	}

	/**
	 * 下载目录，可在设置里切换。队列里的任务在入队时已记录绝对路径，
	 * 切换目录只影响之后新增的任务。
	 */
	public File downloadDir() {
		File dir = resolveDownloadDir(context);
		if (!dir.exists() && !dir.mkdirs()) {
			Log.w(TAG, "can't create " + dir + ", fallback to cache");
			dir = new File(context.getCacheDir(), "online");
			//noinspection ResultOfMethodCallIgnored
			dir.mkdirs();
		}
		return dir;
	}

	private static File resolveDownloadDir(Context context) {
		String mode = PreferenceManager.getDefaultSharedPreferences(context)
				.getString(Constants.PREF_DOWNLOAD_DIR, "app");
		if ("emulator".equals(mode)) {
			return new File(Config.getEmulatorDir(), "Download");
		}
		if ("custom".equals(mode)) {
			String custom = PreferenceManager.getDefaultSharedPreferences(context)
					.getString(Constants.PREF_DOWNLOAD_DIR_CUSTOM, null);
			if (custom != null && !custom.isEmpty()) {
				return new File(custom);
			}
			Log.w(TAG, "custom download dir is empty, fallback to app folder");
		}
		if ("public".equals(mode)) {
			// 公共目录真能写才用：Android 11+ 靠“所有文件访问”，10 分区存储直接不行
			if (StorageDirs.canWritePublic(context)) {
				return new File(Environment.getExternalStoragePublicDirectory(
						Environment.DIRECTORY_DOWNLOADS), "J2ME-Loader");
			}
			Log.w(TAG, "public downloads needs all-files access, fallback to app folder");
		}
		File external = context.getExternalFilesDir("Download");
		return external != null ? external : new File(context.getFilesDir(), "Download");
	}

	public void addListener(Listener listener) {
		if (listener != null && !listeners.contains(listener)) {
			listeners.add(listener);
		}
	}

	public void removeListener(Listener listener) {
		listeners.remove(listener);
	}

	public List<DownloadRecord> snapshot() {
		synchronized (lock) {
			return new ArrayList<>(records.values());
		}
	}

	public DownloadRecord find(String id) {
		synchronized (lock) {
			return records.get(id);
		}
	}

	public File fileOf(DownloadRecord record) {
		return record == null ? null : new File(record.path);
	}

	/** 已经在队列里（或已完成）就直接返回旧记录，避免重复下载 */
	public DownloadRecord enqueue(OnlineGame game, String baseUrl) {
		if (game == null) {
			throw new IllegalArgumentException("game == null");
		}
		final String jarUrl = Http.resolve(baseUrl, game.jarUrl);
		if (jarUrl == null || jarUrl.isEmpty()) {
			throw new IllegalArgumentException("条目缺少 jar 地址: " + game.title);
		}
		final String id = (game.id != null && !game.id.isEmpty())
				? game.id : String.valueOf(game.stableId());

		DownloadRecord record;
		synchronized (lock) {
			DownloadRecord existing = records.get(id);
			if (existing != null && (existing.isActive() || existing.state == STATE_DONE)) {
				return existing;
			}
			record = new DownloadRecord();
			record.id = id;
			record.title = game.title == null ? id : game.title;
			record.url = jarUrl;
			record.path = new File(downloadDir(), id + ".jar").getAbsolutePath();
			record.state = STATE_QUEUED;
			record.updatedAt = System.currentTimeMillis();
			records.put(id, record);
			cancelled.remove(id);
			persistLocked();
		}
		notifyUpdate(record);
		start(record);
		return record;
	}

	public void enqueueAll(List<OnlineGame> games, String baseUrl) {
		if (games == null) {
			return;
		}
		for (OnlineGame game : games) {
			try {
				enqueue(game, baseUrl);
			} catch (IllegalArgumentException e) {
				Log.w(TAG, "skip " + game, e);
			}
		}
	}

	public void cancel(String id) {
		DownloadRecord record;
		synchronized (lock) {
			record = records.get(id);
			if (record == null || !record.isActive()) {
				return;
			}
			cancelled.add(id);
			record.state = STATE_CANCELED;
			record.updatedAt = System.currentTimeMillis();
			persistLocked();
		}
		notifyUpdate(record);
	}

	public void retry(String id) {
		DownloadRecord record;
		synchronized (lock) {
			record = records.get(id);
			if (record == null) {
				return;
			}
			record.state = STATE_QUEUED;
			record.error = null;
			record.attempts = 0;
			record.done = 0;
			record.total = -1;
			record.updatedAt = System.currentTimeMillis();
			cancelled.remove(id);
			persistLocked();
		}
		notifyUpdate(record);
		start(record);
	}

	/** 暂停 = 取消当前所有进行中的任务，之后可以逐个或全部重试 */
	public void pauseAll() {
		List<DownloadRecord> active = new ArrayList<>();
		synchronized (lock) {
			for (DownloadRecord r : records.values()) {
				if (r.isActive()) {
					active.add(r);
				}
			}
		}
		for (DownloadRecord r : active) {
			cancel(r.id);
		}
	}

	/** 删除一条记录：进行中的先取消，已完成的同时删掉文件 */
	public void remove(String id) {
		DownloadRecord record;
		synchronized (lock) {
			record = records.get(id);
			if (record == null) {
				return;
			}
			if (record.isActive()) {
				cancelled.add(id);
			}
			records.remove(id);
			persistLocked();
		}
		if (record.state == STATE_DONE) {
			File file = new File(record.path);
			if (file.exists()) {
				//noinspection ResultOfMethodCallIgnored
				file.delete();
			}
		}
	}

	public void retryAll() {
		List<String> failed = new ArrayList<>();
		synchronized (lock) {
			for (DownloadRecord r : records.values()) {
				if (r.state == STATE_FAILED || r.state == STATE_CANCELED) {
					failed.add(r.id);
				}
			}
		}
		for (String id : failed) {
			retry(id);
		}
	}

	public void clearFinished() {
		synchronized (lock) {
			List<String> remove = new ArrayList<>();
			for (DownloadRecord r : records.values()) {
				if (r.state == STATE_DONE || r.state == STATE_CANCELED || r.state == STATE_FAILED) {
					remove.add(r.id);
				}
			}
			for (String id : remove) {
				DownloadRecord r = records.remove(id);
				if (r != null && r.state == STATE_DONE) {
					File file = new File(r.path);
					if (file.exists()) {
						//noinspection ResultOfMethodCallIgnored
						file.delete();
					}
				}
			}
			persistLocked();
		}
	}

	private void start(final DownloadRecord record) {
		pool.execute(() -> runTask(record));
	}

	private void runTask(final DownloadRecord record) {
		if (cancelled.contains(record.id)) {
			return;
		}
		setState(record, STATE_RUNNING, null);
		final File dst = new File(record.path);
		final boolean allowResume;
		synchronized (lock) {
			allowResume = !noRangeHosts.contains(hostOf(record.url));
		}
		final long[] lastNotify = {0};
		IOException lastError = null;

		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			if (cancelled.contains(record.id)) {
				setState(record, STATE_CANCELED, null);
				return;
			}
			try {
				Http.DownloadResult result = Http.download(dst, record.url,
						allowResume && attempt == 1, TIMEOUT_MS, (done, total) -> {
							record.done = done;
							record.total = total;
							long now = System.currentTimeMillis();
							if (now - lastNotify[0] >= NOTIFY_INTERVAL_MS) {
								lastNotify[0] = now;
								notifyUpdate(record);
							}
						});
				if (result.rangeIgnored) {
					markNoRange(record.url);
				}
				if (!isUsableJar(dst)) {
					throw new IOException("下载内容不是有效 jar（" + dst.length() + " 字节）");
				}
				record.done = dst.length();
				if (record.total < record.done) {
					record.total = record.done;
				}
				record.attempts = attempt;
				setState(record, STATE_DONE, null);
				notifyCompleted(record, dst);
				return;
			} catch (IOException e) {
				lastError = e;
				record.attempts = attempt;
				Log.w(TAG, "attempt " + attempt + " failed: " + record.url, e);
				if (attempt < MAX_ATTEMPTS) {
					sleep(600L * attempt);
				}
			}
		}
		if (!cancelled.contains(record.id)) {
			setState(record, STATE_FAILED, lastError == null ? "unknown" : lastError.getMessage());
		}
	}

	private void setState(DownloadRecord record, int state, String error) {
		synchronized (lock) {
			record.state = state;
			record.error = error;
			record.updatedAt = System.currentTimeMillis();
			persistLocked();
		}
		notifyUpdate(record);
	}

	private void notifyUpdate(final DownloadRecord record) {
		syncService();
		if (listeners.isEmpty()) {
			return;
		}
		main.post(() -> {
			for (Listener listener : listeners) {
				listener.onUpdate(record);
			}
		});
	}

	/** 队里有活动任务就开前台服务（通知栏进度），空了就关掉 */
	private void syncService() {
		boolean active = false;
		synchronized (lock) {
			for (DownloadRecord r : records.values()) {
				if (r.isActive()) {
					active = true;
					break;
				}
			}
		}
		if (active) {
			DownloadService.start(context);
		} else {
			DownloadService.stop(context);
		}
	}

	private void notifyCompleted(final DownloadRecord record, final File file) {
		if (file == null) {
			return;
		}
		// 先落进全局待安装队列：此时用户可能已经离开在线页，监听器可能根本没人注册
		PendingInstalls.add(context, record.id, file.getAbsolutePath());
		// 前后台都发一条：前台时用户可能正切到别的 App，漏掉就再也提醒不到
		final int count = PendingInstalls.size(context);
		InstallNotifier.notifyReady(context, count);
		if (listeners.isEmpty()) {
			return;
		}
		main.post(() -> {
			for (Listener listener : listeners) {
				listener.onCompleted(record, file);
			}
		});
	}

	private void markNoRange(String url) {
		String host = hostOf(url);
		if (host == null) {
			return;
		}
		synchronized (lock) {
			if (noRangeHosts.add(host)) {
				prefs.edit().putStringSet(KEY_NO_RANGE, noRangeHosts).apply();
			}
		}
		Log.i(TAG, "host 不支持 Range，后续跳过续传: " + host);
	}

	private static String hostOf(String url) {
		try {
			return new URL(url).getHost();
		} catch (Exception e) {
			return null;
		}
	}

	private void persistLocked() {
		List<DownloadRecord> list = new ArrayList<>(records.values());
		prefs.edit().putString(KEY_QUEUE, gson.toJson(list)).apply();
	}

	private void restore() {
		Set<String> noRange = prefs.getStringSet(KEY_NO_RANGE, null);
		if (noRange != null) {
			synchronized (lock) {
				noRangeHosts.addAll(noRange);
			}
		}
		String json = prefs.getString(KEY_QUEUE, null);
		if (json == null) {
			return;
		}
		List<DownloadRecord> list = null;
		try {
			Type type = new TypeToken<List<DownloadRecord>>() {
			}.getType();
			list = gson.fromJson(json, type);
		} catch (Exception e) {
			Log.w(TAG, "restore failed", e);
		}
		if (list == null) {
			return;
		}
		List<DownloadRecord> toResume = new ArrayList<>();
		synchronized (lock) {
			for (DownloadRecord r : list) {
				if (r == null || r.id == null || r.url == null || r.path == null) {
					continue;
				}
				if (r.state == STATE_RUNNING) {
					r.state = STATE_QUEUED;
				}
				if (r.state == STATE_DONE) {
					File file = new File(r.path);
					if (!isUsableJar(file)) {
						continue; // 缓存被系统清掉了，直接丢弃
					}
					r.done = file.length();
					r.total = file.length();
				}
				records.put(r.id, r);
				if (r.state == STATE_QUEUED) {
					toResume.add(r);
				}
			}
		}
		// 上次没下完的继续排队
		for (DownloadRecord r : toResume) {
			start(r);
		}
	}

	/** zip 魔数校验：PK\x03\x04 */
	public static boolean isUsableJar(File file) {
		if (file == null || !file.isFile() || file.length() < 4) {
			return false;
		}
		try (InputStream in = new FileInputStream(file)) {
			return in.read() == 0x50 && in.read() == 0x4B
					&& in.read() == 0x03 && in.read() == 0x04;
		} catch (IOException e) {
			return false;
		}
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
