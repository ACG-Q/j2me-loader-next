package ru.playsoftware.j2meloader.crashes;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import ru.playsoftware.j2meloader.BuildConfig;

/**
 * 崩溃兜底：写堆栈 -> 立刻拉起独立进程的崩溃页 -> 结束当前进程。
 *
 * 崩溃页跑在 ":crash" 进程里，所以主进程主线程已经死掉也照样能显示；
 * 用独立进程的另一个好处是这里可以安全地做文件读写，不会再次触发同一个崩溃。
 */
public final class CrashLog {

	private static final String TAG = "CrashLog";
	private static final String FILE_NAME = "crash_last.txt";
	/**
	 * “这份崩溃已经展示过”的标记文件。用文件而不是 SharedPreferences：
	 * 崩溃页在 :crash 进程写，主进程读，SP 的多进程缓存会读到旧值，文件不会。
	 */
	private static final String MARK_FILE = "crash_shown.txt";

	private CrashLog() {
	}

	public static void install(final Context appContext) {
		Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
			try {
				String trace = describe(thread, throwable);
				write(appContext, trace);
				Log.e(TAG, "uncaught exception on " + thread.getName(), throwable);
				Intent intent = new Intent(appContext, CrashViewActivity.class);
				intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
						| Intent.FLAG_ACTIVITY_CLEAR_TASK
						| Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
				appContext.startActivity(intent);
				// 给独立进程一点启动时间，再结束自己；否则系统会在 handler 返回后直接杀掉
				Thread.sleep(1200);
			} catch (Throwable ignored) {
				// 兜底里再出错就什么都不做
			}
			Process.killProcess(Process.myPid());
			System.exit(10);
		});
	}

	public static void save(Context context, Throwable throwable) {
		try {
			write(context, describe(Thread.currentThread(), throwable));
		} catch (Throwable ignored) {
		}
	}

	public static String describe(Throwable throwable) {
		return describe(Thread.currentThread(), throwable);
	}

	private static String describe(Thread thread, Throwable throwable) {
		StringWriter sw = new StringWriter();
		PrintWriter pw = new PrintWriter(sw);
		String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
		pw.println("time: " + time);
		pw.println("thread: " + (thread == null ? "unknown" : thread.getName()));
		pw.println("app: " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
		pw.println("device: " + Build.MANUFACTURER + " " + Build.MODEL
				+ " / Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
		pw.println("exception: " + throwable.getClass().getName());
		String message = throwable.getMessage();
		pw.println("message: " + (message == null ? "" : message.replace('\n', ' ')));
		pw.println();
		Throwable cause = throwable;
		while (cause != null) {
			cause.printStackTrace(pw);
			cause = cause.getCause();
			if (cause != null) {
				pw.println("Caused by: " + cause);
			}
		}
		pw.flush();
		int max = 120_000;
		String text = sw.toString();
		return text.length() <= max ? text : text.substring(0, max) + "\n…（堆栈过长已截断）";
	}

	private static void write(Context context, String trace) throws IOException {
		write(context, FILE_NAME, trace);
	}

	private static void write(Context context, String fileName, String text) throws IOException {
		try (FileOutputStream fos = new FileOutputStream(new File(context.getFilesDir(), fileName))) {
			fos.write(text.getBytes(StandardCharsets.UTF_8));
		}
	}

	public static String read(Context context) {
		return readFile(new File(context.getFilesDir(), FILE_NAME));
	}

	public static void clear(Context context) {
		File file = new File(context.getFilesDir(), FILE_NAME);
		if (file.exists()) {
			//noinspection ResultOfMethodCallIgnored
			file.delete();
		}
		//noinspection ResultOfMethodCallIgnored
		new File(context.getFilesDir(), MARK_FILE).delete();
	}

	/** 崩溃页是否已经展示过当前这份记录（用文件修改时间比对，跨进程一致） */
	public static boolean isShown(Context context) {
		File file = new File(context.getFilesDir(), FILE_NAME);
		if (!file.isFile()) {
			return true;
		}
		String text = readFile(new File(context.getFilesDir(), MARK_FILE));
		if (text == null) {
			return false;
		}
		try {
			return Long.parseLong(text.trim()) == file.lastModified();
		} catch (Exception e) {
			return false;
		}
	}

	/** 记录“这份崩溃已经给用户看过”，下次启动不再重复弹 */
	public static void markShown(Context context) {
		File file = new File(context.getFilesDir(), FILE_NAME);
		if (!file.isFile()) {
			return;
		}
		try {
			write(context, MARK_FILE, String.valueOf(file.lastModified()));
		} catch (Exception ignored) {
		}
	}

	/** 从记录里取某个 "key: value" 行，读不到返回 "" */
	public static String field(String trace, String key) {
		if (trace == null || key == null) {
			return "";
		}
		String prefix = key + ":";
		String[] lines = trace.split("\n");
		for (String line : lines) {
			if (line.startsWith(prefix)) {
				return line.substring(prefix.length()).trim();
			}
		}
		return "";
	}

	/** 旧记录没有 exception: 行时的兜底：从堆栈里找第一行异常类名 */
	public static String exceptionLine(String trace) {
		String fromField = field(trace, "exception");
		if (!fromField.isEmpty()) {
			String message = field(trace, "message");
			return message.isEmpty() ? fromField : fromField + ": " + message;
		}
		if (trace == null) {
			return "";
		}
		for (String line : trace.split("\n")) {
			String trimmed = line.trim();
			if (trimmed.isEmpty() || trimmed.startsWith("at ") || trimmed.startsWith("…")) {
				continue;
			}
			if (trimmed.contains("Exception") || trimmed.contains("Error")) {
				return trimmed;
			}
		}
		return "";
	}

	public static String readFile(File file) {
		try {
			if (!file.exists()) {
				return null;
			}
			byte[] data = new byte[(int) file.length()];
			try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
				int read = in.read(data);
				if (read <= 0) {
					return null;
				}
			}
			return new String(data, StandardCharsets.UTF_8);
		} catch (Exception e) {
			return null;
		}
	}
}
