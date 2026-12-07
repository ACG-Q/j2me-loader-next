package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

import ru.playsoftware.j2meloader.R;

/** 渲染 M3 图标接触表，肉眼核对替换后的 Material Symbols 是否正确 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h869dp-xxhdpi", application = android.app.Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class IconSheetRenderTest {

	@Test
	public void renderIcons() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);

		Map<String, Integer> icons = new LinkedHashMap<>();
		icons.put("arrow_back", R.drawable.ic_arrow_back);
		icons.put("add", R.drawable.ic_add);
		icons.put("search", R.drawable.ic_search);
		icons.put("refresh", R.drawable.ic_refresh);
		icons.put("download", R.drawable.ic_download);
		icons.put("pause", R.drawable.ic_pause);
		icons.put("close", R.drawable.ic_close);
		icons.put("delete", R.drawable.ic_delete);
		icons.put("edit", R.drawable.ic_edit_custom);
		icons.put("check", R.drawable.ic_check_circle);
		icons.put("chevron", R.drawable.ic_chevron_right);
		icons.put("list", R.drawable.ic_list);
		icons.put("grid", R.drawable.ic_tab_library);
		icons.put("phone", R.drawable.ic_tab_emulator);
		icons.put("code", R.drawable.ic_sources);
		icons.put("swap", R.drawable.ic_swap);
		icons.put("sort", R.drawable.ic_action_sort);
		icons.put("camera", R.drawable.ic_action_screenshot);
		icons.put("keyboard", R.drawable.ic_action_keyboard);
		icons.put("tune", R.drawable.ic_baseline_tune_24);
		icons.put("up", R.drawable.ic_arrow_up);
		icons.put("down", R.drawable.ic_arrow_down);
		icons.put("upload", R.drawable.ic_setting_export);

		int cols = 4, cell = 270, pad = 16;
		LinearLayout page = new LinearLayout(ctx);
		page.setOrientation(LinearLayout.VERTICAL);
		page.setBackgroundColor(0xFFFBF8FD);
		page.setPadding(pad, pad, pad, pad);

		LinearLayout row = null;
		int i = 0;
		for (Map.Entry<String, Integer> e : icons.entrySet()) {
			if (i % cols == 0) {
				row = new LinearLayout(ctx);
				row.setOrientation(LinearLayout.HORIZONTAL);
				page.addView(row);
			}
			LinearLayout cellBox = new LinearLayout(ctx);
			cellBox.setOrientation(LinearLayout.VERTICAL);
			cellBox.setGravity(Gravity.CENTER_HORIZONTAL);
			cellBox.setLayoutParams(new LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.WRAP_CONTENT));

			ImageView iv = new ImageView(ctx);
			iv.setImageResource(e.getValue());
			iv.setColorFilter(0xFF1C1B1F);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(96, 96);
			lp.topMargin = 20;
			cellBox.addView(iv, lp);

			TextView tv = new TextView(ctx);
			tv.setText(e.getKey());
			tv.setTextSize(11);
			tv.setTextColor(0xFF49454F);
			tv.setGravity(Gravity.CENTER);
			cellBox.addView(tv);
			row.addView(cellBox);
			i++;
		}

		int W = 1080, H = 2280;
		page.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
				View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
		page.layout(0, 0, W, H);
		Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
		page.draw(new Canvas(bmp));
		File out = new File("/tmp/ui-render/ui-icons.png");
		out.getParentFile().mkdirs();
		try (FileOutputStream fos = new FileOutputStream(out)) {
			bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
		}
		System.out.println("rendered -> " + out);
	}
}
