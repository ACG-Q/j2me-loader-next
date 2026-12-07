package ru.playsoftware.j2meloader.applist;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.databinding.ListRowJarBinding;

/**
 * 模拟器列表：分段展示「最近运行 / 全部游戏」，行右侧是运行按钮。
 * 点击行交给 Fragment 弹底部操作单，点击播放按钮直接运行。
 */
class AppsListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements Filterable {

	/** 多选状态变化：count 为 0 表示已退出多选 */
	interface SelectionListener {
		void onSelectionChanged(int count);
	}

	interface AppActionListener {
		void onAppClicked(AppItem item);

		void onRunClicked(AppItem item);
	}

	private static final int TYPE_HEADER = 0;
	private static final int TYPE_APP = 1;
	private static final int MAX_RECENT = 6;

	private static class Row {
		final String header;
		final AppItem item;

		Row(String header) {
			this.header = header;
			this.item = null;
		}

		Row(AppItem item) {
			this.header = null;
			this.item = item;
		}
	}

	private final AppActionListener actionListener;
	private final AppFilter appFilter = new AppFilter();

	private SelectionListener selectionListener;
	private final ru.playsoftware.j2meloader.util.SelectionStore selection =
			new ru.playsoftware.j2meloader.util.SelectionStore();

	private final List<AppItem> all = new ArrayList<>();
	private final List<AppItem> visible = new ArrayList<>();
	private final List<String> recentPaths = new ArrayList<>();
	private final List<Row> rows = new ArrayList<>();

	private CharSequence filterConstraint;
	private View emptyView;

	AppsListAdapter(AppActionListener actionListener) {
		this.actionListener = actionListener;
	}

	void setSelectionListener(SelectionListener listener) {
		this.selectionListener = listener;
	}

	boolean isSelectionMode() {
		return selection.isActive();
	}

	int getSelectedCount() {
		return selection.size();
	}

	java.util.List<AppItem> getSelectedItems() {
		java.util.List<AppItem> result = new ArrayList<>();
		for (AppItem item : all) {
			if (selection.contains(item.getPath())) {
				result.add(item);
			}
		}
		return result;
	}

	private void enterSelection(AppItem item) {
		selection.enter(item.getPath());
		refreshAllRows();
	}

	void exitSelection() {
		if (!selection.isActive()) {
			return;
		}
		selection.clear();
		refreshAllRows();
	}

	void toggleSelection(AppItem item) {
		if (!selection.isActive()) {
			return;
		}
		selection.toggle(item.getPath());
		refreshAllRows();
	}

	/** 全选当前可见（过滤后）的条目；已全选则取消全选 */
	void toggleSelectAll() {
		if (!selection.isActive()) {
			return;
		}
		List<String> paths = new ArrayList<>(visible.size());
		for (AppItem item : visible) {
			paths.add(item.getPath());
		}
		selection.toggleAll(paths);
		refreshAllRows();
	}

	private void refreshAllRows() {
		// 行数可能正被异步 filter 改写，用局部刷新会和 rows 对不上，直接整表刷新更稳
		notifyDataSetChanged();
		if (selectionListener != null) {
			selectionListener.onSelectionChanged(selection.size());
		}
	}

	void setItems(List<AppItem> items) {
		all.clear();
		all.addAll(items);
		appFilter.filter(filterConstraint);
	}

	/** 最近运行过的路径，最近用的排前面 */
	void setRecentPaths(List<String> paths) {
		recentPaths.clear();
		recentPaths.addAll(paths);
		rebuildRows();
	}

	@Override
	public int getItemCount() {
		return rows.size();
	}

	@Override
	public int getItemViewType(int position) {
		return rows.get(position).header != null ? TYPE_HEADER : TYPE_APP;
	}

	@NonNull
	@Override
	public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		LayoutInflater inflater = LayoutInflater.from(parent.getContext());
		if (viewType == TYPE_HEADER) {
			return new HeaderViewHolder(inflater.inflate(R.layout.list_section_header, parent, false));
		}
		return new AppViewHolder(ListRowJarBinding.inflate(inflater, parent, false));
	}

	@Override
	public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
		Row row = rows.get(position);
		if (holder instanceof HeaderViewHolder) {
			((HeaderViewHolder) holder).bind(row.header);
		} else {
			((AppViewHolder) holder).onBind(row.item);
		}
	}

	@Override
	public Filter getFilter() {
		return appFilter;
	}

	void setEmptyView(View emptyView) {
		this.emptyView = emptyView;
	}

	private void rebuildRows() {
		rows.clear();
		boolean searching = filterConstraint != null && filterConstraint.toString().trim().length() > 0;
		Set<Integer> shownIds = new HashSet<>();
		if (!searching && !recentPaths.isEmpty()) {
			List<AppItem> recents = new ArrayList<>();
			for (String path : recentPaths) {
				if (recents.size() >= MAX_RECENT) {
					break;
				}
				for (AppItem item : visible) {
					if (path.equals(item.getPathExt())) {
						recents.add(item);
						shownIds.add(item.getId());
						break;
					}
				}
			}
			if (!recents.isEmpty()) {
				rows.add(new Row(headerText(R.string.section_recent)));
				for (AppItem item : recents) {
					rows.add(new Row(item));
				}
			}
		}
		List<AppItem> rest = new ArrayList<>();
		for (AppItem item : visible) {
			if (!shownIds.contains(item.getId())) {
				rest.add(item);
			}
		}
		if (!rest.isEmpty()) {
			if (!searching) {
				rows.add(new Row(headerText(R.string.section_all_games)));
			}
			for (AppItem item : rest) {
				rows.add(new Row(item));
			}
		}
		notifyDataSetChanged();
		updateEmptyView();
	}

	private String headerText(int resId) {
		return emptyView == null ? "" : emptyView.getResources().getString(resId);
	}

	private void updateEmptyView() {
		if (emptyView == null) {
			return;
		}
		if (!rows.isEmpty()) {
			emptyView.setVisibility(View.GONE);
			return;
		}
		if (all.isEmpty()) {
			ru.playsoftware.j2meloader.util.Toolbars.setEmptyText(emptyView,
					emptyView.getResources().getString(R.string.no_data_for_display));
		} else {
			ru.playsoftware.j2meloader.util.Toolbars.setEmptyText(emptyView,
					emptyView.getResources().getString(R.string.msg_no_matches, filterConstraint));
		}
		emptyView.setVisibility(View.VISIBLE);
	}



	static class HeaderViewHolder extends RecyclerView.ViewHolder {
		private final TextView title;

		HeaderViewHolder(View itemView) {
			super(itemView);
			title = itemView.findViewById(R.id.section_title);
		}

		void bind(String header) {
			title.setText(header);
		}
	}

	class AppViewHolder extends RecyclerView.ViewHolder {
		private final ListRowJarBinding binding;
		private final ImageView icon;
		private final TextView name;
		private final TextView author;

		AppViewHolder(ListRowJarBinding binding) {
			super(binding.getRoot());
			this.binding = binding;
			icon = binding.listImage;
			name = binding.listTitle;
			author = binding.listAuthor;
			MaterialButton run = binding.rowRun;
			itemView.setOnClickListener(v -> {
				AppItem item = itemAt(getBindingAdapterPosition());
				if (item == null) {
					return;
				}
				if (selection.isActive()) {
					toggleSelection(item);
				} else {
					actionListener.onAppClicked(item);
				}
			});
			itemView.setOnLongClickListener(v -> {
				AppItem item = itemAt(getBindingAdapterPosition());
				if (item == null) {
					return false;
				}
				enterSelection(item);
				return true;
			});
			run.setOnClickListener(v -> {
				if (selection.isActive()) {
					return;
				}
				int position = getBindingAdapterPosition();
				if (position == RecyclerView.NO_POSITION) {
					return;
				}
				Row row = rows.get(position);
				if (row.item != null) {
					actionListener.onRunClicked(row.item);
				}
			});
		}

		private AppItem itemAt(int position) {
			if (position == RecyclerView.NO_POSITION || position >= rows.size()) {
				return null;
			}
			return rows.get(position).item;
		}

		void onBind(AppItem item) {
			Context context = itemView.getContext();
			boolean checked = selection.isActive() && selection.contains(item.getPath());
			binding.rowRun.setVisibility(selection.isActive() ? View.GONE : View.VISIBLE);
			binding.rowCheck.setVisibility(selection.isActive() ? View.VISIBLE : View.GONE);
			binding.rowCheck.setChecked(checked);
			itemView.setBackgroundResource(checked
					? R.drawable.bg_app_item_selected
					: R.drawable.bg_app_item);
			if (GameIconRenderer.isLetterMode(context)) {
				// 切到首字母模式时要清掉旧请求 tag，避免异步解码完把新图标盖掉
				icon.setTag(R.id.app_icon_tag, null);
				int size = icon.getLayoutParams() != null && icon.getLayoutParams().width > 0
						? icon.getLayoutParams().width
						: (int) (44 * context.getResources().getDisplayMetrics().density);
				icon.setImageBitmap(GameIconRenderer.monogram(context, item.getTitle(), size));
			} else {
				AppIconLoader.get(context).load(icon, item.getImagePathExt(), R.mipmap.ic_launcher);
			}
			name.setText(item.getTitle());
			String vendor = item.getAuthor();
			String version = item.getVersion();
			if (version == null || version.trim().isEmpty()) {
				author.setText(vendor);
			} else if (vendor == null || vendor.trim().isEmpty()) {
				author.setText(version);
			} else {
				author.setText(vendor + " · " + version);
			}
			itemView.setTag(item);
		}
	}

	class AppFilter extends Filter {

		@Override
		protected FilterResults performFiltering(CharSequence constraint) {
			FilterResults results = new FilterResults();
			if (isEmpty(constraint)) {
				results.count = all.size();
				results.values = new ArrayList<>(all);
			} else {
				String needle = constraint.toString().trim().toLowerCase();
				ArrayList<AppItem> resultList = new ArrayList<>();
				for (AppItem item : all) {
					if (item.getTitle().toLowerCase().contains(needle) ||
							item.getAuthor().toLowerCase().contains(needle)) {
						resultList.add(item);
					}
				}
				results.count = resultList.size();
				results.values = resultList;
			}
			return results;
		}

		boolean isEmpty(CharSequence constraint) {
			return constraint == null || constraint.toString().trim().length() == 0;
		}

		@Override
		protected void publishResults(CharSequence constraint, FilterResults results) {
			filterConstraint = constraint;
			visible.clear();
			//noinspection unchecked
			visible.addAll((List<AppItem>) results.values);
			rebuildRows();
		}
	}
}
