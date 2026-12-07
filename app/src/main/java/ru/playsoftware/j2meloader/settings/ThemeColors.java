package ru.playsoftware.j2meloader.settings;

import android.content.Context;
import android.util.TypedValue;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;

/**
 * 从当前主题里取 M3 颜色。
 *
 * 注意：com.google.android.material.R.attr.colorPrimary 在 Java 里取不到，
 * 这里统一用 com.google.android.material.R.attr.colorPrimary（它已指向 M3 的品牌色）。
 */
final class ThemeColors {

	private ThemeColors() {
	}

	@ColorInt
	static int get(Context context, @AttrRes int attr) {
		TypedValue tv = new TypedValue();
		if (context.getTheme().resolveAttribute(attr, tv, true) && tv.data != 0) {
			return tv.data;
		}
		return 0;
	}

	@ColorInt
	static int primary(Context context) {
		return get(context, androidx.appcompat.R.attr.colorPrimary);
	}

	@ColorInt
	static int onSurfaceVariant(Context context) {
		return get(context, com.google.android.material.R.attr.colorOnSurfaceVariant);
	}

	@ColorInt
	static int outlineVariant(Context context) {
		return get(context, com.google.android.material.R.attr.colorOutlineVariant);
	}
}
