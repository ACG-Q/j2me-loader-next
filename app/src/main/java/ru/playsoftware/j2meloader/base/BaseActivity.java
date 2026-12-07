package ru.playsoftware.j2meloader.base;

import static ru.playsoftware.j2meloader.util.Constants.PREF_BLACK_BACKGROUND;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.PreferenceManager;

import com.google.android.material.appbar.MaterialToolbar;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.util.ThemePalette;
import ru.playsoftware.j2meloader.util.ToolbarTint;

public class BaseActivity extends AppCompatActivity {

	/** 本页 onCreate 时套上的配色，onResume 拿它和当前值比对 */
	private String appliedPalette;

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		// 必须等 AppCompatActivity 处理完自己的主题再套 overlay，早于 super 会被冲掉。
		// 这时子类还没 setContentView，所以换色依然能作用到整页。
		ThemePalette.apply(this);
		appliedPalette = ThemePalette.current(this);
		SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
		if (sp.getBoolean(PREF_BLACK_BACKGROUND, false)) {
			getTheme().applyStyle(R.style.ThemeOverlay_App_Dark, true);
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
			// 状态栏/导航栏与 M3 Surface 同色，避免顶部出现一条主色蓝带；图标随深浅色自动切换
			// 从主题取，才能跟着配色主题一起变；直接读 R.color.md_surface 会永远是默认靛蓝
			int surface = resolveColor(com.google.android.material.R.attr.colorSurface,
					ContextCompat.getColor(this, R.color.md_surface));
			EdgeToEdge.enable(
					this,
					SystemBarStyle.auto(surface, surface),
					SystemBarStyle.auto(surface, surface)
			);
			View view = findViewById(android.R.id.content);
			ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
				Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
				v.setPadding(insets.left, insets.top, insets.right, insets.bottom);
				return WindowInsetsCompat.CONSUMED;
			});
		}
	}

	/** 主题里取不到就回落到给定值，避免拿到 0 变成透明 */
	protected int resolveColor(int attr, int fallback) {
		android.util.TypedValue tv = new android.util.TypedValue();
		if (getTheme().resolveAttribute(attr, tv, true) && tv.data != 0) {
			return tv.data;
		}
		return fallback;
	}

	@Override
	protected void onResume() {
		super.onResume();
		// 配色是在 onCreate 里套的，改完配色后回到别的页面不会自动换肤，
		// 这里比对一次，发现换了就重建，保证每个页面都跟上
		String now = ThemePalette.current(this);
		if (appliedPalette != null && !appliedPalette.equals(now)) {
			appliedPalette = now;
			recreate();
		}
	}

	/**
	 * 把布局里的 MaterialToolbar 设为顶栏：返回箭头 + 点击关闭 + 图标着色。
	 * 页面标题仍可继续用 setTitle()。
	 */
	protected MaterialToolbar setupToolbar(MaterialToolbar toolbar) {
		if (toolbar == null) {
			return null;
		}
		setSupportActionBar(toolbar);
		toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
		toolbar.setNavigationOnClickListener(v -> finish());
		ToolbarTint.apply(toolbar);
		return toolbar;
	}

	protected MaterialToolbar setupToolbar() {
		return setupToolbar(findViewById(R.id.toolbar));
	}
}
