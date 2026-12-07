package ru.playsoftware.j2meloader.settings;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import ru.playsoftware.j2meloader.R;

/**
 * 设置页的「取值行」：只显示标题 + 当前值 + chevron，点击不在原地弹下拉。
 *
 * 值域仍然是 entries / entryValues 那套（见 arrays.xml），持久化仍走 Preference，
 * 所以原有设置的读写、默认值、迁移都不受影响；只是交互改成
 * 「点一下跳到二级页（主题）或底部托盘（语言 / 游戏图标 / 下载目录）」。
 *
 * 具体弹出什么，由使用方 setOnPreferenceClickListener 决定，本类不关心。
 */
public class DropdownPreference extends Preference {

	private CharSequence[] entries = new CharSequence[0];
	private CharSequence[] entryValues = new CharSequence[0];
	private String value;

	private TextView valueView;
	/** 右侧值的替代文案，例如自定义下载目录要显示路径而不是「自定义」 */
	private CharSequence displayOverride;

	public DropdownPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
		super(context, attrs, defStyleAttr, defStyleRes);
		setLayoutResource(R.layout.preference_setting_row);
		readAttrs(context, attrs, defStyleAttr, defStyleRes);
	}

	public DropdownPreference(Context context, AttributeSet attrs, int defStyleAttr) {
		this(context, attrs, defStyleAttr, 0);
	}

	public DropdownPreference(Context context, AttributeSet attrs) {
		this(context, attrs, 0, 0);
	}

	public DropdownPreference(Context context) {
		this(context, null, 0, 0);
	}

	private void readAttrs(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
		if (attrs == null) {
			return;
		}
		TypedArray a = context.obtainStyledAttributes(attrs,
				R.styleable.DropdownPreference, defStyleAttr, defStyleRes);
		try {
			CharSequence[] e = a.getTextArray(R.styleable.DropdownPreference_android_entries);
			if (e != null) {
				entries = e;
			}
			CharSequence[] v = a.getTextArray(R.styleable.DropdownPreference_android_entryValues);
			if (v != null) {
				entryValues = v;
			}
		} finally {
			a.recycle();
		}
	}

	public void setEntries(CharSequence[] entries) {
		this.entries = entries == null ? new CharSequence[0] : entries;
		render();
	}

	public void setEntryValues(CharSequence[] entryValues) {
		this.entryValues = entryValues == null ? new CharSequence[0] : entryValues;
		render();
	}

	public CharSequence[] getEntries() {
		return entries;
	}

	public CharSequence[] getEntryValues() {
		return entryValues;
	}

	public void setDisplayOverride(@Nullable CharSequence text) {
		displayOverride = text;
		render();
	}

	public String getValue() {
		return value;
	}

	public void setValue(String value) {
		this.value = value;
		persistString(value);
		render();
	}

	@Override
	protected Object onGetDefaultValue(TypedArray a, int index) {
		return a.getString(index);
	}

	@Override
	protected void onSetInitialValue(@Nullable Object defaultValue) {
		String defaultString = defaultValue instanceof String ? (String) defaultValue : null;
		value = getPersistedString(defaultString);
		render();
	}

	@Override
	public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
		super.onBindViewHolder(holder);
		valueView = (TextView) holder.findViewById(R.id.preference_value);
		// 自己挂点击，避免依赖父类对不同 layout 的可选行为
		holder.itemView.setOnClickListener(v -> performClick());
		render();
	}

	/** 没有点击监听时不做任何事，避免旧的下拉逻辑残留 */
	@Override
	protected void onClick() {
	}

	private void render() {
		if (valueView == null) {
			return;
		}
		CharSequence current = displayOverride != null ? displayOverride : currentEntry();
		valueView.setText(current == null ? "" : current);
	}

	@Nullable
	private CharSequence currentEntry() {
		if (value == null) {
			return null;
		}
		for (int i = 0; i < entryValues.length && i < entries.length; i++) {
			if (value.equals(String.valueOf(entryValues[i]))) {
				return entries[i];
			}
		}
		return null;
	}

	/** 当前值对应的下标，未命中返回 -1 */
	public int findValueIndex() {
		if (value == null) {
			return -1;
		}
		for (int i = 0; i < entryValues.length; i++) {
			if (value.equals(String.valueOf(entryValues[i]))) {
				return i;
			}
		}
		return -1;
	}
}
