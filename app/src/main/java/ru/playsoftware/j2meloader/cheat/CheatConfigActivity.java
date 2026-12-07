package ru.playsoftware.j2meloader.cheat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;

/**
 * 作弊注入配置页：从游戏库的托盘菜单进入。
 * 列出 jar 里的类，勾选要注入的构造器，后台完成 ASM + dx，之后启动游戏即可。
 */
public class CheatConfigActivity extends BaseActivity {

	public static final String EXTRA_APP_DIR = "cheat_app_dir";
	public static final String EXTRA_APP_NAME = "cheat_app_name";

	private static final int MAX_VISIBLE = 400;

	private final List<String> allClasses = new ArrayList<>();
	private final Map<String, CheckBox> boxes = new LinkedHashMap<>();
	private final Map<String, Integer> savedPerClass = new HashMap<>();
	private String appDir;
	private CheatConfig config;

	private LinearLayout list;
	private EditText search;
	private TextView status;
	private TextView selectedCount;
	private ProgressBar progress;
	private Button applyButton;
	private Button restoreButton;

	public static void start(Context context, String appDir, String appName) {
		Intent intent = new Intent(context, CheatConfigActivity.class);
		intent.putExtra(EXTRA_APP_DIR, appDir);
		intent.putExtra(EXTRA_APP_NAME, appName);
		context.startActivity(intent);
	}

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_cheat);
		appDir = getIntent().getStringExtra(EXTRA_APP_DIR);
		String name = getIntent().getStringExtra(EXTRA_APP_NAME);

		MaterialToolbar toolbar = setupToolbar();
		setTitle(R.string.cheat_config_title);
		if (toolbar != null) {
			toolbar.setSubtitle(name == null ? "" : name);
		}

		list = findViewById(R.id.class_list);
		search = findViewById(R.id.search);
		status = findViewById(R.id.status);
		selectedCount = findViewById(R.id.selected_count);
		progress = findViewById(R.id.progress);
		applyButton = findViewById(R.id.apply);
		restoreButton = findViewById(R.id.restore);

		if (appDir == null || appDir.isEmpty()) {
			status.setText(R.string.cheat_no_app);
			setBusy(false);
			return;
		}

		search.addTextChangedListener(new TextWatcher() {
			@Override
			public void beforeTextChanged(CharSequence s, int a, int b, int c) {
			}

			@Override
			public void onTextChanged(CharSequence s, int a, int b, int c) {
				renderList(s.toString());
			}

			@Override
			public void afterTextChanged(Editable s) {
			}
		});

		applyButton.setOnClickListener(v -> applySelection());
		findViewById(R.id.select_all).setOnClickListener(v -> {
			for (CheckBox box : boxes.values()) {
				box.setChecked(true);
			}
		});
		restoreButton.setOnClickListener(v -> restore());

		findViewById(R.id.help).setOnClickListener(v -> showHelp());

		config = CheatConfig.load(appDir);
		CheatConfig cfg = config;
		loadBookmarks();
		MaterialSwitch showSearch = findViewById(R.id.show_search);
		showSearch.setChecked(cfg.isSearchVisible());
		showSearch.setOnCheckedChangeListener((buttonView, isChecked) -> {
			config.showSearch = isChecked;
			config.save();
		});
		if (cfg.patched) {
			status.setText(getString(R.string.cheat_current_patched, cfg.classCount()));
		}
		loadClasses(cfg);
	}

	private void loadClasses(CheatConfig cfg) {
		setBusy(true);
		status.setText(R.string.cheat_loading_classes);
		new Thread(() -> {
			List<String> classes = CheatInstaller.listClasses(appDir);
			runOnUiThread(() -> {
				allClasses.clear();
				allClasses.addAll(classes);
				renderList(search.getText().toString());
				setBusy(false);
				status.setText(getString(R.string.cheat_classes_found, allClasses.size()));
				updateSelectedCount();
			});
		}, "cheat-list").start();
	}

	private void renderList(String keyword) {
		list.removeAllViews();
		boxes.clear();
		String query = keyword == null ? "" : keyword.trim().toLowerCase();
		int shown = 0;
		int matched = 0;
		for (String name : allClasses) {
			if (!query.isEmpty() && !name.toLowerCase().contains(query)) {
				continue;
			}
			matched++;
			if (shown >= MAX_VISIBLE) {
				continue;
			}
			shown++;
			LinearLayout row = new LinearLayout(this);
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(android.view.Gravity.CENTER_VERTICAL);
			CheckBox box = new CheckBox(this);
			box.setText(name);
			box.setTextSize(13);
			box.setTag(name);
			boolean checked = config != null && config.classes.contains(name);
			box.setChecked(checked);
			box.setOnCheckedChangeListener((buttonView, isChecked) -> updateSelectedCount());
			row.addView(box, new LinearLayout.LayoutParams(0,
					android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			Integer saved = savedPerClass.get(name);
			if (saved != null && saved > 0) {
				TextView badge = new TextView(this);
				badge.setText(getString(R.string.cheat_saved_badge_fmt, saved));
				badge.setTextSize(11);
				badge.setTextColor(0xFF4952A5);
				badge.setPadding(8, 0, 4, 0);
				row.addView(badge);
			}
			list.addView(row);
			boxes.put(name, box);
		}
		if (matched > MAX_VISIBLE) {
			TextView more = new TextView(this);
			more.setText(getString(R.string.cheat_more_classes, matched - MAX_VISIBLE));
			more.setTextSize(11);
			more.setPadding(0, 8, 0, 0);
			list.addView(more);
		}
		updateSelectedCount();
	}

	private List<String> selected() {
		List<String> result = new ArrayList<>();
		for (Map.Entry<String, CheckBox> e : boxes.entrySet()) {
			if (e.getValue().isChecked()) {
				result.add(e.getKey());
			}
		}
		return result;
	}

	private void updateSelectedCount() {
		int n = selected().size();
		selectedCount.setText(getString(R.string.cheat_selected_fmt, n));
		applyButton.setEnabled(n > 0 && !busy);
	}

	private boolean busy;

	private void setBusy(boolean value) {
		busy = value;
		progress.setVisibility(value ? View.VISIBLE : View.GONE);
		applyButton.setEnabled(!value && !selected().isEmpty());
		restoreButton.setEnabled(!value);
		search.setEnabled(!value);
	}

	private void applySelection() {
		final List<String> classes = selected();
		if (classes.isEmpty()) {
			Toast.makeText(this, R.string.cheat_select_first, Toast.LENGTH_SHORT).show();
			return;
		}
		setBusy(true);
		status.setText(R.string.cheat_applying);
		new Thread(() -> {
			try {
				int count = CheatInstaller.apply(appDir, classes);
				runOnUiThread(() -> {
					setBusy(false);
					status.setText(getString(R.string.cheat_applied_fmt, count));
					Toast.makeText(this, getString(R.string.cheat_restart_hint), Toast.LENGTH_LONG).show();
				});
			} catch (Exception e) {
				runOnUiThread(() -> {
					setBusy(false);
					status.setText(getString(R.string.cheat_failed_fmt, String.valueOf(e.getMessage())));
				});
			}
		}, "cheat-apply").start();
	}

	/** 统计每个类已被收藏成多少条作弊项，列表里标「已存 N」 */
	private void loadBookmarks() {
		List<CheatBookmark> list = CheatBookmark.Store.load(appDir);
		savedPerClass.clear();
		for (CheatBookmark b : list) {
			Integer n = savedPerClass.get(b.className);
			savedPerClass.put(b.className, n == null ? 1 : n + 1);
		}
	}

	private void showHelp() {
		String[] lines = getResources().getStringArray(R.array.cheat_help_lines);
		new AlertDialog.Builder(this)
				.setTitle(R.string.cheat_help_title)
				.setMessage(android.text.TextUtils.join("\n\n", lines))
				.setPositiveButton(android.R.string.ok, null)
				.show();
	}

	private void restore() {
		setBusy(true);
		status.setText(R.string.cheat_restoring);
		new Thread(() -> {
			try {
				CheatInstaller.restore(appDir);
				CheatBus.reset();
				runOnUiThread(() -> {
					setBusy(false);
					status.setText(R.string.cheat_restored);
					for (CheckBox box : boxes.values()) {
						box.setChecked(false);
					}
					updateSelectedCount();
				});
			} catch (Exception e) {
				runOnUiThread(() -> {
					setBusy(false);
					status.setText(getString(R.string.cheat_failed_fmt, String.valueOf(e.getMessage())));
				});
			}
		}, "cheat-restore").start();
	}
}
