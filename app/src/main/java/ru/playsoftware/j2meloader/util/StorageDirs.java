package ru.playsoftware.j2meloader.util;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;

import androidx.core.content.ContextCompat;

import java.io.File;

/**
 * 目录预置项的唯一出口。工作目录和下载目录共用同一套语义，避免两边逻辑走样：
 * <ul>
 *     <li>external —— 应用专属外部目录 Android/data/&lt;pkg&gt;/files，免权限、可卸载清理</li>
 *     <li>private  —— 应用私有目录 /data/data/&lt;pkg&gt;/files，最稳但文件管理器看不到</li>
 *     <li>public   —— 公共目录 /sdcard/J2ME-Loader，需要“所有文件访问”权限</li>
 *     <li>custom   —— 用户自己挑的目录</li>
 * </ul>
 */
public final class StorageDirs {

	public static final String EXTERNAL = "external";
	public static final String PRIVATE = "private";
	public static final String PUBLIC = "public";
	public static final String CUSTOM = "custom";

	private StorageDirs() {
	}

	public static File external(Context context) {
		File dir = context.getExternalFilesDir(null);
		return dir != null ? dir : new File(context.getFilesDir(), "external");
	}

	public static File privateDir(Context context) {
		return context.getFilesDir();
	}

	public static File publicDir() {
		return new File(Environment.getExternalStorageDirectory(), "J2ME-Loader");
	}

	/** 公共目录是否真能写：Android 11+ 只能靠“所有文件访问”，Android 10 分区存储直接不行 */
	public static boolean canWritePublic(Context context) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			return Environment.isExternalStorageManager();
		}
		if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
			return false;
		}
		return ContextCompat.checkSelfPermission(context,
				Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
	}

	/** 按预置项解析绝对目录，public 不可写时返回 null 交给调用方提示授权 */
	public static File resolve(Context context, String mode) {
		switch (mode) {
			case EXTERNAL:
				return external(context);
			case PRIVATE:
				return privateDir(context);
			case PUBLIC:
				return canWritePublic(context) ? publicDir() : null;
			case CUSTOM:
			default:
				return null;
		}
	}

	/** 当前路径属于哪个预置项，认不出来就算自定义 */
	public static String modeOf(Context context, String path) {
		if (path == null || path.isEmpty()) {
			return EXTERNAL;
		}
		File dir = new File(path);
		if (same(dir, external(context))) {
			return EXTERNAL;
		}
		if (same(dir, privateDir(context))) {
			return PRIVATE;
		}
		if (same(dir, publicDir())) {
			return PUBLIC;
		}
		return CUSTOM;
	}

	private static boolean same(File a, File b) {
		String pa = a.getAbsolutePath();
		String pb = b.getAbsolutePath();
		return pa.equals(pb) || pa.startsWith(pb + File.separator);
	}
}
