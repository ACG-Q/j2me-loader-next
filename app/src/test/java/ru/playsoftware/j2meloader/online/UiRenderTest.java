package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

import ru.playsoftware.j2meloader.R;

/**
 * 用 layoutlib 无关的 Robolectric NATIVE 图形模式，把真实 XML 布局渲染成 PNG，
 * 用来在没有模拟器的机器上肉眼检查 M3 换肤效果。
 * 注意：这是「布局渲染」，不是设备运行截图；数据是示例数据。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h869dp-xxhdpi", application = android.app.Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UiRenderTest {

	private static final int W = 1080;
	private static final int H = 2280;

	private static final String[] TITLES = {
			"“玩”蛋通用版", "三国志·傲世天下", "贪吃蛇 经典加强版", "QQ农场 手机版"
	};
	private static final String[] META = {
			"NewGround · 1.0 · 286 KB", "GameLoft · 2.3.1 · 1.1 MB",
			"Gameloft · 1.4 · 512 KB", "Tencent · 3.0 · 760 KB"
	};

	@Test
	public void renderOnlineGames() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);

		View root = LayoutInflater.from(ctx).inflate(R.layout.fragment_online_games, null);

		View recycler = root.findViewById(R.id.list);
		FrameLayout host = (FrameLayout) recycler.getParent();
		recycler.setVisibility(View.GONE);
		root.findViewById(R.id.progress).setVisibility(View.GONE);

		LinearLayout column = new LinearLayout(ctx);
		column.setOrientation(LinearLayout.VERTICAL);
		host.addView(column, new FrameLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

		addChips(root, ctx);
		for (int i = 0; i < TITLES.length; i++) {
			View row = LayoutInflater.from(ctx).inflate(R.layout.item_online_game, column, false);
			((TextView) row.findViewById(R.id.item_title)).setText(TITLES[i]);
			((TextView) row.findViewById(R.id.item_subtitle)).setText(META[i]);
			ImageView icon = row.findViewById(R.id.item_icon);
			icon.setBackground(null);
			icon.setImageBitmap(art(new int[][]{{0xFF6C5CE7, 0xFFA29BFE}, {0xFF00B894, 0xFF55EFC4},
					{0xFFE17055, 0xFFFAB1A0}, {0xFF0984E3, 0xFF74B9FF}}[i % 4], TITLES[i].charAt(0)));
			View check = row.findViewById(R.id.item_check);
			check.setVisibility(i % 2 == 0 ? View.VISIBLE : View.GONE);
			column.addView(row);
		}
		render(root, "ui-online-games.png");
	}


	private void addChips(View root, Context ctx) {
		com.google.android.material.chip.ChipGroup group = root.findViewById(R.id.category_root);
		View scroll = root.findViewById(R.id.category_root_scroll);
		scroll.setVisibility(View.VISIBLE);
		String[] names = {"全部", "♨️7723分类完整版", "🏢 核心大厂专区", "🎮 经典游戏 (240x320)", "🛠️ 经典软件"};
		for (int i = 0; i < names.length; i++) {
			com.google.android.material.chip.Chip chip = (com.google.android.material.chip.Chip)
					LayoutInflater.from(ctx).inflate(R.layout.chip_filter, group, false);
			chip.setText(names[i]);
			chip.setChecked(i == 0);
			group.addView(chip);
		}
	}

	@Test
	@Config(qualifiers = "w411dp-h869dp-night-xxhdpi", application = android.app.Application.class)
	public void renderOnlineGamesDark() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);
		View root = LayoutInflater.from(ctx).inflate(R.layout.fragment_online_games, null);

		View recycler = root.findViewById(R.id.list);
		FrameLayout host = (FrameLayout) recycler.getParent();
		recycler.setVisibility(View.GONE);
		root.findViewById(R.id.progress).setVisibility(View.GONE);

		LinearLayout column = new LinearLayout(ctx);
		column.setOrientation(LinearLayout.VERTICAL);
		host.addView(column, new FrameLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		addChips(root, ctx);
		addChips(root, ctx);
		for (int i = 0; i < TITLES.length; i++) {
			View row = LayoutInflater.from(ctx).inflate(R.layout.item_online_game, column, false);
			((TextView) row.findViewById(R.id.item_title)).setText(TITLES[i]);
			((TextView) row.findViewById(R.id.item_subtitle)).setText(META[i]);
			ImageView icon = row.findViewById(R.id.item_icon);
			icon.setBackground(null);
			icon.setImageBitmap(art(new int[][]{{0xFF6C5CE7, 0xFFA29BFE}, {0xFF00B894, 0xFF55EFC4},
					{0xFFE17055, 0xFFFAB1A0}, {0xFF0984E3, 0xFF74B9FF}}[i % 4], TITLES[i].charAt(0)));
			column.addView(row);
		}
		render(root, "ui-online-games-dark.png");
	}

	@Test
	public void renderSourceEdit() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);
		View root = LayoutInflater.from(ctx).inflate(R.layout.activity_source_edit, null);
		((TextView) root.findViewById(R.id.script_input)).setText(
				"var BASE = \"https://java.iwkk.cn\";\n\n"
						+ "var source = {\n\tid: \"iwkk\",\n\tname: \"java.iwkk.cn\",\n\n"
						+ "\tcategories: function (parent) {\n"
						+ "\t\tvar url = BASE + \"/api/categories?parent=\" + encodeURIComponent(parent || \"\");\n"
						+ "\t\treturn JSON.parse(host.net(url)).categories || [];\n\t},\n\n"
						+ "\tsearch: function (keyword, page, pageSize, category) {\n"
						+ "\t\tvar url = BASE + \"/api/games?page=\" + page + \"&pageSize=\" + pageSize;\n"
						+ "\t\tif (category) url += \"&category=\" + encodeURIComponent(category);\n"
						+ "\t\tvar res = JSON.parse(host.net(url));\n"
						+ "\t\treturn { total: res.total, page: page, items: res.games };\n\t}\n};\n");
		render(root, "ui-source-edit.png");
	}

	@Test
	public void renderSources() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);
		View root = LayoutInflater.from(ctx).inflate(R.layout.activity_sources, null);
		View recycler = root.findViewById(R.id.list);
		FrameLayout host = (FrameLayout) recycler.getParent();
		recycler.setVisibility(View.GONE);
		LinearLayout column = new LinearLayout(ctx);
		column.setOrientation(LinearLayout.VERTICAL);
		host.addView(column);
		String[] names = {"java.iwkk.cn", "我的源", "本地测试源"};
		String[] meta = {"iwkk · https://java.iwkk.cn", "mygames · https://games.example.com",
				"local · http://192.168.1.10:8080"};
		String[] status = {"脚本 3 KB · 2026/12/02 20:45", "脚本 6 KB · 2026/12/01 11:20",
				"配置或脚本有问题"};
		for (int i = 0; i < names.length; i++) {
			View row = LayoutInflater.from(ctx).inflate(R.layout.item_source, column, false);
			((TextView) row.findViewById(R.id.source_name)).setText(names[i]);
			((TextView) row.findViewById(R.id.source_meta)).setText(meta[i]);
			((TextView) row.findViewById(R.id.source_status)).setText(status[i]);
			row.findViewById(R.id.source_badge).setVisibility(i == 0 ? View.VISIBLE : View.GONE);
			row.findViewById(R.id.source_use).setVisibility(i == 0 ? View.GONE : View.VISIBLE);
			column.addView(row);
		}
		render(root, "ui-sources.png");
	}

	@Test
	public void renderDownloads() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);
		View root = LayoutInflater.from(ctx).inflate(R.layout.activity_downloads, null);
		com.google.android.material.appbar.MaterialToolbar toolbar = root.findViewById(R.id.toolbar);
		toolbar.setTitle("下载队列");
		View recycler = root.findViewById(R.id.list);
		FrameLayout host = (FrameLayout) recycler.getParent();
		recycler.setVisibility(View.GONE);
		LinearLayout column = new LinearLayout(ctx);
		column.setOrientation(LinearLayout.VERTICAL);
		host.addView(column);
		String[] names = {"“玩”蛋通用版", "三国志·傲世天下", "贪吃蛇 经典加强版"};
		String[] status = {"等待中 · 队列第 1 位", "下载中 42% · 386 KB/s", "已完成 · 点击安装"};
		((TextView) root.findViewById(R.id.queue_label)).setText("2 项进行中 · 共 3 项 · 已完成 1 项");
		int[] states = {0, 1, 2};
		for (int i = 0; i < names.length; i++) {
			View row = LayoutInflater.from(ctx).inflate(R.layout.item_download, column, false);
			((TextView) row.findViewById(R.id.download_title)).setText(names[i]);
			((TextView) row.findViewById(R.id.download_status)).setText(status[i]);
			LinearProgressIndicator bar = row.findViewById(R.id.download_progress);
			bar.setVisibility(states[i] == 1 ? View.VISIBLE : View.GONE);
			bar.setProgressCompat(42, false);
			((com.google.android.material.button.MaterialButton) row.findViewById(R.id.download_action))
					.setIconResource(states[i] == 2 ? R.drawable.ic_check_circle
							: states[i] == 1 ? R.drawable.ic_close : R.drawable.ic_close);
			column.addView(row);
		}
		render(root, "ui-downloads.png");
	}


	@Test
	public void renderMainShell() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);
		View shell = LayoutInflater.from(ctx).inflate(R.layout.activity_main, null);
		androidx.fragment.app.FragmentContainerView container = shell.findViewById(R.id.container);

		View page = LayoutInflater.from(ctx).inflate(R.layout.fragment_apps_list, null);
		View recycler = page.findViewById(android.R.id.list);
		FrameLayout host = (FrameLayout) recycler.getParent();
		recycler.setVisibility(View.GONE);
		LinearLayout column = new LinearLayout(ctx);
		column.setOrientation(LinearLayout.VERTICAL);
		host.addView(column, new FrameLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		for (int i = 0; i < 4; i++) {
			View row = LayoutInflater.from(ctx).inflate(R.layout.item_online_game, column, false);
			((TextView) row.findViewById(R.id.item_title)).setText(TITLES[i]);
			((TextView) row.findViewById(R.id.item_subtitle)).setText(META[i]);
			ImageView icon = row.findViewById(R.id.item_icon);
			icon.setBackground(null);
			icon.setImageBitmap(art(new int[][]{{0xFF4952A5, 0xFF9AA0D8}, {0xFF00696E, 0xFF4ECDC4},
					{0xFFB3261E, 0xFFF2A69B}, {0xFF2F5DA8, 0xFF8AB6F9}}[i % 4], TITLES[i].charAt(0)));
			column.addView(row);
		}
		ViewGroup parent = (ViewGroup) container.getParent();
		int index = parent.indexOfChild(container);
		parent.removeView(container);
		parent.addView(page, index, new LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		render(shell, "ui-main-shell.png");
	}

	private static int dp(Context ctx, int v) {
		return (int) (v * ctx.getResources().getDisplayMetrics().density);
	}


	private Bitmap art(int[] colors, char glyph) {
		Bitmap bm = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
		Canvas c = new Canvas(bm);
		Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
		p.setColor(colors[0]);
		c.drawRect(0, 0, 192, 192, p);
		p.setColor(colors[1]);
		c.drawRect(0, 96, 192, 192, p);
		p.setColor(Color.WHITE);
		p.setTextSize(96);
		p.setTextAlign(Paint.Align.CENTER);
		c.drawText(String.valueOf(glyph), 96, 128, p);
		return bm;
	}


	@Test
	public void renderSettings() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);
		LayoutInflater inf = LayoutInflater.from(ctx);
		LinearLayout page = new LinearLayout(ctx);
		page.setOrientation(LinearLayout.VERTICAL);
		page.setBackgroundColor(0xFFFBF8FD);

		String[] groups = {"显示", "运行", "存储", "实验性功能", "其他"};
		String[][] titles = {
				{"界面主题", "语言", "黑色背景", "启用操作栏", "启用状态栏", "显示区域延伸至刘海区域"},
				{"保持屏幕常亮", "原始截图", "开启振动", "配置文件", "工作目录"},
				{"下载目录"},
				{"micro3D 使用提示"},
				{"备份 / 恢复"}
		};
		String[][] subs = {
				{"跟随系统设置", "跟随系统设置", "用于深色主题", "在应用中全屏", "在应用中全屏", ""},
				{"", "禁用屏幕截图的缩放和过滤", "", "", "/storage/emulated/0/Android/data/ru.playsoftware.j2meloader.debug/files"},
				{"/storage/emulated/0/Android/data/ru.playsoftware.j2meloader.debug/files/Download"},
				{"首次运行 3D 游戏时弹出说明"},
				{"导出或导入配置文件"}
		};
		boolean[][][] switchy = {
				{{false}, {false}, {false, true}, {false, true}, {false, true}, {false, true}},
				{{false, true}, {false, true}, {false, true}, {false, false}, {false, false}},
				{{false, false}},
				{{false, true}},
				{{false, false}}
		};
		for (int g = 0; g < groups.length; g++) {
			View header = inf.inflate(R.layout.preference_m3_category, page, false);
			((TextView) header.findViewById(android.R.id.title)).setText(groups[g]);
			page.addView(header);
			for (int i = 0; i < titles[g].length; i++) {
				View row = inf.inflate(R.layout.preference_m3, page, false);
				((TextView) row.findViewById(android.R.id.title)).setText(titles[g][i]);
				TextView sum = row.findViewById(android.R.id.summary);
				if (!subs[g][i].isEmpty()) {
					sum.setText(subs[g][i]);
					sum.setVisibility(View.VISIBLE);
				}
				if (switchy[g][i][0]) {
					ViewGroup frame = row.findViewById(android.R.id.widget_frame);
					View sw = inf.inflate(R.layout.preference_widget_material_switch, frame, false);
					sw.setClickable(false);
					frame.addView(sw);
					if (switchy[g][i].length > 1 && switchy[g][i][1]) {
						((com.google.android.material.materialswitch.MaterialSwitch) sw).setChecked(true);
					}
				}
				page.addView(row);
			}
		}
		render(page, "ui-settings.png");
	}

	private void render(View root, String name) throws Exception {
		root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
				View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
		root.layout(0, 0, W, H);
		Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
		root.draw(new Canvas(bmp));
		File out = new File("/tmp/ui-render", name);
		out.getParentFile().mkdirs();
		try (FileOutputStream fos = new FileOutputStream(out)) {
			bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
		}
		System.out.println("rendered -> " + out);
	}
}
