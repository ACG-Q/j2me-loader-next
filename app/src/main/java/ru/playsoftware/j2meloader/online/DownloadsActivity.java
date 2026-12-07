package ru.playsoftware.j2meloader.online;

import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.util.ToolbarTint;

/**
 * 下载队列页：分段筛选（全部/进行中/已完成）、行内取消/重试/安装、长按删除，
 * 顶栏提供「暂停全部」「全部重试」「清理已完成」。
 * 数据来自 DownloadCenter.snapshot()，实时更新靠 Listener。
 */
public class DownloadsActivity extends BaseActivity
		implements DownloadCenter.Listener, DownloadsAdapter.Callback {

	private static final int FILTER_ALL = 0;
	private static final int FILTER_RUNNING = 1;
	private static final int FILTER_DONE = 2;

	private RecyclerView list;
	private View empty;
	private TextView label;
	private DownloadsAdapter adapter;
	private DownloadCenter downloads;
	private MaterialToolbar toolbar;
	private int filter = FILTER_ALL;

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_downloads);

		toolbar = findViewById(R.id.toolbar);
		toolbar.setTitle(R.string.online_queue);
		toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
		toolbar.setNavigationOnClickListener(v -> finish());
		toolbar.inflateMenu(R.menu.downloads);
		toolbar.setOnMenuItemClickListener(this::onMenuItem);
		ToolbarTint.apply(toolbar);

		list = findViewById(R.id.list);
		empty = findViewById(R.id.empty);
		label = findViewById(R.id.queue_label);
		adapter = new DownloadsAdapter(this);
		list.setLayoutManager(new LinearLayoutManager(this));
		list.setAdapter(adapter);

		downloads = DownloadCenter.get(this);
		downloads.addListener(this);

		MaterialButtonToggleGroup group = findViewById(R.id.queue_filter);
		group.addOnButtonCheckedListener((g, checkedId, isChecked) -> {
			if (!isChecked) {
				return;
			}
			if (checkedId == R.id.filter_running) {
				filter = FILTER_RUNNING;
			} else if (checkedId == R.id.filter_done) {
				filter = FILTER_DONE;
			} else {
				filter = FILTER_ALL;
			}
			refresh();
		});
		group.check(R.id.filter_all);
		refresh();
	}

	private boolean onMenuItem(@NonNull MenuItem item) {
		int id = item.getItemId();
		if (id == R.id.action_pause_all) {
			downloads.pauseAll();
			refresh();
			return true;
		} else if (id == R.id.action_resume_all) {
			downloads.retryAll();
			refresh();
			return true;
		} else if (id == R.id.action_clear_finished) {
			downloads.clearFinished();
			refresh();
			return true;
		}
		return false;
	}

	private List<DownloadRecord> filtered() {
		List<DownloadRecord> all = downloads.snapshot();
		if (filter == FILTER_ALL) {
			return all;
		}
		List<DownloadRecord> out = new ArrayList<>();
		for (DownloadRecord record : all) {
			boolean done = record.state == DownloadCenter.STATE_DONE;
			if (filter == FILTER_RUNNING ? !done : done) {
				out.add(record);
			}
		}
		return out;
	}

	private void refresh() {
		if (downloads == null) {
			return;
		}
		List<DownloadRecord> all = downloads.snapshot();
		List<DownloadRecord> shown = filtered();
		adapter.submit(shown);
		boolean nothing = shown.isEmpty();
		empty.setVisibility(nothing ? View.VISIBLE : View.GONE);
		list.setVisibility(nothing ? View.GONE : View.VISIBLE);

		int running = 0;
		int done = 0;
		for (DownloadRecord record : all) {
			if (record.isActive()) {
				running++;
			} else if (record.state == DownloadCenter.STATE_DONE) {
				done++;
			}
		}
		label.setText(getString(R.string.online_queue_summary, running, all.size(), done));
		syncMenu(all);
	}

	/** 没有进行中的任务时把「暂停全部」换成「全部重试」，两者互斥显示 */
	private void syncMenu(List<DownloadRecord> all) {
		boolean running = false;
		boolean retryable = false;
		for (DownloadRecord record : all) {
			if (record.isActive()) {
				running = true;
			} else if (record.state == DownloadCenter.STATE_FAILED
					|| record.state == DownloadCenter.STATE_CANCELED) {
				retryable = true;
			}
		}
		if (toolbar.getMenu().findItem(R.id.action_pause_all) != null) {
			toolbar.getMenu().findItem(R.id.action_pause_all).setVisible(running);
		}
		if (toolbar.getMenu().findItem(R.id.action_resume_all) != null) {
			toolbar.getMenu().findItem(R.id.action_resume_all).setVisible(!running && retryable);
		}
	}

	@Override
	public void onClick(DownloadRecord record) {
		onAction(record);
	}

	@Override
	public void onAction(DownloadRecord record) {
		if (record.isActive()) {
			downloads.cancel(record.id);
			refresh();
		} else if (record.state == DownloadCenter.STATE_DONE) {
			install(record);
		} else {
			downloads.retry(record.id);
			refresh();
		}
	}

	private void install(DownloadRecord record) {
		File file = new File(record.path);
		if (!DownloadCenter.isUsableJar(file)) {
			Toast.makeText(this, R.string.online_queue_installing, Toast.LENGTH_SHORT).show();
			return;
		}
		OnlineInstaller.showInstallDialog(getSupportFragmentManager(), file);
	}

	@Override
	public void onDelete(DownloadRecord record) {
		new MaterialAlertDialogBuilder(this)
				.setTitle(R.string.online_queue_delete)
				.setMessage(getString(R.string.online_queue_delete_message, record.title))
				.setNegativeButton(android.R.string.cancel, null)
				.setPositiveButton(R.string.online_queue_delete, (d, w) -> {
					downloads.remove(record.id);
					refresh();
				})
				.show();
	}

	@Override
	public void onUpdate(DownloadRecord record) {
		adapter.update(record);
		refresh();
	}

	@Override
	public void onCompleted(DownloadRecord record, File file) {
		refresh();
	}

	@Override
	protected void onDestroy() {
		downloads.removeListener(this);
		super.onDestroy();
	}
}
