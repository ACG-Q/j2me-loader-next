package ru.playsoftware.j2meloader.settings;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.radiobutton.MaterialRadioButton;

import java.util.ArrayList;
import java.util.List;

import ru.playsoftware.j2meloader.EmulatorApplication;
import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.util.Constants;
import ru.playsoftware.j2meloader.util.ThemePalette;

/**
 * 主题的 M3 二级页面，拆成两组互不影响的设置：
 * 1) 深浅模式 —— light / dark / auto-time / auto-battery / system
 * 2) 配色主题 —— 默认靛蓝、壁纸取色、以及 6 套按 seed 生成的 M3 色板
 * 深浅模式写 pref_theme 交给 AppCompatDelegate；配色写 pref_palette，由 ThemePalette 套 overlay。
 * <p>
 * 选中交互：点一行 → 先落盘 → 只改本组 radio 的选中态（不重建列表，点下去立刻见）→
 * 再重建整页去套新的颜色 token。全程不依赖“退出再进”。
 */
public class ThemePickerActivity extends BaseActivity {

	/** 只显示其中一组：深浅模式 / 配色。不传则两组都显示（兼容设置页旧入口） */
	public static final String EXTRA_SECTION = "section";
	public static final String SECTION_MODE = "mode";
	public static final String SECTION_PALETTE = "palette";

	/** 一行 = 一个可选值 + 它的 radio，用来就地改选中态 */
	private static final class Option {
		final String value;
		final MaterialRadioButton radio;

		Option(String value, MaterialRadioButton radio) {
			this.value = value;
			this.radio = radio;
		}
	}

	private final List<Option> modeOptions = new ArrayList<>();
	private final List<Option> paletteOptions = new ArrayList<>();

	private LinearLayout modeList;
	private LinearLayout paletteList;
	private SharedPreferences prefs;
	private String currentMode;
	private String currentPalette;

	private static final String[] PALETTE_VALUES = {
			ThemePalette.DEFAULT, ThemePalette.MONET,
			"green", "ocean", "sunset", "rose", "violet", "sand"
	};
	private static final int[] PALETTE_NAMES = {
			R.string.theme_palette_default, R.string.theme_palette_monet,
			R.string.theme_palette_green, R.string.theme_palette_ocean,
			R.string.theme_palette_sunset, R.string.theme_palette_rose,
			R.string.theme_palette_violet, R.string.theme_palette_sand
	};
	private static final int[] PALETTE_COLORS = {
			R.color.md_primary, R.color.pal_seed_monet,
			R.color.pal_green_primary, R.color.pal_ocean_primary,
			R.color.pal_sunset_primary, R.color.pal_rose_primary,
			R.color.pal_violet_primary, R.color.pal_sand_primary
	};
	private static final int[] PALETTE_CONTAINERS = {
			R.color.md_primary_container, R.color.pal_seed_monet_container,
			R.color.pal_green_primarycontainer, R.color.pal_ocean_primarycontainer,
			R.color.pal_sunset_primarycontainer, R.color.pal_rose_primarycontainer,
			R.color.pal_violet_primarycontainer, R.color.pal_sand_primarycontainer
	};

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_theme_picker);
		setupToolbar();

		String section = getIntent().getStringExtra(EXTRA_SECTION);
		boolean showMode = SECTION_MODE.equals(section) || section == null;
		boolean showPalette = SECTION_PALETTE.equals(section) || section == null;
		if (SECTION_MODE.equals(section)) {
			setTitle(R.string.theme_section_mode);
		} else if (SECTION_PALETTE.equals(section)) {
			setTitle(R.string.theme_section_palette);
		} else {
			setTitle(R.string.pref_theme_title);
		}
		// 单组模式时组标题和标题栏重复，直接藏掉
		boolean both = section == null;
		findViewById(R.id.theme_section_mode)
				.setVisibility(showMode && both ? View.VISIBLE : View.GONE);
		findViewById(R.id.mode_card).setVisibility(showMode ? View.VISIBLE : View.GONE);
		findViewById(R.id.theme_section_palette)
				.setVisibility(showPalette && both ? View.VISIBLE : View.GONE);
		findViewById(R.id.palette_card).setVisibility(showPalette ? View.VISIBLE : View.GONE);

		modeList = findViewById(R.id.theme_list);
		paletteList = findViewById(R.id.palette_list);
		prefs = PreferenceManager.getDefaultSharedPreferences(this);
		currentMode = prefs.getString(Constants.PREF_THEME,
				getString(R.string.pref_theme_default));
		currentPalette = prefs.getString(Constants.PREF_PALETTE, ThemePalette.DEFAULT);
		if (showMode) {
			buildModes();
		}
		if (showPalette) {
			buildPalettes();
		}
	}

	/** 深浅模式的色卡：浅色全浅、深色全深，自动的用浅→深渐变，一眼分得清 */
	private int[] modeSwatch(String value) {
		switch (value) {
			case "dark":
				return new int[]{0xFF2B2930, 0xFF131318};
			case "auto-time":
				return new int[]{0xFFFBFAFE, 0xFF2B2930};
			case "auto-battery":
				return new int[]{0xFFDCE7DC, 0xFF25402F};
			case "system":
				return new int[]{0xFFBDD0E0, 0xFF5A6470};
			case "light":
			default:
				return new int[]{0xFFFDFCFF, 0xFFDDD9EA};
		}
	}

	/** 配色组的色卡：取该配色真实的主色→容器色；壁纸取色直接用系统 Monet 色 */
	private int[] paletteSwatch(int index, String value) {
		if (ThemePalette.MONET.equals(value) && ThemePalette.isMonetAvailable()) {
			return new int[]{
					ContextCompat.getColor(this, android.R.color.system_accent1_400),
					ContextCompat.getColor(this, android.R.color.system_accent3_200)};
		}
		int start = ContextCompat.getColor(this, PALETTE_COLORS[index]);
		int end = ContextCompat.getColor(this, PALETTE_CONTAINERS[index]);
		return new int[]{start, end};
	}

	/** 深浅模式组，沿用 pref_theme 的老值域 */
	private void buildModes() {
		modeOptions.clear();
		modeList.removeAllViews();
		CharSequence[] entries = getResources().getTextArray(R.array.pref_theme_entries);
		CharSequence[] values = getResources().getTextArray(R.array.pref_theme_values);
		CharSequence[] descs = getResources().getTextArray(R.array.pref_theme_desc_entries);
		for (int i = 0; i < values.length; i++) {
			final String value = String.valueOf(values[i]);
			MaterialRadioButton radio = addRow(modeList, modeSwatch(value),
					String.valueOf(entries[i]),
					i < descs.length ? String.valueOf(descs[i]) : "",
					value.equals(currentMode), 0, i == values.length - 1,
					() -> pickMode(value));
			modeOptions.add(new Option(value, radio));
		}
	}

	/** 配色组：色卡直接用该配色真实的主色，一眼能看出区别 */
	private void buildPalettes() {
		paletteOptions.clear();
		paletteList.removeAllViews();
		for (int i = 0; i < PALETTE_VALUES.length; i++) {
			final String value = PALETTE_VALUES[i];
			boolean monet = ThemePalette.MONET.equals(value);
			boolean unavailable = monet && !ThemePalette.isMonetAvailable();
			int desc = monet ? R.string.theme_palette_monet_desc
					: ThemePalette.DEFAULT.equals(value)
					? R.string.theme_palette_default_desc
					: R.string.theme_palette_seed_desc;
			MaterialRadioButton radio = addRow(paletteList, paletteSwatch(i, value),
					getString(PALETTE_NAMES[i]), getString(desc),
					value.equals(currentPalette),
					unavailable ? R.string.theme_badge_android12 : 0,
					i == PALETTE_VALUES.length - 1,
					() -> pickPalette(value));
			paletteOptions.add(new Option(value, radio));
		}
	}

	private void pickMode(String value) {
		if (value.equals(currentMode)) {
			return;
		}
		if (!prefs.edit().putString(Constants.PREF_THEME, value).commit()) {
			return;
		}
		currentMode = value;
		syncChecked(modeOptions, currentMode);
		// 交给 Application：内部走 AppCompatDelegate，模式真变了它自己会重建当前页
		EmulatorApplication.getInstance().setNightMode(value);
	}

	private void pickPalette(String value) {
		if (ThemePalette.MONET.equals(value) && !ThemePalette.isMonetAvailable()) {
			Toast.makeText(this, R.string.theme_badge_android12, Toast.LENGTH_SHORT).show();
			return;
		}
		if (value.equals(currentPalette)) {
			return;
		}
		if (!prefs.edit().putString(Constants.PREF_PALETTE, value).commit()) {
			return;
		}
		currentPalette = value;
		// 首字母图标的容器色跟着主题走，换色后必须丢掉旧位图
		ru.playsoftware.j2meloader.applist.GameIconRenderer.clearCache();
		// 先就地改选中态：点下去立刻有反馈，哪怕后面的重建慢一拍
		syncChecked(paletteOptions, currentPalette);
		// 再重建自己，让整页换成新的 color token（recreate 会排到本次点击之后执行）
		recreate();
	}

	private void syncChecked(List<Option> options, String current) {
		for (Option option : options) {
			option.radio.setChecked(option.value.equals(current));
		}
	}

	/** 返回这一行对应的 radio，方便调用方做就地选中 */
	private MaterialRadioButton addRow(LinearLayout parent, int[] colors, String name,
									   String desc, boolean checked, int badgeRes, boolean last,
									   Runnable onPick) {
		View row = LayoutInflater.from(this).inflate(R.layout.item_theme_option, parent, false);
		ShapeableImageView swatch = row.findViewById(R.id.theme_swatch);
		TextView nameView = row.findViewById(R.id.theme_name);
		TextView descView = row.findViewById(R.id.theme_desc);
		TextView badge = row.findViewById(R.id.theme_badge);
		MaterialRadioButton radio = row.findViewById(R.id.theme_radio);

		GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
		gradient.setCornerRadius(dp(12));
		swatch.setImageDrawable(gradient);

		nameView.setText(name);
		descView.setText(desc);
		if (badgeRes != 0) {
			badge.setText(badgeRes);
			badge.setVisibility(View.VISIBLE);
		}
		// 每一行都带同一个 id 的 radio：不关掉状态保存的话，重建时 View 状态恢复
		// 会把这些 radio 的选中态刷回旧值 —— “要重新打开才显示选中”就是这么来的
		radio.setId(View.NO_ID);
		radio.setSaveEnabled(false);
		radio.setChecked(checked);
		// 点整行生效，radio 自己不吃点击，避免“亮了却没存”
		radio.setClickable(false);
		radio.setFocusable(false);
		row.setOnClickListener(v -> onPick.run());
		parent.addView(row);

		if (!last) {
			// 分隔线：最后一行不加
			View divider = new View(this);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
			lp.setMarginStart(dp(88));
			divider.setLayoutParams(lp);
			divider.setBackgroundColor(ThemeColors.outlineVariant(this));
			divider.setAlpha(0.55f);
			parent.addView(divider);
		}
		return radio;
	}

	private int dp(int value) {
		return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
	}
}
