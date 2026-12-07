package ru.playsoftware.j2meloader.settings;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.radiobutton.MaterialRadioButton;

import java.util.function.Consumer;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.util.M3Sheet;

/**
 * M3 底部托盘单选：语言 / 游戏图标 / 下载目录共用。
 *
 * 选中即收起；回调交给调用方去写设置，本类不碰 SharedPreferences。
 */
public final class SheetChooser {

	private SheetChooser() {
	}

	public static void show(@NonNull Context context,
							@Nullable CharSequence title,
							@Nullable CharSequence desc,
							@NonNull CharSequence[] entries,
							@NonNull CharSequence[] values,
							@Nullable String currentValue,
							@NonNull Consumer<String> onPick) {
		BottomSheetDialog dialog = new BottomSheetDialog(context);
		View content = LayoutInflater.from(context).inflate(R.layout.sheet_choice, null, false);
		dialog.setContentView(content);

		TextView titleView = content.findViewById(R.id.sheet_title);
		TextView descView = content.findViewById(R.id.sheet_desc);
		if (title != null) {
			titleView.setText(title);
		} else {
			titleView.setVisibility(View.GONE);
		}
		if (desc != null) {
			descView.setText(desc);
		} else {
			descView.setVisibility(View.GONE);
		}

		LinearLayout list = content.findViewById(R.id.sheet_list);
		int checked = -1;
		for (int i = 0; i < values.length; i++) {
			if (currentValue != null && currentValue.equals(String.valueOf(values[i]))) {
				checked = i;
				break;
			}
		}
		for (int i = 0; i < entries.length && i < values.length; i++) {
			View item = LayoutInflater.from(context)
					.inflate(R.layout.item_sheet_choice, list, false);
			TextView name = item.findViewById(R.id.choice_name);
			MaterialRadioButton radio = item.findViewById(R.id.choice_radio);
			name.setText(entries[i]);
			radio.setChecked(i == checked);
			if (i == checked) {
				name.setTextColor(ThemeColors.primary(context));
			}
			final String picked = String.valueOf(values[i]);
			item.setOnClickListener(v -> {
				radio.setChecked(true);
				onPick.accept(picked);
				dialog.dismiss();
			});
			list.addView(item);
		}

		// 官方 BottomSheet 不会替长列表限高：内容比屏幕高时它会顶出屏幕并裁掉，
		// 而且内部列表拿不到滚动空间。这里只做一次真实测量，超限时把托盘封顶，
		// 再把列表切成 weight=1 的可滚动区，滚动仍交给 NestedScrollView 与 behavior 协同。
		NestedScrollView scroll = content.findViewById(R.id.sheet_scroll);
		if (scroll != null) {
			int screenW = context.getResources().getDisplayMetrics().widthPixels;
			int screenH = context.getResources().getDisplayMetrics().heightPixels;
			content.measure(
					View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY),
					View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
			int desired = content.getMeasuredHeight();
			int maxHeight = (int) (screenH * 0.92f);
			if (desired > maxHeight) {
				ViewGroup.LayoutParams lp = content.getLayoutParams();
				if (lp != null) {
					lp.height = maxHeight;
					content.setLayoutParams(lp);
				}
				LinearLayout.LayoutParams slp =
						(LinearLayout.LayoutParams) scroll.getLayoutParams();
				slp.height = 0;
				slp.weight = 1f;
				scroll.setLayoutParams(slp);
			}
		}

		// 边到边下托盘要避开手势条；注意保留 layout 自己的底部留白，
		// 直接 setPadding(0,0,0,bottom) 会把 16dp 内边距清掉，最后一项就会贴边被切
		final int paddingBottom = content.getPaddingBottom();
		final int paddingLeft = content.getPaddingLeft();
		final int paddingTop = content.getPaddingTop();
		final int paddingRight = content.getPaddingRight();
		ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
			Insets bars = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
			v.setPadding(paddingLeft, paddingTop, paddingRight, paddingBottom + bars.bottom);
			return insets;
		});

		M3Sheet.apply(dialog);
		Window window = dialog.getWindow();
		if (window != null) {
			window.setDimAmount(0.42f);
		}
		dialog.show();
	}
}
