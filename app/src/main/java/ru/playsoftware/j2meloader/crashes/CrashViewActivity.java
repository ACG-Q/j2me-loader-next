package ru.playsoftware.j2meloader.crashes;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import ru.playsoftware.j2meloader.MainActivity;
import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.util.ToolbarTint;

/**
 * 崩溃页：跑在 ":crash" 进程里，所以主进程崩掉也能正常显示。
 * 上方给结论（异常类型 + 时间/版本/设备），下方堆栈默认折叠，底部可复制/分享/重启。
 */
public class CrashViewActivity extends BaseActivity {

	private String trace;
	private TextView stackView;
	private MaterialButton toggle;

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_crash);

		MaterialToolbar toolbar = findViewById(R.id.toolbar);
		toolbar.setTitle(R.string.crash_report_title);
		toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
		toolbar.setNavigationOnClickListener(v -> finish());
		ToolbarTint.apply(toolbar);

		trace = CrashLog.read(this);
		stackView = findViewById(R.id.crash_text);
		stackView.setTypeface(Typeface.MONOSPACE);

		TextView exception = findViewById(R.id.crash_exception);
		TextView meta = findViewById(R.id.crash_meta);
		if (trace == null || trace.trim().isEmpty()) {
			exception.setText(R.string.crash_report_empty);
			meta.setVisibility(View.GONE);
			stackView.setVisibility(View.GONE);
		} else {
			String line = CrashLog.exceptionLine(trace);
			exception.setText(line.isEmpty() ? getString(R.string.crash_report_unknown_error) : line);
			StringBuilder sb = new StringBuilder();
			String time = CrashLog.field(trace, "time");
			String thread = CrashLog.field(trace, "thread");
			String app = CrashLog.field(trace, "app");
			String device = CrashLog.field(trace, "device");
			if (!time.isEmpty()) {
				sb.append(time);
			}
			if (!thread.isEmpty()) {
				sb.append(sb.length() > 0 ? " · " : "").append("线程 ").append(thread);
			}
			if (!app.isEmpty()) {
				sb.append("\n").append("App ").append(app);
			}
			if (!device.isEmpty()) {
				sb.append("\n").append(device);
			}
			meta.setText(sb.toString());
			stackView.setText(trace);
			CrashLog.markShown(this);
		}

		toggle = findViewById(R.id.crash_toggle);
		toggle.setOnClickListener(v -> {
			boolean expanded = stackView.getVisibility() == View.VISIBLE;
			stackView.setVisibility(expanded ? View.GONE : View.VISIBLE);
			toggle.setText(expanded ? R.string.crash_report_toggle_show
					: R.string.crash_report_toggle_hide);
			// 箭头跟着状态翻向，收起时朝下、展开时朝上
			toggle.setIconResource(expanded
					? R.drawable.ic_expand_more
					: R.drawable.ic_expand_less);
			if (!expanded) {
				// 展开后把堆栈顶部滚进视野，不让用户自己找
				stackView.post(() -> stackView.requestFocus());
			}
		});
		if (stackView.getVisibility() != View.VISIBLE) {
			toggle.setText(R.string.crash_report_toggle_show);
		}

		findViewById(R.id.crash_copy).setOnClickListener(v -> copy());
		findViewById(R.id.crash_share).setOnClickListener(v -> share());
		findViewById(R.id.crash_restart).setOnClickListener(v -> restart());
		findViewById(R.id.crash_clear).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
				.setTitle(R.string.crash_report_delete)
				.setMessage(R.string.crash_report_delete_message)
				.setPositiveButton(android.R.string.ok, (d, w) -> {
					CrashLog.clear(this);
					finish();
				})
				.setNegativeButton(android.R.string.cancel, null)
				.show());
	}

	private void copy() {
		if (trace == null || trace.isEmpty()) {
			return;
		}
		ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
		if (cm == null) {
			return;
		}
		cm.setPrimaryClip(ClipData.newPlainText("crash", trace));
		Toast.makeText(this, R.string.crash_report_copied, Toast.LENGTH_SHORT).show();
	}

	private void share() {
		if (trace == null || trace.isEmpty()) {
			return;
		}
		Intent send = new Intent(Intent.ACTION_SEND);
		send.setType("text/plain");
		send.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.crash_report_title));
		send.putExtra(Intent.EXTRA_TEXT, trace);
		startActivity(Intent.createChooser(send, getString(R.string.crash_report_share_chooser)));
	}

	private void restart() {
		Intent intent = new Intent(this, MainActivity.class);
		intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
		startActivity(intent);
		finish();
	}
}
