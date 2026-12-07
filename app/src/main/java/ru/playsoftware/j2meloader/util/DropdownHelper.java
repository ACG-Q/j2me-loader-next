package ru.playsoftware.j2meloader.util;

import android.widget.ArrayAdapter;
import android.widget.Filter;

import androidx.annotation.Nullable;

import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.util.function.IntConsumer;

import ru.playsoftware.j2meloader.R;

/**
 * M3 暴露式下拉的唯一实现：配置页的 Select 和设置页的 DropdownPreference 共用。
 *
 * 以前配置页写了一个自用的 M3Dropdown，设置页又用系统 ListPreference（点开是单选对话框），
 * 同一个 App 里出现两种下拉视觉。现在两边都用 MaterialAutoCompleteTextView，
 * 弹层、箭头、选中态由这里统一处理。
 */
public final class DropdownHelper {

	private DropdownHelper() {
	}

	/** 把下拉容器接上适配器：点一下展开弹层，选中后回调下标 */
	public static void bind(MaterialAutoCompleteTextView view, ArrayAdapter<?> adapter,
							IntConsumer onSelect) {
		// adapter 必须真的挂到 view 上，否则点一下 getAdapter() 是 null，弹层不会展开
		if (adapter != null) {
			setAdapter(view, adapter);
		} else {
			view.setTag(R.id.dropdown_adapter, null);
		}
		view.setThreshold(0);
		view.setKeyListener(null);
		view.setCursorVisible(false);
		view.setOnClickListener(v -> {
			if (view.getAdapter() != null && view.getAdapter().getCount() > 0) {
				view.showDropDown();
			}
		});
		view.setOnFocusChangeListener((v, hasFocus) -> {
			if (hasFocus) {
				view.clearFocus();
				view.performClick();
			}
		});
		if (onSelect != null) {
			view.setOnItemClickListener((parent, v, position, id) -> onSelect.accept(position));
		}
	}

	public static void setAdapter(MaterialAutoCompleteTextView view, ArrayAdapter<?> adapter) {
		view.setTag(R.id.dropdown_adapter, adapter);
		view.setAdapter(adapter);
	}

	@Nullable
	public static ArrayAdapter<?> adapterOf(MaterialAutoCompleteTextView view) {
		Object tag = view.getTag(R.id.dropdown_adapter);
		return tag instanceof ArrayAdapter ? (ArrayAdapter<?>) tag : null;
	}

	/** 显示下标对应的条目文本；-1 表示清空 */
	public static void showIndex(MaterialAutoCompleteTextView view, int index) {
		ArrayAdapter<?> adapter = adapterOf(view);
		if (adapter == null || index < 0 || index >= adapter.getCount()) {
			setText(view, "");
			return;
		}
		Object item = adapter.getItem(index);
		setText(view, item == null ? "" : item.toString());
	}

	/** 静默填文本（不触发过滤），并保证弹层内容完整 */
	public static void setText(MaterialAutoCompleteTextView view, @Nullable CharSequence text) {
		view.setText(text == null ? "" : text, false);
		ArrayAdapter<?> adapter = adapterOf(view);
		if (adapter != null) {
			Filter filter = adapter.getFilter();
			if (filter != null) {
				filter.filter("", null);
			}
		}
		if (view.getText() != null) {
			view.setSelection(view.getText().length());
		}
	}

	/**
	 * 按值定位并显示对应条目。
	 *
	 * @return 命中的下标；未命中返回 -1 并清空文本
	 */
	public static int selectValue(MaterialAutoCompleteTextView view,
								  CharSequence[] entries, CharSequence[] values, String value) {
		if (entries == null || values == null) {
			return -1;
		}
		int index = -1;
		for (int i = 0; i < values.length && i < entries.length; i++) {
			if (values[i] != null && values[i].toString().equals(value)) {
				index = i;
				break;
			}
		}
		showIndex(view, index);
		return index;
	}
}
