package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 游戏库数据缓存：分类树 + 搜索结果第一页。
 *
 * 目的不是"离线优先"，而是让游戏库打开即有内容、切分类不闪白：
 * 命中缓存先渲染，同时照常请求网络，回来后原地替换。
 * 强制刷新（顶栏刷新按钮）会清空缓存后重新请求。
 *
 * 只缓存第一页，避免文件无限增长；key 里带源 id，换源不会串数据。
 */
public final class OnlineCache {
	private static final String TAG = "OnlineCache";
	private static final String FILE_NAME = "online-cache.json";
	private static final Gson GSON = new Gson();
	private static final Type TYPE = new TypeToken<Map<String, Entry>>() {
	}.getType();

	private static Map<String, Entry> entries;

	private OnlineCache() {
	}

	public static final class CachedSearch {
		public final List<OnlineGame> items;
		public final boolean hasMore;

		CachedSearch(List<OnlineGame> items, boolean hasMore) {
			this.items = items;
			this.hasMore = hasMore;
		}
	}

	private static final class Entry {
		String json;
		boolean hasMore;
		long savedAt;
	}

	public static String searchKey(String sourceId, String category, String keyword, int page) {
		return sourceId + "|search|" + (category == null ? "" : category)
				+ '|' + (keyword == null ? "" : keyword) + '|' + page;
	}

	public static String categoriesKey(String sourceId, String parent) {
		return sourceId + "|categories|" + (parent == null ? "" : parent);
	}

	public static synchronized List<OnlineGame> cachedSearch(Context context, String key) {
		CachedSearch search = cachedSearchResult(context, key);
		return search == null ? null : search.items;
	}

	public static synchronized CachedSearch cachedSearchResult(Context context, String key) {
		Entry entry = load(context).get(key);
		if (entry == null || entry.json == null) {
			return null;
		}
		try {
			List<OnlineGame> items = GSON.fromJson(entry.json,
					new TypeToken<List<OnlineGame>>() {
					}.getType());
			if (items == null || items.isEmpty()) {
				return null;
			}
			return new CachedSearch(items, entry.hasMore);
		} catch (Exception e) {
			Log.w(TAG, "bad search cache " + key, e);
			return null;
		}
	}

	public static synchronized void putSearch(Context context, String key,
											  List<OnlineGame> items, boolean hasMore) {
		if (items == null || items.isEmpty()) {
			return;
		}
		Entry entry = new Entry();
		entry.json = GSON.toJson(items);
		entry.hasMore = hasMore;
		entry.savedAt = System.currentTimeMillis();
		put(context, key, entry);
	}

	public static synchronized List<OnlineCategory> cachedCategories(Context context, String key) {
		Entry entry = load(context).get(key);
		if (entry == null || entry.json == null) {
			return null;
		}
		try {
			return GSON.fromJson(entry.json, new TypeToken<List<OnlineCategory>>() {
			}.getType());
		} catch (Exception e) {
			Log.w(TAG, "bad categories cache " + key, e);
			return null;
		}
	}

	public static synchronized void putCategories(Context context, String key,
												  List<OnlineCategory> categories) {
		if (categories == null || categories.isEmpty()) {
			return;
		}
		Entry entry = new Entry();
		entry.json = GSON.toJson(categories);
		entry.savedAt = System.currentTimeMillis();
		put(context, key, entry);
	}

	public static synchronized void clear(Context context) {
		entries = new HashMap<>();
		File file = file(context);
		if (file.exists() && !file.delete()) {
			Log.w(TAG, "can't delete " + file);
		}
	}

	private static void put(Context context, String key, Entry entry) {
		Map<String, Entry> map = load(context);
		map.put(key, entry);
		try {
			write(context, map);
		} catch (Exception e) {
			Log.w(TAG, "can't write cache", e);
		}
	}

	private static Map<String, Entry> load(Context context) {
		if (entries != null) {
			return entries;
		}
		entries = new HashMap<>();
		File file = file(context);
		if (!file.exists()) {
			return entries;
		}
		try {
			String text = read(file);
			Map<String, Entry> parsed = GSON.fromJson(text, TYPE);
			if (parsed != null) {
				entries = parsed;
			}
		} catch (Exception e) {
			Log.w(TAG, "can't read cache", e);
		}
		return entries;
	}

	private static void write(Context context, Map<String, Entry> map) throws Exception {
		File file = file(context);
		File dir = file.getParentFile();
		if (dir != null && !dir.exists() && !dir.mkdirs()) {
			return;
		}
		java.io.FileWriter writer = new java.io.FileWriter(file, false);
		try {
			GSON.toJson(map, TYPE, writer);
		} finally {
			writer.close();
		}
	}

	private static String read(File file) throws Exception {
		java.io.FileReader reader = new java.io.FileReader(file);
		try {
			StringBuilder sb = new StringBuilder();
			char[] buf = new char[4096];
			int n;
			while ((n = reader.read(buf)) > 0) {
				sb.append(buf, 0, n);
			}
			return sb.toString();
		} finally {
			reader.close();
		}
	}

	private static File file(Context context) {
		return new File(context.getFilesDir(), FILE_NAME);
	}
}
