package ru.playsoftware.j2meloader.util;

import android.app.Activity;
import android.os.Build;

import androidx.preference.PreferenceManager;

import com.google.android.material.color.DynamicColors;

import ru.playsoftware.j2meloader.R;

/**
 * 配色主题。深浅模式（日间/夜间/跟随系统/省电/时间）由 AppCompatDelegate 管，
 * 这里只管“颜色从哪来”，两者互相独立：
 * <ul>
 *     <li>default —— 应用自带的靛蓝配色</li>
 *     <li>monet   —— Android 12+ 壁纸取色（Material You）</li>
 *     <li>其余     —— 按 seed 生成的 M3 色板（values / values-night 各一套）</li>
 * </ul>
 * 必须在 Activity 的 super.onCreate 之后、setContentView 之前调用：早于 super 会被
 * AppCompatDelegate 的主题处理冲掉，晚于 setContentView 则已 inflate 的控件拿不到新色。
 */
public final class ThemePalette {

	public static final String DEFAULT = "default";
	public static final String MONET = "monet";

	private ThemePalette() {
	}

	public static String current(android.content.Context context) {
		return PreferenceManager.getDefaultSharedPreferences(context)
				.getString(Constants.PREF_PALETTE, DEFAULT);
	}

	public static void apply(Activity activity) {
		String key = current(activity);
		if (MONET.equals(key)) {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
				DynamicColors.applyToActivityIfAvailable(activity);
			}
			return;
		}
		int overlay = overlayOf(key);
		if (overlay != 0) {
			activity.getTheme().applyStyle(overlay, true);
		}
	}

	/** 配色值 → 显示名，设置页的副标题用 */
	public static int nameRes(String key) {
		switch (key == null ? DEFAULT : key) {
			case MONET:
				return R.string.theme_palette_monet;
			case "green":
				return R.string.theme_palette_green;
			case "ocean":
				return R.string.theme_palette_ocean;
			case "sunset":
				return R.string.theme_palette_sunset;
			case "rose":
				return R.string.theme_palette_rose;
			case "violet":
				return R.string.theme_palette_violet;
			case "sand":
				return R.string.theme_palette_sand;
			default:
				return R.string.theme_palette_default;
		}
	}

	public static boolean isMonetAvailable() {
		return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
	}

	/** 配色值 → ThemeOverlay 资源，未知值一律回落到默认配色 */
	public static int overlayOf(String key) {
		if ("green".equals(key)) {
			return R.style.ThemeOverlay_App_Palette_Green;
		}
		if ("ocean".equals(key)) {
			return R.style.ThemeOverlay_App_Palette_Ocean;
		}
		if ("sunset".equals(key)) {
			return R.style.ThemeOverlay_App_Palette_Sunset;
		}
		if ("rose".equals(key)) {
			return R.style.ThemeOverlay_App_Palette_Rose;
		}
		if ("violet".equals(key)) {
			return R.style.ThemeOverlay_App_Palette_Violet;
		}
		if ("sand".equals(key)) {
			return R.style.ThemeOverlay_App_Palette_Sand;
		}
		return 0;
	}
}
