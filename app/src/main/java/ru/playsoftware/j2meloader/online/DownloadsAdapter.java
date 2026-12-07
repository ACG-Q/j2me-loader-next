package ru.playsoftware.j2meloader.online;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import ru.playsoftware.j2meloader.R;

public class DownloadsAdapter extends RecyclerView.Adapter<DownloadsAdapter.ViewHolder> {

	public interface Callback {
		void onClick(DownloadRecord record);

		/** 行尾按钮：取消 / 重试 / 安装 */
		void onAction(DownloadRecord record);

		/** 长按删除 */
		void onDelete(DownloadRecord record);
	}

	private final List<DownloadRecord> items = new ArrayList<>();
	private final Callback callback;

	public DownloadsAdapter(Callback callback) {
		this.callback = callback;
	}

	public void submit(List<DownloadRecord> list) {
		items.clear();
		if (list != null) {
			items.addAll(list);
		}
		notifyDataSetChanged();
	}

	public int size() {
		return items.size();
	}

	public void update(DownloadRecord record) {
		if (record == null || record.id == null) {
			return;
		}
		for (int i = 0; i < items.size(); i++) {
			if (record.id.equals(items.get(i).id)) {
				items.set(i, record);
				notifyItemChanged(i);
				return;
			}
		}
		items.add(record);
		notifyItemInserted(items.size() - 1);
	}

	@NonNull
	@Override
	public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		View view = LayoutInflater.from(parent.getContext())
				.inflate(R.layout.item_download, parent, false);
		return new ViewHolder(view);
	}

	@Override
	public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
		final DownloadRecord record = items.get(position);
		holder.title.setText(record.title);
		holder.status.setText(statusText(holder, record));
		final int percent = record.percent();
		holder.progress.setIndeterminate(record.state == DownloadCenter.STATE_RUNNING && percent < 0);
		if (percent >= 0) {
			holder.progress.setProgress(percent);
		}
		holder.progress.setVisibility(record.isActive() && percent >= 0 ? View.VISIBLE : View.GONE);
		holder.itemView.setOnClickListener(v -> callback.onClick(record));
		holder.itemView.setOnLongClickListener(v -> {
			callback.onDelete(record);
			return true;
		});
		holder.action.setIconResource(actionIcon(record));
		holder.action.setContentDescription(holder.itemView.getContext()
				.getString(actionLabel(record)));
		holder.action.setOnClickListener(v -> callback.onAction(record));
	}

	private static int actionIcon(DownloadRecord record) {
		switch (record.state) {
			case DownloadCenter.STATE_DONE:
				return R.drawable.ic_check_circle;
			case DownloadCenter.STATE_FAILED:
			case DownloadCenter.STATE_CANCELED:
				return R.drawable.ic_download;
			default:
				return R.drawable.ic_close;
		}
	}

	private static int actionLabel(DownloadRecord record) {
		switch (record.state) {
			case DownloadCenter.STATE_DONE:
				return R.string.online_queue_install;
			case DownloadCenter.STATE_FAILED:
			case DownloadCenter.STATE_CANCELED:
				return R.string.retry;
			default:
				return R.string.online_queue_cancel;
		}
	}

	private static CharSequence statusText(ViewHolder holder, DownloadRecord record) {
		int percent = record.percent();
		switch (record.state) {
			case DownloadCenter.STATE_RUNNING:
				return percent >= 0
						? holder.itemView.getContext().getString(R.string.online_downloading, percent)
						: holder.itemView.getContext().getString(R.string.online_tap_to_cancel);
			case DownloadCenter.STATE_QUEUED:
				return holder.itemView.getContext().getString(R.string.online_state_waiting);
			case DownloadCenter.STATE_DONE:
				return holder.itemView.getContext().getString(R.string.online_downloaded);
			case DownloadCenter.STATE_FAILED:
				return holder.itemView.getContext().getString(R.string.online_tap_to_retry,
						record.error == null ? "unknown" : record.error);
			case DownloadCenter.STATE_CANCELED:
			default:
				return holder.itemView.getContext().getString(R.string.online_state_canceled);
		}
	}

	@Override
	public int getItemCount() {
		return items.size();
	}

	static class ViewHolder extends RecyclerView.ViewHolder {
		final TextView title;
		final TextView status;
		final LinearProgressIndicator progress;
		final com.google.android.material.button.MaterialButton action;

		ViewHolder(@NonNull View itemView) {
			super(itemView);
			title = itemView.findViewById(R.id.download_title);
			status = itemView.findViewById(R.id.download_status);
			progress = itemView.findViewById(R.id.download_progress);
			action = itemView.findViewById(R.id.download_action);
		}
	}
}
