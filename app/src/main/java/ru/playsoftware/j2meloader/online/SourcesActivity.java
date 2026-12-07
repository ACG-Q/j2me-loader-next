package ru.playsoftware.j2meloader.online;

import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import java.util.List;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.util.ToolbarTint;

/**
 * 源脚本管理：列出 filesDir/sources 下的所有源，支持新建、编辑、启用、重置、删除。
 */
public class SourcesActivity extends BaseActivity {

	private RecyclerView list;
	private TextView empty;
	private Adapter adapter;

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_sources);

		MaterialToolbar toolbar = findViewById(R.id.toolbar);
		toolbar.setTitle(R.string.online_sources);
		toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
		toolbar.setNavigationOnClickListener(v -> finish());
		ToolbarTint.apply(toolbar);
		toolbar.inflateMenu(R.menu.sources);
		toolbar.setOnMenuItemClickListener(item -> {
			if (item.getItemId() == R.id.action_help) {
				copyAiPrompt();
				return true;
			}
			return false;
		});

		list = findViewById(R.id.list);
		empty = findViewById(R.id.empty);
		adapter = new Adapter();
		list.setLayoutManager(new LinearLayoutManager(this));
		list.setAdapter(adapter);

		ExtendedFloatingActionButton fab = findViewById(R.id.fab_add);
		fab.setOnClickListener(v -> {
			Intent intent = new Intent(this, SourceEditActivity.class);
			startActivity(intent);
		});
	}

	@Override
	protected void onResume() {
		super.onResume();
		refresh();
	}

	private void refresh() {
		List<SourceStore.Entry> entries = SourceStore.list(this);
		adapter.submit(entries);
		empty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
	}

	private void edit(SourceStore.Entry entry) {
		Intent intent = new Intent(this, SourceEditActivity.class);
		intent.putExtra(SourceEditActivity.EXTRA_ID, entry.config.id);
		startActivity(intent);
	}

	private void activate(SourceStore.Entry entry) {
		if (!entry.valid) {
			toast(getString(R.string.online_source_invalid, entry.error == null ? "" : entry.error));
			return;
		}
		SourceStore.setActive(this, entry.config.id);
		refresh();
		toast(getString(R.string.online_source_activated, entry.config.name));
	}

	private void more(SourceStore.Entry entry) {
		String[] actions = entry.bundled
				? new String[]{getString(R.string.online_source_activate),
						getString(R.string.online_source_edit),
						getString(R.string.online_source_logs),
						getString(R.string.online_source_reset)}
				: new String[]{getString(R.string.online_source_activate),
						getString(R.string.online_source_edit),
						getString(R.string.online_source_logs),
						getString(R.string.online_source_delete)};
		new MaterialAlertDialogBuilder(this)
				.setTitle(entry.config.name)
				.setItems(actions, (d, which) -> {
					if (which == 0) {
						activate(entry);
					} else if (which == 1) {
						edit(entry);
					} else if (which == 2) {
						android.content.Intent intent = new android.content.Intent(
								SourcesActivity.this, SourceLogActivity.class);
						intent.putExtra(SourceLogActivity.EXTRA_ID, entry.config.id);
						startActivity(intent);
					} else if (entry.bundled) {
						if (SourceStore.reset(this, entry.config.id)) {
							toast(R.string.online_source_reset_done);
							refresh();
						}
					} else {
						confirmDelete(entry);
					}
				})
				.show();
	}

	private void confirmDelete(SourceStore.Entry entry) {
		new MaterialAlertDialogBuilder(this)
				.setTitle(R.string.online_source_delete)
				.setMessage(getString(R.string.online_source_delete_message, entry.config.name))
				.setNegativeButton(android.R.string.cancel, null)
				.setPositiveButton(R.string.online_source_delete, (d, w) -> {
					SourceStore.delete(this, entry.config.id);
					refresh();
				})
				.show();
	}

	/** 把“让 AI 帮你写源脚本”的完整提示词复制到剪贴板，用户粘到任意 AI 对话框即可开工 */
	private void copyAiPrompt() {
		String text;
		try (java.io.InputStream in = getAssets().open("sources/ai-source-prompt.txt")) {
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buffer = new byte[8192];
			int read;
			while ((read = in.read(buffer)) > 0) {
				out.write(buffer, 0, read);
			}
			text = out.toString("UTF-8");
		} catch (Exception e) {
			toast(getString(R.string.online_sources_manage) + ": " + e.getMessage());
			return;
		}
		android.content.ClipboardManager clipboard =
				getSystemService(android.content.ClipboardManager.class);
		if (clipboard == null) {
			return;
		}
		clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
				getString(R.string.online_source_help), text));
		toast(R.string.online_ai_prompt_copied);
	}

	private void toast(String text) {
		Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
	}

	private void toast(int res) {
		Toast.makeText(this, res, Toast.LENGTH_SHORT).show();
	}

	private class Adapter extends RecyclerView.Adapter<Adapter.VH> {

		private final java.util.List<SourceStore.Entry> items = new java.util.ArrayList<>();

		void submit(List<SourceStore.Entry> entries) {
			items.clear();
			items.addAll(entries);
			notifyDataSetChanged();
		}

		@NonNull
		@Override
		public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			return new VH(LayoutInflater.from(parent.getContext())
					.inflate(R.layout.item_source, parent, false));
		}

		@Override
		public void onBindViewHolder(@NonNull VH holder, int position) {
			SourceStore.Entry entry = items.get(position);
			holder.name.setText(entry.config.name);
			holder.meta.setText(entry.config.id + " · " + entry.config.base);
			StringBuilder status = new StringBuilder();
			if (!entry.valid) {
				status.append(getString(R.string.online_source_state_invalid));
			} else {
				status.append(getString(R.string.online_source_state_ok, entry.size / 1024));
			}
			status.append(" · ")
					.append(DateUtils.formatDateTime(SourcesActivity.this, entry.updatedAt,
							DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME));
			holder.status.setText(status);
			holder.use.setVisibility(entry.active ? View.GONE : View.VISIBLE);
			holder.badge.setVisibility(entry.active ? View.VISIBLE : View.GONE);
			holder.use.setOnClickListener(v -> activate(entry));
			holder.itemView.setOnClickListener(v -> edit(entry));
			holder.itemView.setOnLongClickListener(v -> {
				more(entry);
				return true;
			});
		}

		@Override
		public int getItemCount() {
			return items.size();
		}

		class VH extends RecyclerView.ViewHolder {
			final TextView name;
			final TextView meta;
			final TextView status;
			final TextView badge;
			final MaterialButton use;

			VH(@NonNull View itemView) {
				super(itemView);
				name = itemView.findViewById(R.id.source_name);
				meta = itemView.findViewById(R.id.source_meta);
				status = itemView.findViewById(R.id.source_status);
				badge = itemView.findViewById(R.id.source_badge);
				use = itemView.findViewById(R.id.source_use);
			}
		}
	}
}
