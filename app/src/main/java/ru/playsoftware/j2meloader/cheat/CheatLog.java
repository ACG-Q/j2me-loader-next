package ru.playsoftware.j2meloader.cheat;

import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 作弊面板的运行日志：内存环形缓冲 + 一次性落盘。
 * <p>
 * 只在面板里记关键动作（扫描命中、收藏建立、解析结果、写入结果），
 * 目的是让用户把日志复制出来发给开发者定位问题，不参与任何作弊逻辑。
 */
public final class CheatLog {

	private static final String TAG = "CheatLog";
	private static final int MAX_LINES = 1500;
	public static final String FILE = "/cheat.log";

	private static final List<String> LINES = new ArrayList<>();
	private static final SimpleDateFormat TIME =
			new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

	private CheatLog() {
	}

	public static void i(String msg) {
		String line = TIME.format(new Date()) + " " + msg;
		synchronized (LINES) {
			if (LINES.size() >= MAX_LINES) {
				LINES.remove(0);
			}
			LINES.add(line);
		}
	}

	/** 需要参数时才用的重载，避免到处拼字符串 */
	public static void i(String fmt, Object... args) {
		try {
			i(String.format(Locale.US, fmt, args));
		} catch (RuntimeException e) {
			i(fmt);
		}
	}

	public static String dump() {
		synchronized (LINES) {
			if (LINES.isEmpty()) {
				return "(日志为空：先搜一次，再收藏一次，再改一次值)";
			}
			StringBuilder sb = new StringBuilder(LINES.size() * 60);
			for (String l : LINES) {
				sb.append(l).append('\n');
			}
			return sb.toString();
		}
	}

	public static void clear() {
		synchronized (LINES) {
			LINES.clear();
		}
	}

	/** 把日志落到游戏目录，方便开发者另行取走；失败不影响面板 */
	public static void save(String appDir) {
		if (appDir == null) {
			return;
		}
		try {
			File dir = new File(appDir + CheatConfig.DIR_NAME);
			if (!dir.exists() && !dir.mkdirs()) {
				return;
			}
			try (FileWriter w = new FileWriter(new File(dir, FILE))) {
				w.write(dump());
			}
		} catch (IOException | RuntimeException e) {
			Log.w(TAG, "save log failed", e);
		}
	}
}
