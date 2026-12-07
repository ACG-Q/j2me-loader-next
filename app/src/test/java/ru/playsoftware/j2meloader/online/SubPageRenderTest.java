package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.LayoutInflater;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

import ru.playsoftware.j2meloader.R;

/** 子页面改版后的布局渲染，用来肉眼检查 M3 效果（布局渲染，不是真机截图） */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h869dp-xxhdpi", application = android.app.Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SubPageRenderTest {
	private static final int W = 1080;

	@Test
	public void renderConfig() throws Exception {
		render(R.layout.activity_config, "sub-config.png", 2600);
	}

	@Test
	@Config(qualifiers = "w411dp-h869dp-night-xxhdpi", application = android.app.Application.class)
	public void renderConfigDark() throws Exception {
		render(R.layout.activity_config, "sub-config-dark.png", 2600);
	}

	@Test
	public void renderProfiles() throws Exception {
		renderWithRows(R.layout.activity_profiles, "sub-profiles.png", R.layout.list_row_profile,
				R.id.profile_name, new String[]{"Default", "横屏 240x320", "高分屏 480x640"});
	}

	@Test
	public void renderBackup() throws Exception {
		render(R.layout.activity_backup, "sub-backup.png", 1400);
	}

	@Test
	public void renderKeyMapper() throws Exception {
		render(R.layout.activity_keymapper, "sub-keymapper.png", 2600);
	}

	@Test
	public void renderConfigFiles() throws Exception {
		renderWithRows(R.layout.activity_config_files, "sub-config-files.png", R.layout.item_config_file,
				R.id.file_name, new String[]{"default.ini", "crt_royale.ini", "scanlines.ini"});
	}

	@Test
	public void renderKeyCodes() throws Exception {
		render(R.layout.activity_key_codes, "sub-key-codes.png", 1600);
	}

	private void render(int layout, String name, int height) throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);
		View root = LayoutInflater.from(ctx).inflate(layout, null);
		draw(root, name, W, height);
	}

	private void renderWithRows(int layout, String name, int rowLayout, int textId, String[] rows)
			throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);
		View root = LayoutInflater.from(ctx).inflate(layout, null);
		android.view.ViewGroup host = root.findViewById(R.id.list_view);
		if (host == null) {
			host = root.findViewById(R.id.file_list);
		}
		android.widget.LinearLayout column = new android.widget.LinearLayout(ctx);
		column.setOrientation(android.widget.LinearLayout.VERTICAL);
		android.view.ViewGroup parent = (android.view.ViewGroup) host.getParent();
		host.setVisibility(View.GONE);
		parent.addView(column);
		for (String s : rows) {
			View row = LayoutInflater.from(ctx).inflate(rowLayout, column, false);
			if (textId == R.id.file_name) {
				((android.widget.TextView) row.findViewById(textId)).setText(s);
			} else {
				((android.widget.TextView) row.findViewById(textId)).setText(s);
			}
			column.addView(row);
		}
		draw(root, name, W, 1400);
	}

	private void draw(View root, String name, int w, int h) throws Exception {
		root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
				View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
		root.layout(0, 0, w, h);
		Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
		root.draw(new Canvas(bmp));
		File out = new File("/home/user/Doubao/chats/38457679669434626/.render", name);
		out.getParentFile().mkdirs();
		try (FileOutputStream fos = new FileOutputStream(out)) {
			bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
		}
		System.out.println("rendered -> " + out);
	}
}
