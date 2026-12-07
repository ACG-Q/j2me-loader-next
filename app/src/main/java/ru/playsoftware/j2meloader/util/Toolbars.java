package ru.playsoftware.j2meloader.util;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;

import com.google.android.material.appbar.MaterialToolbar;

import ru.playsoftware.j2meloader.R;

/**
 * 列表页工具栏的统一初始化 / 多选态切换。
 *
 * 以前模拟器列表和在线列表各写一遍"清菜单、换返回箭头、还原菜单"，
 * 细节（是否着色、是否恢复标题）各自漏掉其中一步，导致两个页面多选后长得不一样。
 */
public final class Toolbars {

	private Toolbars() {
	}

	public static void init(MaterialToolbar toolbar, Toolbar.OnMenuItemClickListener listener) {
		if (toolbar == null) {
			return;
		}
		toolbar.setOnMenuItemClickListener(listener);
		ToolbarTint.apply(toolbar);
	}

	/** 进入多选：换选择菜单 + 左侧返回箭头，点箭头等同取消选择 */
	public static void enterSelection(MaterialToolbar toolbar, int menuRes, Runnable onBack) {
		if (toolbar == null) {
			return;
		}
		toolbar.getMenu().clear();
		toolbar.inflateMenu(menuRes);
		toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
		toolbar.setNavigationContentDescription(
				androidx.appcompat.R.string.abc_action_bar_up_description);
		toolbar.setNavigationOnClickListener(v -> onBack.run());
		ToolbarTint.apply(toolbar);
	}

	/** 退出多选：还原本页菜单、去掉返回箭头 */
	public static void leaveSelection(MaterialToolbar toolbar, int menuRes, int titleRes) {
		if (toolbar == null) {
			return;
		}
		toolbar.getMenu().clear();
		toolbar.inflateMenu(menuRes);
		Drawable none = null;
		toolbar.setNavigationIcon(none);
		toolbar.setNavigationOnClickListener(null);
		if (titleRes != 0) {
			toolbar.setTitle(titleRes);
		}
		ToolbarTint.apply(toolbar);
	}

	/** 空态文案：既支持 TextView，也支持带标题的容器，避免硬转型崩溃 */
	public static void setEmptyText(View emptyView, CharSequence message) {
		if (emptyView == null) {
			return;
		}
		if (emptyView instanceof TextView) {
			((TextView) emptyView).setText(message);
			return;
		}
		View title = emptyView.findViewById(R.id.empty_text);
		if (title instanceof TextView) {
			((TextView) title).setText(message);
		}
	}
}
