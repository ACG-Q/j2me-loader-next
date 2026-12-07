package ru.playsoftware.j2meloader.online;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.android.material.appbar.MaterialToolbar;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.util.ToolbarTint;

/**
 * 源脚本的调试日志页：脚本里 host.log() 打的点、每次 host.net() 的请求与结果、
 * 以及脚本抛出的异常，都在这里按时间顺序滚动展示，方便边改边看。
 */
public class SourceLogActivity extends BaseActivity {

	public static final String EXTRA_ID = "source_id";

	private static final long REFRESH_INTERVAL_MS = 1000;

	private TextView logText;
	private TextView hint;
	private android.widget.ScrollView scroll;
	private String sourceId;

	private final Handler handler = new Handler(Looper.getMainLooper());
	private final Runnable autoRefresh = new Runnable() {
		@Override
		public void run() {
			render();
			handler.postDelayed(this, REFRESH_INTERVAL_MS);
		}
	};

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_source_log);
		sourceId = getIntent().getStringExtra(EXTRA_ID);

		MaterialToolbar toolbar = findViewById(R.id.toolbar);
		toolbar.setTitle(sourceId == null ? R.string.online_source_logs_all
				: R.string.online_source_logs);
		toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
		toolbar.setNavigationOnClickListener(v -> finish());
		ToolbarTint.apply(toolbar);

		logText = findViewById(R.id.log_text);
		hint = findViewById(R.id.log_hint);
		scroll = findViewById(R.id.log_scroll);

		findViewById(R.id.btn_copy).setOnClickListener(v -> copyAll());
		findViewById(R.id.btn_clear).setOnClickListener(v -> {
			SourceLog.clear(this, sourceId);
			render();
		});
	}

	@Override
	protected void onResume() {
		super.onResume();
		handler.removeCallbacks(autoRefresh);
		handler.post(autoRefresh);
	}

	@Override
	protected void onPause() {
		super.onPause();
		handler.removeCallbacks(autoRefresh);
	}

	private void render() {
		String text = SourceLog.read(this, sourceId);
		if (text == null) {
			text = "";
		}
		if (text.equals(logText.getText().toString())) {
			return;
		}
		boolean atBottom = isAtBottom();
		logText.setText(text.isEmpty()
				? getString(R.string.online_source_logs_empty) : text);
		hint.setVisibility(View.VISIBLE);
		if (atBottom) {
			scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
		}
	}

	private boolean isAtBottom() {
		int childHeight = logText.getHeight();
		if (childHeight == 0) {
			return true;
		}
		return scroll.getScrollY() + scroll.getHeight() >= childHeight - 40;
	}

	private void copyAll() {
		String text = SourceLog.read(this, sourceId);
		if (text == null || text.isEmpty()) {
			return;
		}
		ClipboardManager clipboard = getSystemService(ClipboardManager.class);
		if (clipboard == null) {
			return;
		}
		clipboard.setPrimaryClip(ClipData.newPlainText(
				getString(R.string.online_source_logs), text));
		Toast.makeText(this, R.string.online_source_logs_copied, Toast.LENGTH_SHORT).show();
	}
}
