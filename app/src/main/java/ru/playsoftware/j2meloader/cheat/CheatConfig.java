package ru.playsoftware.j2meloader.cheat;

import android.util.Log;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import ru.playsoftware.j2meloader.config.Config;

/**
 * 一个游戏目录下的作弊配置：注入了哪些类、是否已改写。
 * 保存在 {@code <appDir>/cheat/config.json}，与备份文件放在一起。
 */
public final class CheatConfig {

	private static final String TAG = "CheatConfig";
	private static final Gson GSON = new Gson();

	public static final String DIR_NAME = "/cheat";
	public static final String CONFIG_FILE = "/config.json";
	public static final String ORIGINAL_JAR = "/original.res.jar";
	public static final String ORIGINAL_DEX = "/original.converted.dex";
	public static final String PATCHED_JAR = "/patched.res.jar";
	public static final String TEMP_DEX = "/tmp.dex";

	/** 游戏目录的绝对路径 */
	public String appDir;

	/** 需要注入构造器的类（点分全名，如 a.b） */
	public List<String> classes = new ArrayList<>();

	/** 当前 res.jar / converted.dex 是否已经是注入过的版本 */
	public boolean patched;

	/** 游戏内面板是否显示「检索」板块；老配置里没有这个字段，按 true 处理 */
	public Boolean showSearch;

	/** 游戏加速倍率，0 表示没设过（按 1x） */
	public float speed;

	public long patchedAt;

	public CheatConfig(String appDir) {
		this.appDir = appDir;
	}

	public static CheatConfig load(String appDir) {
		CheatConfig cfg = new CheatConfig(appDir);
		File file = new File(cfg.dir(), CONFIG_FILE);
		if (!file.isFile()) {
			return cfg;
		}
		try (FileReader reader = new FileReader(file)) {
			CheatConfig loaded = GSON.fromJson(reader, CheatConfig.class);
			if (loaded != null && loaded.classes != null) {
				loaded.appDir = appDir;
				if (loaded.showSearch == null) {
					loaded.showSearch = Boolean.TRUE;
				}
				return loaded;
			}
		} catch (IOException | RuntimeException e) {
			Log.w(TAG, "load failed: " + appDir, e);
		}
		return cfg;
	}

	public void save() {
		File dir = dir();
		if (!dir.exists() && !dir.mkdirs()) {
			Log.w(TAG, "can't create " + dir);
			return;
		}
		try (FileWriter writer = new FileWriter(new File(dir, CONFIG_FILE))) {
			GSON.toJson(this, writer);
		} catch (IOException e) {
			Log.w(TAG, "save failed", e);
		}
	}

	public File dir() {
		return new File(appDir + DIR_NAME);
	}

	public File appJar() {
		return new File(appDir + Config.MIDLET_RES_FILE);
	}

	public File appDex() {
		return new File(appDir + Config.MIDLET_DEX_FILE);
	}

	public File originalJar() {
		return new File(dir(), ORIGINAL_JAR);
	}

	public File originalDex() {
		return new File(dir(), ORIGINAL_DEX);
	}

	public File patchedJar() {
		return new File(dir(), PATCHED_JAR);
	}

	public File tempDex() {
		return new File(dir(), TEMP_DEX);
	}

	/** 备份是否已在（只有第一次注入才备份，还原时用） */
	public boolean hasBackup() {
		return originalJar().isFile() && originalDex().isFile();
	}

	/** 游戏内面板是否显示「检索」板块 */
	public boolean isSearchVisible() {
		return showSearch == null || showSearch;
	}

	/** 已注入的类数 */
	public int classCount() {
		return classes == null ? 0 : classes.size();
	}
}
