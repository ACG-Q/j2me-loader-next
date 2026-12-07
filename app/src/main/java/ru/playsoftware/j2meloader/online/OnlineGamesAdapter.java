package ru.playsoftware.j2meloader.online;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import ru.playsoftware.j2meloader.R;

public class OnlineGamesAdapter extends RecyclerView.Adapter<OnlineGamesAdapter.ViewHolder> {

	public interface Callback {
		void onDownload(OnlineGame game);

		void onCancel(DownloadRecord record);

		void onLongPress(OnlineGame game);

		void onSelectionChanged(int count);
	}

	private final List<OnlineGame> items = new ArrayList<>();
	private final Map<String, DownloadRecord> states = new HashMap<>();
	private final Callback callback;
	private final ru.playsoftware.j2meloader.util.SelectionStore selection =
			new ru.playsoftware.j2meloader.util.SelectionStore();

	public OnlineGamesAdapter(Callback callback) {
		this.callback = callback;
	}

	public void submit(List<OnlineGame> list) {
		items.clear();
		keys.clear();
		if (list != null) {
			for (OnlineGame game : list) {
				addDeduped(game);
			}
		}
		notifyDataSetChanged();
	}

	public void append(List<OnlineGame> list) {
		if (list == null || list.isEmpty()) {
			return;
		}
		int start = items.size();
		for (OnlineGame game : list) {
			addDeduped(game);
		}
		int added = items.size() - start;
		if (added > 0) {
			notifyItemRangeInserted(start, added);
		}
	}

	/**
	 * 同一游戏在站点里常被收录成两条（不同目录、不同 id，名字只差全角/半角括号）。
	 * 按 标题+厂商+版本 归一化后合并，重复的那条丢弃；如果后一条才是已安装的，就把先出现的换掉。
	 */
	private boolean addDeduped(OnlineGame game) {
		if (game == null) {
			return false;
		}
		String key = OnlineInstaller.gameKey(game);
		if (key.isEmpty()) {
			items.add(game);
			return true;
		}
		Integer exists = keys.get(key);
		if (exists == null) {
			keys.put(key, items.size());
			items.add(game);
			return true;
		}
		OnlineGame current = items.get(exists);
		if (game.id != null && installedIds.contains(game.id)
				&& (current.id == null || !installedIds.contains(current.id))) {
			items.set(exists, game);
		}
		return false;
	}

	/** 兜住“站点重复收录”：判断已安装时同时看 id 和内容 key */
	private boolean isInstalled(OnlineGame game) {
		if (game == null) {
			return false;
		}
        if (game.id != null && installedIds.contains(game.id)) {
            return true;
        }
		java.util.Set<String> keys = installedKeys;
		return keys != null && keys.contains(OnlineInstaller.gameKey(game));
	}

	public int size() {
		return items.size();
	}

	public boolean isSelectionMode() {
		return selection.isActive();
	}

	public void setSelectionMode(boolean enabled) {
		if (selection.isActive() == enabled) {
			return;
		}
		selection.setActive(enabled);
		notifyDataSetChanged();
		callback.onSelectionChanged(selection.size());
	}

	/** 长按进入多选：一次性完成“开模式 + 只选中这一条”，避免中间态回调 0 被当成退出 */
	public void beginSelection(String id) {
		boolean changed = !selection.isActive() || selection.size() > 0;
		selection.enter(id);
		if (changed) {
			notifyDataSetChanged();
		}
		callback.onSelectionChanged(selection.size());
	}

	public void toggle(String id) {
		if (!selection.isActive() || id == null) {
			return;
		}
		selection.toggle(id);
		if (!selection.isActive()) {
			// 取消到一项不剩 = 自动退出多选，整表重绑把每行的勾选框都收起来
			notifyDataSetChanged();
		} else {
			// 其余情况只刷新被点的那一行，避免所有行同时跑动画
			for (int i = 0; i < items.size(); i++) {
				if (id.equals(items.get(i).id)) {
					notifyItemChanged(i);
					break;
				}
			}
		}
		callback.onSelectionChanged(selection.size());
	}

	/** 全选/取消全选（对齐模拟器列表的多选行为） */
	public void toggleSelectAll() {
		if (!selection.isActive()) {
			return;
		}
		List<String> ids = new ArrayList<>(items.size());
		for (OnlineGame game : items) {
			ids.add(game.id);
		}
		selection.toggleAll(ids);
		notifyDataSetChanged();
		callback.onSelectionChanged(selection.size());
	}

	public List<OnlineGame> selectedGames() {
		List<OnlineGame> result = new ArrayList<>(selection.size());
		for (OnlineGame game : items) {
			if (selection.contains(game.id)) {
				result.add(game);
			}
		}
		return result;
	}

	/** 已安装的在线游戏来源 id：即使下载记录被清掉，也要显示成已下载 */
	private final java.util.Set<String> installedIds = new java.util.HashSet<>();
	/** 已安装条目的内容 key，用来识别站点重复收录的另一条 */
	private final java.util.Set<String> installedKeys = new java.util.HashSet<>();
	/** 列表里每条内容 key 对应的位置，用于去重 */
	private final java.util.Map<String, Integer> keys = new java.util.HashMap<>();

	public void setInstalledIds(java.util.Collection<String> ids) {
		setInstalledInfo(ids, null);
	}

	public void setInstalledInfo(java.util.Collection<String> ids,
								 java.util.Collection<String> contentKeys) {
		installedIds.clear();
		installedKeys.clear();
		if (ids != null) {
			installedIds.addAll(ids);
		}
		if (contentKeys != null) {
			installedKeys.addAll(contentKeys);
		}
		notifyDataSetChanged();
	}

	/** 安装完成后回显“已安装”；标题仍用在线源里的名字，不被本地重命名污染 */
	public void setInstalledInfo(java.util.Collection<String> ids) {
		setInstalledInfo(ids, null);
	}

	/** 下载状态变化时按 id 局部刷新，不整表重绘 */
	public void setState(DownloadRecord record) {
		if (record == null || record.id == null) {
			return;
		}
		states.put(record.id, record);
		for (int i = 0; i < items.size(); i++) {
			if (record.id.equals(items.get(i).id)) {
				notifyItemChanged(i);
				return;
			}
		}
	}

	@NonNull
	@Override
	public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		View view = LayoutInflater.from(parent.getContext())
				.inflate(R.layout.item_online_game, parent, false);
		return new ViewHolder(view);
	}

	@Override
	public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
		final OnlineGame game = items.get(position);
		final boolean installed = isInstalled(game);
		holder.title.setText(game.title);
		OnlineIconCache.load(holder.itemView.getContext(), holder.icon, game.iconUrl, game.id);

		holder.installed.setVisibility(View.GONE);
		final DownloadRecord record = states.get(game.id);
		final boolean checked = selection.isActive() && selection.contains(game.id);
		holder.check.setVisibility(View.GONE);
		holder.rowCheck.setVisibility(selection.isActive() ? View.VISIBLE : View.GONE);
		holder.rowCheck.setChecked(checked);
		if (holder.itemView instanceof com.google.android.material.card.MaterialCardView) {
			com.google.android.material.card.MaterialCardView card =
					(com.google.android.material.card.MaterialCardView) holder.itemView;
			if (checked) {
				card.setStrokeWidth(holder.itemView.getResources()
						.getDimensionPixelSize(R.dimen.app_item_stroke));
				card.setStrokeColor(ru.playsoftware.j2meloader.util.ToolbarTint.resolveColor(
						holder.itemView.getContext(),
						androidx.appcompat.R.attr.colorPrimary));
			} else {
				card.setStrokeWidth(0);
			}
		}

		if (record != null && record.isActive()) {
			holder.progress.setVisibility(View.VISIBLE);
			holder.action.setVisibility(View.GONE);
			int percent = record.percent();
			holder.subtitle.setText(percent >= 0
					? holder.itemView.getContext().getString(R.string.online_downloading, percent)
					: describe(game));
		} else if (installed) {
			// 已经装进模拟器：显示“已安装”，副标题带上本地厂商/版本
			holder.progress.setVisibility(View.GONE);
			holder.action.setVisibility(View.GONE);
			holder.installed.setVisibility(selection.isActive() ? View.GONE : View.VISIBLE);
			holder.subtitle.setText(holder.itemView.getContext().getString(
					R.string.online_installed, describe(game)));
		} else if (record != null && record.state == DownloadCenter.STATE_DONE) {
			holder.progress.setVisibility(View.GONE);
			holder.action.setVisibility(View.GONE);
			holder.subtitle.setText(R.string.online_downloaded);
		} else {
			holder.progress.setVisibility(View.GONE);
			holder.action.setVisibility(selection.isActive() ? View.GONE : View.VISIBLE);
			holder.subtitle.setText(record != null && record.state == DownloadCenter.STATE_FAILED
					&& record.error != null ? record.error : describe(game));
		}

		holder.itemView.setOnLongClickListener(v -> {
			callback.onLongPress(game);
			return true;
		});
		holder.itemView.setOnClickListener(v -> {
			if (selection.isActive()) {
				toggle(game.id);
				return;
			}
			if (record != null && record.isActive()) {
				callback.onCancel(record);
			} else {
				callback.onDownload(game);
			}
		});
		holder.action.setOnClickListener(v -> {
			DownloadRecord current = states.get(game.id);
			if (current != null && current.isActive()) {
				callback.onCancel(current);
			} else {
				callback.onDownload(game);
			}
		});
	}

	private static String describe(OnlineGame game) {
		String vendor = game.vendor == null || game.vendor.isEmpty() ? "未知" : game.vendor;
		String version = game.version == null || game.version.isEmpty() ? "" : " · " + game.version;
		return vendor + version;
	}

	@Override
	public int getItemCount() {
		return items.size();
	}

	static class ViewHolder extends RecyclerView.ViewHolder {
		final ImageView icon;
		final ImageView check;
		final com.google.android.material.checkbox.MaterialCheckBox rowCheck;
		final TextView title;
		final TextView subtitle;
		final MaterialButton action;
		final ImageView installed;
		final CircularProgressIndicator progress;

		ViewHolder(@NonNull View itemView) {
			super(itemView);
			icon = itemView.findViewById(R.id.item_icon);
			check = itemView.findViewById(R.id.item_check);
			rowCheck = itemView.findViewById(R.id.item_row_check);
			title = itemView.findViewById(R.id.item_title);
			subtitle = itemView.findViewById(R.id.item_subtitle);
			action = itemView.findViewById(R.id.item_action);
			installed = itemView.findViewById(R.id.item_installed);
			progress = itemView.findViewById(R.id.item_progress);
		}
	}
}
