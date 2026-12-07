package ru.playsoftware.j2meloader.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 多选状态的唯一实现：模拟器列表和在线列表共用。
 *
 * 以前两个 Adapter 各写了一份"进入/退出/反选/全选"的逻辑，行为还不一样
 * （一边取消最后一项会自动退出，另一边不会），于是出现了"只选了一个却显示已选 2 项"
 * 这类两边对不上的问题。现在统一走这里：
 * - {@link #enter(String)} 长按进入多选，永远"清空 + 只选这一项"，不累加
 * - {@link #toggle(String)} 反选，取消到空就自动退出多选
 */
public final class SelectionStore {

	private boolean active;
	private final LinkedHashSet<String> keys = new LinkedHashSet<>();

	public boolean isActive() {
		return active;
	}

	public int size() {
		return keys.size();
	}

	public boolean contains(String key) {
		return key != null && keys.contains(key);
	}

	public List<String> keys() {
		return new ArrayList<>(keys);
	}

	/** 长按进入多选：以这一项为唯一选中项重新开始，不叠加之前的选择 */
	public void enter(String key) {
		active = true;
		keys.clear();
		if (key != null) {
			keys.add(key);
		}
	}

	/** 打开多选但保留已有选择（仅用于从外部状态恢复） */
	public void setActive(boolean enabled) {
		if (active == enabled) {
			return;
		}
		active = enabled;
		if (!enabled) {
			keys.clear();
		}
	}

	public void clear() {
		active = false;
		keys.clear();
	}

	/** 反选；取消到空自动退出多选 */
	public void toggle(String key) {
		if (!active || key == null) {
			return;
		}
		if (!keys.remove(key)) {
			keys.add(key);
		}
		if (keys.isEmpty()) {
			active = false;
		}
	}

	/** 全选/取消全选：给定集合里的全部都被选中过，则整体取消 */
	public void toggleAll(Collection<String> all) {
		if (!active) {
			return;
		}
		boolean allSelected = !all.isEmpty();
		for (String key : all) {
			if (!keys.contains(key)) {
				allSelected = false;
				break;
			}
		}
		if (allSelected) {
			keys.clear();
			active = false;
			return;
		}
		keys.clear();
		keys.addAll(all);
	}
}
