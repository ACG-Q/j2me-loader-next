package ru.playsoftware.j2meloader.util;

import androidx.activity.OnBackPressedCallback;

/**
 * 列表页"返回键先退出多选"的统一实现。
 *
 * 以前模拟器列表和在线列表各写了一个匿名 OnBackPressedCallback，
 * 行为细节（是否提示、是否只退出多选）各不一样。现在统一用一个回调：
 * 进多选时 setEnabled(true)，退出多选时 setEnabled(false)。
 */
public final class SelectionBackCallback extends OnBackPressedCallback {

	private final Runnable onExit;

	public SelectionBackCallback(Runnable onExit) {
		super(false);
		this.onExit = onExit;
	}

	@Override
	public void handleOnBackPressed() {
		onExit.run();
	}
}
