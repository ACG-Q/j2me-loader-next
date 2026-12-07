package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 源脚本仓库：filesDir/sources 下的 *.json（配置）+ *.js（脚本）。
 *
 * - 首次启动把 assets/sources 里的内置源复制过去，之后脚本可单独编辑、更新，不必发版；
 * - 同一时间只有一个"当前启用"的源，记在 SharedPreferences；
 * - 编辑/重置/删除都直接操作这两个文件。
 */
public final class SourceStore {

	private static final String PREFS = "online_sources";
	private static final String KEY_ACTIVE = "active_id";
	private static final Gson GSON = new Gson();

	public static final class Entry {
		public Sources.Config config;
		public File script;
		public long updatedAt;
		public long size;
		public boolean active;
		public boolean bundled;
		public boolean valid;
		public String error;
	}

	private SourceStore() {
	}

	public static File dir(Context context) {
		return new File(context.getFilesDir(), "sources");
	}

	/** 内置源（assets/sources）的 id 列表 */
	public static List<String> bundledIds(Context context) {
		List<String> ids = new ArrayList<>();
		try {
			String[] assets = context.getAssets().list("sources");
			if (assets != null) {
				for (String name : assets) {
					if (name.endsWith(".json")) {
						ids.add(name.substring(0, name.length() - 5));
					}
				}
			}
		} catch (IOException ignored) {
		}
		Collections.sort(ids);
		return ids;
	}

	/** 补齐缺失的内置源文件 */
	public static void ensureBundled(Context context) {
		File dir = dir(context);
		if (!dir.exists() && !dir.mkdirs()) {
			return;
		}
		for (String id : bundledIds(context)) {
			File json = new File(dir, id + ".json");
			if (!json.isFile()) {
				try {
					copyAsset(context, "sources/" + id + ".json", json);
				} catch (IOException ignored) {
				}
			}
			File script = new File(dir, id + ".js");
			if (!script.isFile()) {
				try {
					copyAsset(context, "sources/" + id + ".js", script);
				} catch (IOException ignored) {
				}
			}
		}
	}

	public static List<Entry> list(Context context) {
		ensureBundled(context);
		File dir = dir(context);
		List<Entry> out = new ArrayList<>();
		String activeId = activeId(context);
		List<String> bundled = bundledIds(context);
		File[] files = dir.listFiles();
		if (files == null) {
			return out;
		}
		for (File file : files) {
			if (!file.getName().endsWith(".json")) {
				continue;
			}
			String id = file.getName().substring(0, file.getName().length() - 5);
			Entry entry = new Entry();
			entry.bundled = bundled.contains(id);
			entry.active = id.equals(activeId);
			entry.updatedAt = file.lastModified();
			try {
				Sources.Config config = GSON.fromJson(readText(file), Sources.Config.class);
				if (config == null) {
					throw new IOException("配置为空");
				}
				if (config.id == null || config.id.isEmpty()) {
					config.id = id;
				}
				if (config.script == null || config.script.isEmpty()) {
					config.script = id + ".js";
				}
				if (config.name == null || config.name.isEmpty()) {
					config.name = config.id;
				}
				if (config.base == null) {
					throw new IOException("缺少 base");
				}
				if (config.hosts == null || config.hosts.length == 0) {
					config.hosts = new String[]{Uri.parse(config.base).getHost()};
				}
				entry.config = config;
				entry.script = new File(dir, config.script);
				entry.size = entry.script.isFile() ? entry.script.length() : 0;
				entry.valid = entry.script.isFile();
				if (!entry.valid) {
					entry.error = "脚本文件缺失：" + config.script;
				}
			} catch (Exception e) {
				entry.config = new Sources.Config();
				entry.config.id = id;
				entry.config.name = id;
				entry.valid = false;
				entry.error = String.valueOf(e.getMessage());
			}
			out.add(entry);
		}
		Collections.sort(out, (a, b) -> {
			if (a.active != b.active) {
				return a.active ? -1 : 1;
			}
			return String.valueOf(a.config.id).compareTo(String.valueOf(b.config.id));
		});
		return out;
	}

	public static String activeId(Context context) {
		String id = prefs(context).getString(KEY_ACTIVE, null);
		if (id == null || id.isEmpty()) {
			id = Sources.DEFAULT_ID;
		}
		return id;
	}

	public static void setActive(Context context, String id) {
		prefs(context).edit().putString(KEY_ACTIVE, id).apply();
	}

	/** 当前启用的源。文件缺失时回退到内置源。 */
	public static Sources.Config active(Context context) throws IOException {
		ensureBundled(context);
		String id = activeId(context);
		File json = new File(dir(context), id + ".json");
		if (!json.isFile()) {
			id = Sources.DEFAULT_ID;
			setActive(context, id);
			json = new File(dir(context), id + ".json");
		}
		Sources.Config config = GSON.fromJson(readText(json), Sources.Config.class);
		if (config == null || config.base == null) {
			throw new IOException("源配置无效: " + json.getName());
		}
		if (config.id == null || config.id.isEmpty()) {
			config.id = id;
		}
		if (config.script == null || config.script.isEmpty()) {
			config.script = id + ".js";
		}
		if (config.hosts == null || config.hosts.length == 0) {
			config.hosts = new String[]{Uri.parse(config.base).getHost()};
		}
		File script = new File(dir(context), config.script);
		if (!script.isFile()) {
			try {
				copyAsset(context, "sources/" + config.script, script);
			} catch (IOException e) {
				throw new IOException("脚本文件缺失：" + config.script, e);
			}
		}
		return config;
	}

	public static File scriptFile(Context context, Sources.Config config) {
		return new File(dir(context), config.script);
	}

	public static String readScript(Context context, Sources.Config config) throws IOException {
		File script = scriptFile(context, config);
		return script.isFile() ? readText(script) : "";
	}

	public static void save(Context context, Sources.Config config, String script) throws IOException {
		File dir = dir(context);
		if (!dir.exists() && !dir.mkdirs()) {
			throw new IOException("无法创建目录 " + dir);
		}
		if (config.script == null || config.script.isEmpty()) {
			config.script = config.id + ".js";
		}
		writeText(new File(dir, config.id + ".json"), GSON.toJson(config));
		writeText(new File(dir, config.script), script == null ? "" : script);
	}

	public static void saveScript(Context context, Sources.Config config, String script) throws IOException {
		writeText(scriptFile(context, config), script == null ? "" : script);
	}

	public static boolean reset(Context context, String id) {
		try {
			copyAsset(context, "sources/" + id + ".json", new File(dir(context), id + ".json"));
			copyAsset(context, "sources/" + id + ".js", new File(dir(context), id + ".js"));
			return true;
		} catch (IOException e) {
			return false;
		}
	}

	public static boolean delete(Context context, String id) {
		File json = new File(dir(context), id + ".json");
		Sources.Config config = null;
		try {
			config = GSON.fromJson(readText(json), Sources.Config.class);
		} catch (Exception ignored) {
		}
		boolean ok = !json.exists() || json.delete();
		if (config != null && config.script != null) {
			File script = new File(dir(context), config.script);
			if (script.exists()) {
				ok &= script.delete();
			}
		}
		if (id.equals(activeId(context))) {
			setActive(context, Sources.DEFAULT_ID);
		}
		return ok;
	}

	private static SharedPreferences prefs(Context context) {
		return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	public static void copyAsset(Context context, String asset, File dst) throws IOException {
		File parent = dst.getParentFile();
		if (parent != null && !parent.exists() && !parent.mkdirs()) {
			throw new IOException("无法创建目录 " + parent);
		}
		try (InputStream in = context.getAssets().open(asset);
			 OutputStream out = new FileOutputStream(dst)) {
			byte[] buf = new byte[8192];
			int len;
			while ((len = in.read(buf)) > 0) {
				out.write(buf, 0, len);
			}
		}
	}

	public static String readText(File file) throws IOException {
		try (InputStream in = new FileInputStream(file)) {
			byte[] data = new byte[(int) file.length()];
			int read = 0;
			while (read < data.length) {
				int n = in.read(data, read, data.length - read);
				if (n < 0) {
					break;
				}
				read += n;
			}
			return new String(data, 0, read, StandardCharsets.UTF_8);
		}
	}

	private static void writeText(File file, String text) throws IOException {
		try (OutputStream out = new FileOutputStream(file)) {
			out.write(text.getBytes(StandardCharsets.UTF_8));
		}
	}
}
