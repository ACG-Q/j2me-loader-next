package ru.playsoftware.j2meloader.cheat;

import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 负责把一个已安装游戏改写成带作弊钩子的版本，以及还原。
 * <p>
 * 流程：备份 → ASM 改写 jar → dx 重新生成 converted.dex → 覆盖到游戏目录。
 * 只在转换/注入时做一次，运行期完全不碰字节码。
 */
public final class CheatInstaller {

	private static final String TAG = "CheatInstaller";

	private CheatInstaller() {
	}

	/** 注入这些类；返回实际注入的类数。必须放在后台线程调用。 */
	public static int apply(String appDir, List<String> classes) throws Exception {
		CheatConfig cfg = CheatConfig.load(appDir);
		File dir = cfg.dir();
		if (!dir.isDirectory() && !dir.mkdirs()) {
			throw new IOException("无法创建目录 " + dir);
		}
		if (!cfg.appJar().isFile() || !cfg.appDex().isFile()) {
			throw new IOException("找不到 res.jar / converted.dex，这个游戏可能没安装完整");
		}
		if (!cfg.hasBackup()) {
			copy(cfg.appJar(), cfg.originalJar());
			copy(cfg.appDex(), cfg.originalDex());
			Log.d(TAG, "backup created for " + appDir);
		}
		// 始终以原始包为输入，避免重复注入叠加
		File source = cfg.originalJar().isFile() ? cfg.originalJar() : cfg.appJar();
		File patchedJar = cfg.patchedJar();
		int count = CheatPatcher.patch(source, patchedJar, classes);
		if (count == 0) {
			throw new IOException("选中的类没有找到可注入的构造器");
		}
		File tempDex = cfg.tempDex();
		if (tempDex.exists() && !tempDex.delete()) {
			throw new IOException("无法删除旧临时文件");
		}
		Log.d(TAG, "dexing " + patchedJar);
		dex(patchedJar, tempDex);
		copy(patchedJar, cfg.appJar());
		copy(tempDex, cfg.appDex());
		cfg.classes = new ArrayList<>(classes);
		cfg.patched = true;
		cfg.patchedAt = System.currentTimeMillis();
		cfg.save();
		Log.d(TAG, "applied " + count + " classes to " + appDir);
		return count;
	}

	/** 把原始 res.jar / converted.dex 放回去 */
	public static void restore(String appDir) throws IOException {
		CheatConfig cfg = CheatConfig.load(appDir);
		if (!cfg.hasBackup()) {
			throw new IOException("没有备份可还原");
		}
		copy(cfg.originalJar(), cfg.appJar());
		copy(cfg.originalDex(), cfg.appDex());
		cfg.patched = false;
		cfg.save();
		// 清掉中间产物，省空间
		cfg.patchedJar().delete();
		cfg.tempDex().delete();
		Log.d(TAG, "restored " + appDir);
	}

	/** 列出一个游戏可注入的类（优先读备份里的原始 jar） */
	public static List<String> listClasses(String appDir) {
		CheatConfig cfg = CheatConfig.load(appDir);
		File jar = cfg.originalJar().isFile() ? cfg.originalJar() : cfg.appJar();
		return CheatPatcher.listClasses(jar);
	}

	public static boolean isPatched(String appDir) {
		return CheatConfig.load(appDir).patched;
	}

	private static void dex(File jar, File out) throws IOException {
		try {
			com.android.dx.command.dexer.Main.main(new String[]{
					"--no-optimize", "--core-library",
					"--output=" + out.getAbsolutePath(),
					jar.getAbsolutePath()
			});
		} catch (Throwable e) {
			throw new IOException("重新生成 dex 失败", e);
		}
		if (!out.isFile() || out.length() == 0) {
			throw new IOException("dx 没有产出 dex");
		}
	}

	private static void copy(File from, File to) throws IOException {
		File parent = to.getParentFile();
		if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
			throw new IOException("无法创建 " + parent);
		}
		try (InputStream in = new FileInputStream(from);
			 OutputStream out = new FileOutputStream(to)) {
			byte[] buffer = new byte[4096];
			int n;
			while ((n = in.read(buffer)) > 0) {
				out.write(buffer, 0, n);
			}
		}
	}
}
