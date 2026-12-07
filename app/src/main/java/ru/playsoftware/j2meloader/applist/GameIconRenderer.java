package ru.playsoftware.j2meloader.applist;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.preference.PreferenceManager;
import android.util.LruCache;
import android.util.TypedValue;

import androidx.annotation.NonNull;

import ru.playsoftware.j2meloader.util.ThemePalette;

/**
 * 游戏图标显示模式：游戏自带图标 / 游戏名称首字母。
 * <p>
 * 首字母图标不用 Drawable 而是直接画成位图，因为列表行用的是 ShapeableImageView，
 * 位图会被它的 shapeAppearanceOverlay 裁成和自制图标一致的外形（24% 圆角）。
 * <p>
 * 配色取自当前主题的 M3 容器角色（primary/secondary/tertiary container + surfaceVariant），
 * 所以换配色方案时首字母图标会跟着变，不会再出现「绿色主题里一排蓝色方块」。
 */
public final class GameIconRenderer {

	/** 与 preferences.xml 里的 key 保持一致 */
	public static final String PREF_GAME_ICON = "pref_game_icon";
	public static final String MODE_BUILTIN = "builtin";
	public static final String MODE_LETTER = "letter";

	/** 四组容器色 / 对应 on 色，按名字哈希稳定分配 */
	private static final int[] CONTAINER_ATTRS = {
			com.google.android.material.R.attr.colorPrimaryContainer,
			com.google.android.material.R.attr.colorSecondaryContainer,
			com.google.android.material.R.attr.colorTertiaryContainer,
			com.google.android.material.R.attr.colorSurfaceVariant,
	};
	private static final int[] ON_ATTRS = {
			com.google.android.material.R.attr.colorOnPrimaryContainer,
			com.google.android.material.R.attr.colorOnSecondaryContainer,
			com.google.android.material.R.attr.colorOnTertiaryContainer,
			com.google.android.material.R.attr.colorOnSurfaceVariant,
	};

	private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(64) {
		@Override
		protected int sizeOf(String key, Bitmap value) {
			return value.getAllocationByteCount() / 1024;
		}
	};

	private GameIconRenderer() {
	}

	public static boolean isLetterMode(Context context) {
		SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
		return MODE_LETTER.equals(sp.getString(PREF_GAME_ICON, MODE_BUILTIN));
	}

	/**
	 * 取首字母图标，尺寸按传入的像素边长生成（已是绘制时需要的像素）。
	 */
	@NonNull
	public static Bitmap monogram(Context context, String title, int sizePx) {
		int size = Math.max(sizePx, 1);
		// 标题 + 配色 + 深浅色 + 尺寸一起做 key，切主题后颜色不会串
		boolean night = (context.getResources().getConfiguration().uiMode
				& Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
		String key = (title == null ? "" : title) + '|' + size + '|' + night
				+ '|' + ThemePalette.current(context);
		Bitmap cached = CACHE.get(key);
		if (cached != null) {
			return cached;
		}
		Bitmap bitmap = draw(context, title, size);
		CACHE.put(key, bitmap);
		return bitmap;
	}

	/** 配色方案变化后清掉旧位图 */
	public static void clearCache() {
		CACHE.evictAll();
	}

	private static Bitmap draw(Context context, String title, int size) {
		Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
		Canvas canvas = new Canvas(bitmap);

		String text = initialOf(title);
		int slot = Math.abs((title == null ? "" : title).hashCode()) % CONTAINER_ATTRS.length;
		int bg = resolveColor(context, CONTAINER_ATTRS[slot]);
		int fg = resolveColor(context, ON_ATTRS[slot]);
		canvas.drawColor(bg);

		Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
		paint.setTextAlign(Paint.Align.CENTER);
		paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
		// 拉丁字母视觉上比汉字窄，字号给大一点，两者看起来才一样满
		boolean latin = text.length() == 1 && text.charAt(0) < 0x2E80;
		paint.setTextSize(size * (latin ? 0.54f : 0.48f));
		paint.setColor(fg);

		Paint.FontMetrics fm = paint.getFontMetrics();
		float baseline = size / 2f - (fm.ascent + fm.descent) / 2f;
		canvas.drawText(text, size / 2f, baseline, paint);
		return bitmap;
	}

	private static int resolveColor(Context context, int attr) {
		TypedValue value = new TypedValue();
		if (context.getTheme().resolveAttribute(attr, value, true)) {
			if (value.resourceId != 0) {
				return androidx.core.content.ContextCompat.getColor(context, value.resourceId);
			}
			return value.data;
		}
		return Color.GRAY;
	}

	/**
	 * 取名字里第一个有意义的字符：跳过空白、标点、括号引号与装饰符号。
	 * 例如「“玩”蛋通用版」取「玩」，「(CS经典)反恐部队」取「C」，「【三国】赵云传」取「三」。
	 */
	@NonNull
	private static String initialOf(String title) {
		if (title == null) {
			return "#";
		}
		int i = 0;
		while (i < title.length()) {
			int cp = title.codePointAt(i);
			i += Character.charCount(cp);
			if (Character.isWhitespace(cp)) {
				continue;
			}
			if (Character.isLetterOrDigit(cp)) {
				return new String(Character.toChars(Character.toUpperCase(cp)));
			}
			// 汉字扩展区、假名等 isLetter 已覆盖；这里只兜住数字装饰字符之外的漏网符号
			int type = Character.getType(cp);
			boolean symbol = type == Character.MATH_SYMBOL || type == Character.CURRENCY_SYMBOL
					|| type == Character.MODIFIER_SYMBOL || type == Character.OTHER_SYMBOL;
			if (symbol) {
				continue;
			}
		}
		return "#";
	}
}
