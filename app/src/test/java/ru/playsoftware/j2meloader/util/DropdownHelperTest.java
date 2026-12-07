package ru.playsoftware.j2meloader.util;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.widget.ArrayAdapter;

import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

/**
 * 设置页的 4 个下拉都走 {@link DropdownHelper#bind}。这里守住一个曾经漏掉的关键点：
 * bind 必须把 adapter 真正挂到 view 上，否则点击时 getAdapter() 为 null，弹层不会展开。
 */
@RunWith(RobolectricTestRunner.class)
public class DropdownHelperTest {

	private MaterialAutoCompleteTextView newView() {
		Context ctx = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
				com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
		return new MaterialAutoCompleteTextView(ctx);
	}

	private ArrayAdapter<CharSequence> newAdapter(MaterialAutoCompleteTextView view) {
		return new ArrayAdapter<>(view.getContext(), android.R.layout.simple_list_item_1,
				new String[]{"Theme A", "Theme B", "Theme C"});
	}

	@Test
	public void bindInstallsAdapterSoDropdownCanOpen() {
		MaterialAutoCompleteTextView view = newView();
		ArrayAdapter<CharSequence> adapter = newAdapter(view);

		DropdownHelper.bind(view, adapter, position -> {
		});

		assertNotNull("bind 之后 getAdapter 不能为 null，否则点不开", view.getAdapter());
		assertEquals(3, view.getAdapter().getCount());
		assertSame(adapter, DropdownHelper.adapterOf(view));
	}

	@Test
	public void bindThenSetAdapterStillWorks() {
		// 配置页 M3Dropdown 的用法：先 bind(null)，稍后再 setAdapter
		MaterialAutoCompleteTextView view = newView();
		DropdownHelper.bind(view, null, position -> {
		});
		ArrayAdapter<CharSequence> adapter = newAdapter(view);
		DropdownHelper.setAdapter(view, adapter);

		assertEquals(3, view.getAdapter().getCount());
	}

	@Test
	public void selectValueShowsMatchingEntry() {
		MaterialAutoCompleteTextView view = newView();
		ArrayAdapter<CharSequence> adapter = newAdapter(view);
		DropdownHelper.bind(view, adapter, position -> {
		});

		int index = DropdownHelper.selectValue(view,
				new CharSequence[]{"Theme A", "Theme B", "Theme C"},
				new CharSequence[]{"a", "b", "c"}, "c");

		assertEquals(2, index);
		assertEquals("Theme C", view.getText().toString());
	}

	@Test
	public void selectUnknownValueClearsText() {
		MaterialAutoCompleteTextView view = newView();
		DropdownHelper.bind(view, newAdapter(view), position -> {
		});

		int index = DropdownHelper.selectValue(view,
				new CharSequence[]{"Theme A", "Theme B"},
				new CharSequence[]{"a", "b"}, "zzz");

		assertEquals(-1, index);
		assertEquals("", view.getText().toString());
	}
}
