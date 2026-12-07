package ru.playsoftware.j2meloader.config;

import android.widget.ArrayAdapter;

import androidx.annotation.Nullable;

import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.util.function.IntConsumer;

import ru.playsoftware.j2meloader.util.DropdownHelper;

/**
 * 配置页的 M3 内联下拉。对上层保留 Spinner 那套「按索引选中」的用法，
 * 底层与设置页的 DropdownPreference 共用 {@link DropdownHelper}，保证两处视觉与行为一致。
 */
class M3Dropdown {
	private final MaterialAutoCompleteTextView view;
	private int selected = -1;
	@Nullable
	private IntConsumer listener;

	M3Dropdown(MaterialAutoCompleteTextView view) {
		this.view = view;
		DropdownHelper.bind(view, null, position -> {
			selected = position;
			render();
			if (listener != null) {
				listener.accept(position);
			}
		});
	}

	void setAdapter(ArrayAdapter<?> adapter) {
		DropdownHelper.setAdapter(view, adapter);
		render();
	}

	@Nullable
	ArrayAdapter<?> getAdapter() {
		return DropdownHelper.adapterOf(view);
	}

	void setSelection(int position) {
		selected = position;
		render();
	}

	int getSelectedItemPosition() {
		return selected;
	}

	@Nullable
	Object getItem(int position) {
		ArrayAdapter<?> adapter = getAdapter();
		if (adapter == null || position < 0 || position >= adapter.getCount()) {
			return null;
		}
		return adapter.getItem(position);
	}

	@Nullable
	Object getSelectedItem() {
		return getItem(selected);
	}

	void setOnItemSelectedListener(@Nullable IntConsumer listener) {
		this.listener = listener;
	}

	private void render() {
		DropdownHelper.showIndex(view, selected);
	}
}
