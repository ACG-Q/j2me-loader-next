package ru.playsoftware.j2meloader.util;

import android.view.View;

import androidx.annotation.NonNull;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * 统一 M3 托盘的展开行为。
 *
 * 不处理的话 BottomSheet 默认会停在一个「半展开」的折叠高度上：
 * 手指向上拖能把面板拉高，向下拖却直接被面板吃掉，里面列表只能往上滚不能往下滚。
 * 这里在 show 之后强制 expanded + 跳过折叠态，滚动手势才交还给列表。
 */
public final class M3Sheet {

	private M3Sheet() {
	}

	public static void apply(@NonNull BottomSheetDialog dialog) {
		dialog.setOnShowListener(d -> {
			View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
			if (sheet == null) {
				return;
			}
			BottomSheetBehavior<?> behavior = BottomSheetBehavior.from(sheet);
			behavior.setSkipCollapsed(true);
			behavior.setFitToContents(true);
			behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
		});
	}

	/** 内容超过屏幕这个比例就让列表自己滚，面板不再长高 */
	public static int maxContentHeight(View anyView) {
		return (int) (anyView.getResources().getDisplayMetrics().heightPixels * 0.55f);
	}
}
