package ru.playsoftware.j2meloader.util;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.ColorInt;
import androidx.core.graphics.drawable.DrawableCompat;

import com.google.android.material.appbar.MaterialToolbar;

/**
 * 老图标资源是写死白色的位图/矢量，放进 M3 顶栏在浅色模式下会消失。
 * 这里统一按 ?attr/colorOnSurfaceVariant 着色，深色模式自动跟随主题。
 */
public final class ToolbarTint {

	private ToolbarTint() {
	}

	public static void apply(MaterialToolbar toolbar) {
		if (toolbar == null) {
			return;
		}
		@ColorInt int color = resolveColor(toolbar.getContext(),
				com.google.android.material.R.attr.colorOnSurfaceVariant);
		toolbar.setNavigationIconTint(color);
		tint(toolbar.getMenu(), color);
	}

	private static void tint(Menu menu, @ColorInt int color) {
		for (int i = 0; i < menu.size(); i++) {
			MenuItem item = menu.getItem(i);
			Drawable icon = item.getIcon();
			if (icon != null) {
				icon = DrawableCompat.wrap(icon).mutate();
				DrawableCompat.setTint(icon, color);
				item.setIcon(icon);
			}
		}
	}

	public static int resolveColor(Context context, int attr) {
		TypedValue value = new TypedValue();
		context.getTheme().resolveAttribute(attr, value, true);
		if (value.resourceId != 0) {
			return androidx.core.content.ContextCompat.getColor(context, value.resourceId);
		}
		return value.data;
	}
}
