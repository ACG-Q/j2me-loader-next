package ru.playsoftware.j2meloader.online;

import android.content.Context;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 源脚本的装载：首次启动把 assets/sources/*.js 与 *.json 复制到 filesDir/sources/，
 * 之后脚本可以单独更新，不必重新发版。
 */
public final class Sources {

	public static final String DEFAULT_ID = "iwkk";

	public static final class Config {
		public String id = DEFAULT_ID;
		public String name = "java.iwkk.cn";
		public String base = "https://java.iwkk.cn";
		public String[] hosts = {"java.iwkk.cn"};
		public String script = "iwkk.js";
	}

	private Sources() {}

	public static File dir(Context context) {
		return new File(context.getFilesDir(), "sources");
	}

	public static Config loadBundled(Context context, String id) throws IOException {
		File dir = dir(context);
		if (!dir.exists() && !dir.mkdirs()) {
			throw new IOException("can't create " + dir);
		}
		File json = new File(dir, id + ".json");
		if (!json.isFile()) {
			copyAsset(context, "sources/" + id + ".json", json);
		}
		Config config = new Gson().fromJson(readText(json), Config.class);
		if (config == null || config.base == null || config.hosts == null) {
			throw new IOException("源配置无效: " + json);
		}
		if (config.script == null || config.script.isEmpty()) {
			config.script = id + ".js";
		}
		File script = new File(dir, config.script);
		if (!script.isFile()) {
			copyAsset(context, "sources/" + config.script, script);
		}
		return config;
	}

	public static File scriptFile(Context context, Config config) {
		return new File(dir(context), config.script);
	}

	private static void copyAsset(Context context, String asset, File dst) throws IOException {
		try (InputStream in = context.getAssets().open(asset);
			 OutputStream out = new FileOutputStream(dst)) {
			byte[] buf = new byte[8192];
			int len;
			while ((len = in.read(buf)) > 0) {
				out.write(buf, 0, len);
			}
		} catch (IOException e) {
			throw new IOException("缺少内置源文件 " + asset, e);
		}
	}

	private static String readText(File file) throws IOException {
		try (InputStream in = new java.io.FileInputStream(file)) {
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
}
