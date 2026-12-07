package ru.playsoftware.j2meloader.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;
import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.playsoftware.j2meloader.R;

/**
 * 校验 M3 组件落地情况：
 * 1. 两个板块的搜索框都是 TextInputLayout，常显不折叠；
 * 2. 每个板块自带 MaterialToolbar，菜单互不重叠；
 * 3. 设置页开关用的是 MaterialSwitch，且 id 与 androidx.preference 期望的一致。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h869dp-xxhdpi", application = android.app.Application.class)
public class M3WidgetsTest {

	@Test
	public void bothTabsUseMaterialSearchBox() {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);

		View emulator = LayoutInflater.from(ctx).inflate(R.layout.fragment_apps_list, null);
		View library = LayoutInflater.from(ctx).inflate(R.layout.fragment_online_games, null);

		assertNotNull(emulator.findViewById(R.id.toolbar));
		assertNotNull(library.findViewById(R.id.toolbar));
		assertTrue(emulator.findViewById(R.id.search_box) instanceof TextInputLayout);
		assertTrue(library.findViewById(R.id.search_box) instanceof TextInputLayout);
		assertTrue(emulator.findViewById(R.id.search_input) instanceof TextInputEditText);
		assertTrue(library.findViewById(R.id.search_input) instanceof TextInputEditText);

		com.google.android.material.appbar.MaterialToolbar emuBar = emulator.findViewById(R.id.toolbar);
		com.google.android.material.appbar.MaterialToolbar libBar = library.findViewById(R.id.toolbar);
		assertNotNull("模拟器顶栏缺少排序菜单", emuBar.getMenu().findItem(R.id.action_sort));
		assertNotNull("模拟器顶栏缺少更多菜单", emuBar.getMenu().findItem(R.id.action_more));
		assertNotNull("游戏库顶栏缺少下载队列", libBar.getMenu().findItem(R.id.action_queue));
		assertEquals("两个板块的菜单不应互相污染",
				null, libBar.getMenu().findItem(R.id.action_sort));
		assertEquals("两个板块的菜单不应互相污染",
				null, emuBar.getMenu().findItem(R.id.action_queue));
	}

	@Test
	public void settingsStillHaveAllKeysAndMaterialSwitch() throws Exception {
		Context ctx = ApplicationProvider.getApplicationContext();
		ctx.setTheme(R.style.AppTheme);

		// preferences.xml 一个 key 都不能少
		java.util.Set<String> keys = new java.util.HashSet<>();
		org.xmlpull.v1.XmlPullParser parser = ctx.getResources().getXml(R.xml.preferences);
		int event;
		while ((event = parser.next()) != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
			if (event == org.xmlpull.v1.XmlPullParser.START_TAG) {
				String key = null;
				for (int i = 0; i < parser.getAttributeCount(); i++) {
					if ("key".equals(parser.getAttributeName(i))) {
						key = parser.getAttributeValue(i);
					}
				}
				if (key != null) {
					keys.add(key);
				}
			}
		}
		String[] expected = {"pref_theme", "pref_language", "pref_black_background",
				"pref_actionbar_switch", "pref_statusbar_switch", "pref_add_cutout_area",
				"pref_wakelock_switch", "pref_screenshot_switch", "pref_vibration_switch",
				"pref_default_settings", "emulator_dir", "pref_backup", "micro3d_using_message",
				"pref_download_dir"};
		for (String key : expected) {
			assertTrue("设置项被删了: " + key, keys.contains(key));
		}

		// 自定义 widgetLayout 必须是 M3 的 MaterialSwitch，且 id 与 Preference 期望一致
		assertEquals(androidx.preference.R.id.switchWidget, R.id.switchWidget);
		View row = LayoutInflater.from(ctx).inflate(
				R.layout.preference_widget_material_switch, new FrameLayout(ctx), false);
		assertTrue(row instanceof MaterialSwitch);
	}
}
