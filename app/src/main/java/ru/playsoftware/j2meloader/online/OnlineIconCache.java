package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import java.io.File;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.applist.AppIconLoader;

/**
 * 在线条目图标的磁盘缓存：先按 id 存一份 png 到 cacheDir/online/icon/，
 * 再交给 AppIconLoader 做采样解码与内存缓存 —— 两边共用同一套解码逻辑。
 */
public final class OnlineIconCache {

	private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "online-icon");
		t.setDaemon(true);
		return t;
	});
	private static final Set<String> IN_FLIGHT = Collections.synchronizedSet(new HashSet<>());
	private static final Handler MAIN = new Handler(Looper.getMainLooper());

	private OnlineIconCache() {}

	public static void load(Context context, ImageView view, String url, String id) {
		if (url == null || url.isEmpty() || id == null) {
			view.setImageResource(R.mipmap.ic_launcher);
			return;
		}
		final Context app = context.getApplicationContext();
		final File dir = new File(app.getCacheDir(), "online/icon");
		final File file = new File(dir, id + ".png");
		if (file.isFile() && file.length() > 0) {
			AppIconLoader.get(app).load(view, file.getAbsolutePath(), R.mipmap.ic_launcher);
			return;
		}
		view.setImageResource(R.mipmap.ic_launcher);
		if (!IN_FLIGHT.add(id)) {
			return;
		}
		POOL.execute(() -> {
			try {
				if (!dir.exists() && !dir.mkdirs()) {
					return;
				}
				Http.download(file, url, false, 15000, null);
			} catch (Exception ignored) {
				// 图标拿不到就用默认图标，不打断列表
			} finally {
				IN_FLIGHT.remove(id);
			}
			if (file.isFile() && file.length() > 0) {
				MAIN.post(() -> AppIconLoader.get(app)
						.load(view, file.getAbsolutePath(), R.mipmap.ic_launcher));
			}
		});
	}
}
