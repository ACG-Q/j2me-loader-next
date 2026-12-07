package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.fragment.app.FragmentManager;

import java.io.File;

import ru.playsoftware.j2meloader.applist.AppItem;
import ru.playsoftware.j2meloader.config.Config;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;

import ru.woesss.j2me.installer.BatchInstallerDialog;
import ru.woesss.j2me.installer.InstallerDialog;

/**
 * 在线条目落地：排队下载 -> 交给现有安装器。
 *
 * 能这么省事的原因：
 * - InstallerDialog.newInstance(Uri) / BatchInstallerDialog.newInstance(List<Uri>) 都是 public；
 * - AppInstaller 走 FileUtils.getFileForUri，而该方法对 file:// 原样返回文件，不再 copy；
 * - 所以下载完成后直接 Uri.fromFile(jar) 就能复用整套 manifest 解析、图标提取、重名合并逻辑。
 */
public final class OnlineInstaller {

	private OnlineInstaller() {}

	public static DownloadRecord enqueue(Context context, OnlineGame game, String baseUrl) {
		return DownloadCenter.get(context).enqueue(game, baseUrl);
	}

	public static void enqueueAll(Context context, List<OnlineGame> games, String baseUrl) {
		DownloadCenter.get(context).enqueueAll(games, baseUrl);
	}

	public static void showInstallDialog(FragmentManager fm, File jar) {
		if (jar == null || !DownloadCenter.isUsableJar(jar)) {
			return;
		}
		InstallerDialog.newInstance(Uri.fromFile(jar)).show(fm, "installer");
	}

	public static void showInstallDialog(FragmentManager fm, List<File> jars) {
		if (jars == null || jars.isEmpty()) {
			return;
		}
		List<Uri> uris = new ArrayList<>(jars.size());
		for (File jar : jars) {
			if (DownloadCenter.isUsableJar(jar)) {
				uris.add(Uri.fromFile(jar));
			}
		}
		if (uris.isEmpty()) {
			return;
		}
		if (uris.size() == 1) {
			InstallerDialog.newInstance(uris.get(0)).show(fm, "installer");
		} else {
			BatchInstallerDialog.newInstance(uris).show(fm, "installer");
		}
	}

	/**
	 * 新安装时用在线库里的标题作为模拟器中的本地名字。
	 * 只对"在线下载的包"生效：从缓存文件名 &lt;id&gt;.jar 反推来源 id，再查下载队列里记下的标题。
	 *
	 * @return 在线标题；不是在线包或查不到时返回 null
	 */
	public static String onlineTitleFor(Context context, File srcJar) {
		if (context == null || srcJar == null) {
			return null;
		}
		String name = srcJar.getName();
		if (!name.toLowerCase().endsWith(".jar")) {
			return null;
		}
		String id = name.substring(0, name.length() - 4);
		if (id.isEmpty()) {
			return null;
		}
		DownloadRecord record = DownloadCenter.get(context).find(id);
		if (record == null || record.title == null || record.title.trim().isEmpty()) {
			return null;
		}
		return record.title;
	}

	private static final String PREF_INSTALLED = "online_installed";
	private static final String KEY_INSTALLED = "id_to_dir";

	/**
	 * 在线游戏安装成功后记一笔 id → 安装目录，用于在线列表回显“已下载”。
	 * 来源 id 从缓存文件名 &lt;id&gt;.jar 反推，只对在线下载的包生效。
	 */
	public static void rememberInstalled(Context context, File srcJar, String appDir) {
		if (context == null || srcJar == null || appDir == null) {
			return;
		}
		String name = srcJar.getName();
		if (!name.toLowerCase().endsWith(".jar")) {
			return;
		}
		String id = name.substring(0, name.length() - 4);
		if (id.isEmpty()) {
			return;
		}
		SharedPreferences sp = context.getSharedPreferences(PREF_INSTALLED, Context.MODE_PRIVATE);
		Set<String> old = new HashSet<>(sp.getStringSet(KEY_INSTALLED,
				new HashSet<>()));
		// 同一个 id 可能重装到新目录，先清掉旧记录
		old.removeIf(v -> v != null && v.startsWith(id + '/'));
		old.add(id + '/' + appDir);
		sp.edit().putStringSet(KEY_INSTALLED, old).apply();
	}

	/** 安装目录里记录来源的小文件：id + 归一化 key，用来识别“同一个游戏”的重复条目 */
	public static final String MARK_FILE = "online_src";

	/** 标题/厂商/版本归一化后拼成的 key：全角半角、空格、大小写都不影响 */
	public static String gameKey(String title, String vendor, String version) {
		return normalize(title) + '|' + normalize(vendor) + '|' + normalize(version);
	}

	private static String normalize(String value) {
		if (value == null) {
			return "";
		}
		try {
			String n = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC);
			return n.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
		} catch (Exception e) {
			return value.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
		}
	}

	public static String gameKey(OnlineGame game) {
		return game == null ? "" : gameKey(game.title, game.vendor, game.version);
	}

	/** 安装成功时在 app 目录留一枚来源标记，重命名/移动后依然认得出是哪个在线条目 */
	public static void writeSourceMark(Context context, AppItem app, File srcJar) {
		if (context == null || app == null || srcJar == null) {
			return;
		}
		String name = srcJar.getName();
		if (!name.toLowerCase().endsWith(".jar")) {
			return;
		}
		String id = name.substring(0, name.length() - 4);
		if (id.isEmpty()) {
			return;
		}
		File dir = new File(Config.getAppDir(), app.getPath());
		if (!dir.isDirectory() && !dir.mkdirs()) {
			return;
		}
		String text = "id=" + id + '\n'
				+ "key=" + gameKey(app.getTitle(), app.getAuthor(), app.getVersion()) + '\n';
		try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(dir, MARK_FILE))) {
			out.write(text.getBytes("UTF-8"));
		} catch (Exception e) {
			android.util.Log.w("OnlineInstaller", "can't write " + MARK_FILE, e);
		}
	}

	/** 已安装的在线条目：来源 id 集合 + 内容 key 集合（key 用来兜住站点重复收录） */
	public static final class InstalledInfo {
		public final Set<String> ids = new HashSet<>();
		public final Set<String> keys = new HashSet<>();
	}

	public static InstalledInfo installedInfo(Context context) {
		InstalledInfo info = new InstalledInfo();
		info.ids.addAll(installedSourceIds(context));
		File appsDir = new File(Config.getAppDir());
		File[] dirs = appsDir.listFiles();
		if (dirs == null) {
			return info;
		}
		for (File dir : dirs) {
			if (dir == null || !dir.isDirectory()) {
				continue;
			}
			File mark = new File(dir, MARK_FILE);
			if (!mark.isFile()) {
				continue;
			}
			try {
				String[] lines = ru.playsoftware.j2meloader.util.FileUtils.getText(mark.getAbsolutePath())
						.split("\n");
				for (String line : lines) {
					if (line.startsWith("id=")) {
						String id = line.substring(3).trim();
						if (!id.isEmpty()) {
							info.ids.add(id);
						}
					} else if (line.startsWith("key=")) {
						String key = line.substring(4).trim();
						if (!key.isEmpty()) {
							info.keys.add(key);
						}
					}
				}
			} catch (Exception ignored) {
			}
		}
		return info;
	}

	/** 当前仍装着的在线游戏来源 id 集合（安装目录已被删掉的记录自动清理） */
	public static Set<String> installedSourceIds(Context context) {
		Set<String> result = new HashSet<>();
		if (context == null) {
			return result;
		}
		SharedPreferences sp = context.getSharedPreferences(PREF_INSTALLED, Context.MODE_PRIVATE);
		Set<String> raw = sp.getStringSet(KEY_INSTALLED, null);
		if (raw == null || raw.isEmpty()) {
			return result;
		}
		Set<String> kept = new HashSet<>();
		String appsDir = Config.getAppDir();
		for (String v : raw) {
			if (v == null) {
				continue;
			}
			int split = v.indexOf('/');
			if (split <= 0 || split == v.length() - 1) {
				continue;
			}
			String id = v.substring(0, split);
			String dir = v.substring(split + 1);
			if (new File(appsDir, dir).isDirectory()) {
				kept.add(v);
				result.add(id);
			}
		}
		if (!kept.equals(raw)) {
			sp.edit().putStringSet(KEY_INSTALLED, kept).apply();
		}
		return result;
	}

	/**
	 * 安装完成后清理。注意必须等 InstallerDialog 读走文件后再删，
	 * 所以调用点在 onActivityResult / 对话框 dismiss 之后，不要在 onCompleted 里直接删。
	 */
	public static void cleanup(File jar) {
		if (jar != null && jar.exists()) {
			//noinspection ResultOfMethodCallIgnored
			jar.delete();
		}
	}
}
