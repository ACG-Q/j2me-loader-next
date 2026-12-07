package ru.playsoftware.j2meloader.applist;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.playsoftware.j2meloader.R;

/**
 * 图标加载器：采样解码 + 内存缓存 + 后台线程。
 *
 * 原来的写法是 Drawable.createFromPath(path)，每绑一次就把 PNG 按原始尺寸整张解出来。
 * 网格模式下 300+ 个条目滚动会把一堆全尺寸位图压在堆上，中低端机必 OOM。
 * 这里按控件实际像素的 2 倍采样，并用 LruCache 按字节数记账。
 */
public final class AppIconLoader {

	private static final int FALLBACK_SIZE_DP = 96;

	private static volatile AppIconLoader instance;

	private final LruCache<String, Bitmap> cache;
	private final ExecutorService pool;
	private final Handler main = new Handler(Looper.getMainLooper());

	private AppIconLoader() {
		int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
		int cacheKb = maxKb / 8;
		cache = new LruCache<String, Bitmap>(cacheKb) {
			@Override
			protected int sizeOf(String key, Bitmap value) {
				return value.getAllocationByteCount() / 1024;
			}
		};
		pool = Executors.newFixedThreadPool(2, r -> {
			Thread t = new Thread(r, "app-icon");
			t.setDaemon(true);
			return t;
		});
	}

	public static AppIconLoader get(Context context) {
		if (instance == null) {
			synchronized (AppIconLoader.class) {
				if (instance == null) {
					instance = new AppIconLoader();
				}
			}
		}
		return instance;
	}

	public void load(ImageView target, String path, int fallbackRes) {
		if (path == null || path.isEmpty()) {
			target.setTag(R.id.app_icon_tag, null);
			target.setImageResource(fallbackRes);
			return;
		}
		// 用 tag 记住本次请求，复用时丢弃过期回调
		target.setTag(R.id.app_icon_tag, path);
		final int reqPx = requestSizePx(target);
		final String key = path + '#' + reqPx;

		Bitmap cached = cache.get(key);
		if (cached != null) {
			target.setImageBitmap(cached);
			return;
		}
		target.setImageResource(fallbackRes);
		pool.execute(() -> {
			Bitmap bitmap = decodeSampled(path, reqPx);
			if (bitmap == null) {
				return;
			}
			cache.put(key, bitmap);
			main.post(() -> {
				Object tag = target.getTag(R.id.app_icon_tag);
				if (path.equals(tag)) {
					target.setImageBitmap(bitmap);
				}
			});
		});
	}

	public void clear() {
		cache.evictAll();
	}

	private static int requestSizePx(ImageView view) {
		int width = view.getLayoutParams() != null ? view.getLayoutParams().width : 0;
		if (width <= 0) {
			width = view.getWidth();
		}
		if (width <= 0) {
			width = (int) (FALLBACK_SIZE_DP * view.getResources().getDisplayMetrics().density);
		}
		return width * 2;
	}

	private static Bitmap decodeSampled(String path, int reqPx) {
		try {
			BitmapFactory.Options bounds = new BitmapFactory.Options();
			bounds.inJustDecodeBounds = true;
			BitmapFactory.decodeFile(path, bounds);
			if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
				return null;
			}
			int sample = 1;
			while (bounds.outWidth / (sample * 2) >= reqPx) {
				sample *= 2;
			}
			BitmapFactory.Options opts = new BitmapFactory.Options();
			opts.inSampleSize = sample;
			opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
			return BitmapFactory.decodeFile(path, opts);
		} catch (OutOfMemoryError | Exception e) {
			return null;
		}
	}
}
