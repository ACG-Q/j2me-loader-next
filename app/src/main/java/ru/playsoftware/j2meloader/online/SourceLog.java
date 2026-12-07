package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 源脚本的运行日志：host.log()、每次 host.net() 的请求与结果、脚本异常。
 * 每个源一份文件，落在 filesDir/source-logs，超过 64KB 就丢掉前半段。
 *
 * 写日志不会抛异常给脚本 —— 调试信息不能反过来影响正常运行。
 */
public final class SourceLog {

	private static final String TAG = "SourceLog";
	private static final String DIR_NAME = "source-logs";
	private static final long MAX_BYTES = 64 * 1024;
	private static final Object LOCK = new Object();
	private static final SimpleDateFormat TIME =
			new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

	private SourceLog() {
	}

	public static void append(Context context, String sourceId, String message) {
		if (context == null || message == null) {
			return;
		}
		String text = TIME.format(new Date()) + "  " + message + '\n';
		synchronized (LOCK) {
			try {
				File file = fileOf(context, sourceId);
				if (file.length() > MAX_BYTES) {
					truncate(file);
				}
				try (FileOutputStream out = new FileOutputStream(file, true)) {
					out.write(text.getBytes("UTF-8"));
				}
			} catch (IOException e) {
				Log.w(TAG, "can't write log for " + sourceId, e);
			}
		}
	}

	public static String read(Context context, String sourceId) {
		if (context == null) {
			return "";
		}
		synchronized (LOCK) {
			if (sourceId != null) {
				return readFile(fileOf(context, sourceId), null);
			}
			File dir = dirOf(context);
			File[] files = dir.listFiles();
			if (files == null) {
				return "";
			}
			List<File> ordered = new ArrayList<>();
			for (File f : files) {
				if (f != null && f.isFile()) {
					ordered.add(f);
				}
			}
			java.util.Collections.sort(ordered, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
			StringBuilder sb = new StringBuilder();
			for (File f : ordered) {
				sb.append("=== ").append(f.getName()).append(" ===\n");
				sb.append(readFile(f, null));
			}
			return sb.toString();
		}
	}

	public static void clear(Context context, String sourceId) {
		if (context == null) {
			return;
		}
		synchronized (LOCK) {
			if (sourceId != null) {
				//noinspection ResultOfMethodCallIgnored
				fileOf(context, sourceId).delete();
				return;
			}
			File[] files = dirOf(context).listFiles();
			if (files == null) {
				return;
			}
			for (File f : files) {
				//noinspection ResultOfMethodCallIgnored
				f.delete();
			}
		}
	}

	/** 方便调试页展示：日志是否为空 */
	public static boolean isEmpty(Context context, String sourceId) {
		return read(context, sourceId).trim().isEmpty();
	}

	private static String readFile(File file, String ignored) {
		if (!file.isFile()) {
			return "";
		}
		try {
			return ru.playsoftware.j2meloader.util.FileUtils.getText(file.getAbsolutePath());
		} catch (Exception e) {
			return "";
		}
	}

	private static void truncate(File file) {
		try {
			String text = ru.playsoftware.j2meloader.util.FileUtils.getText(file.getAbsolutePath());
			int keep = text.length() / 2;
			int start = text.indexOf('\n', keep);
			if (start < 0) {
				start = keep;
			}
			try (FileOutputStream out = new FileOutputStream(file)) {
				out.write(("…（更早的日志已省略）\n"
						+ text.substring(start)).getBytes("UTF-8"));
			}
		} catch (Exception ignored) {
		}
	}

	private static File dirOf(Context context) {
		File dir = new File(context.getFilesDir(), DIR_NAME);
		if (!dir.isDirectory() && !dir.mkdirs()) {
			Log.w(TAG, "can't create " + dir);
		}
		return dir;
	}

	private static File fileOf(Context context, String sourceId) {
		String name = sourceId == null || sourceId.trim().isEmpty()
				? "unknown" : sourceId.trim().replaceAll("[^A-Za-z0-9_.\\-]", "_");
		return new File(dirOf(context), name + ".log");
	}

	/** 供 JsHostBridge 用：一次运行内多次调用不会重复建文件 */
	public static void log(Context context, String sourceId, String message) {
		append(context, sourceId, message);
	}
}
