package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 待安装队列（进程级单例 + 持久化）。
 *
 * 为什么不用页面里的字段：下载完成时用户可能已经离开在线页、甚至 App 被系统回收，
 * 挂在 Fragment 上的 pending 会跟着销毁，下载好的 jar 就再也没人提示安装。
 */
public final class PendingInstalls {

	private static final String PREF = "online_pending_installs";
	private static final String KEY = "items";

	private PendingInstalls() {
	}

	private static SharedPreferences sp(Context context) {
		Context app = context.getApplicationContext();
		return (app != null ? app : context).getSharedPreferences(PREF, Context.MODE_PRIVATE);
	}

	/** 记一笔待安装：来源 id + 已下载好的 jar 路径 */
	public static synchronized void add(Context context, String id, String path) {
		if (context == null || id == null || path == null) {
			return;
		}
		SharedPreferences sp = sp(context);
		Set<String> raw = new HashSet<>(sp.getStringSet(KEY, new HashSet<>()));
		raw.removeIf(v -> v != null && v.startsWith(id + '\t'));
		raw.add(id + '\t' + path);
		sp.edit().putStringSet(KEY, raw).apply();
	}

	/** 安装成功或用户明确处理过之后移除 */
	public static synchronized void remove(Context context, String id) {
		if (context == null || id == null) {
			return;
		}
		SharedPreferences sp = sp(context);
		Set<String> raw = new HashSet<>(sp.getStringSet(KEY, new HashSet<>()));
		if (raw.removeIf(v -> v != null && v.startsWith(id + '\t'))) {
			sp.edit().putStringSet(KEY, raw).apply();
		}
	}

	/**
	 * 取走当前所有还能用的待安装项（清空队列）。
	 * 缓存 jar 已经不在了的条目直接丢弃，避免反复弹一个装不了的对话框。
	 */
	public static synchronized List<File> take(Context context) {
		List<File> files = new ArrayList<>();
		if (context == null) {
			return files;
		}
		SharedPreferences sp = sp(context);
		Set<String> raw = sp.getStringSet(KEY, null);
		if (raw == null || raw.isEmpty()) {
			return files;
		}
		for (String v : raw) {
			if (v == null) {
				continue;
			}
			int split = v.indexOf('\t');
			if (split <= 0 || split == v.length() - 1) {
				continue;
			}
			File file = new File(v.substring(split + 1));
			if (DownloadCenter.isUsableJar(file)) {
				files.add(file);
			}
		}
		sp.edit().remove(KEY).apply();
		return files;
	}

	public static synchronized int size(Context context) {
		if (context == null) {
			return 0;
		}
		Set<String> raw = sp(context).getStringSet(KEY, null);
		return raw == null ? 0 : raw.size();
	}
}
