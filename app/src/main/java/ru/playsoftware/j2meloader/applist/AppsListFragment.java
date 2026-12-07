/*
 * Copyright 2015-2016 Nickolay Savchenko
 * Copyright 2017-2020 Nikita Shakarun
 * Copyright 2018-2022 Yury Kharchenko
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package ru.playsoftware.j2meloader.applist;

import static ru.playsoftware.j2meloader.util.Constants.KEY_APP_URI;
import static ru.playsoftware.j2meloader.util.Constants.KEY_MIDLET_NAME;
import static ru.playsoftware.j2meloader.util.Constants.PREF_APP_SORT;
import static ru.playsoftware.j2meloader.util.Constants.PREF_LAST_PATH;
import static ru.playsoftware.j2meloader.util.Constants.PREF_RECENT_APPS;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDiskIOException;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.google.android.material.textfield.TextInputEditText;
import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.appsdb.AppRepository;
import ru.playsoftware.j2meloader.cheat.CheatConfigActivity;
import ru.playsoftware.j2meloader.config.Config;
import ru.playsoftware.j2meloader.config.ConfigActivity;
import ru.playsoftware.j2meloader.config.ProfilesActivity;
import ru.playsoftware.j2meloader.databinding.FragmentAppsListBinding;
import ru.playsoftware.j2meloader.info.AboutDialogFragment;
import ru.playsoftware.j2meloader.info.HelpDialogFragment;
import ru.playsoftware.j2meloader.settings.SettingsActivity;
import ru.playsoftware.j2meloader.util.AppUtils;
import ru.playsoftware.j2meloader.util.FileUtils;
import ru.playsoftware.j2meloader.util.LogUtils;
import ru.playsoftware.j2meloader.util.M3Sheet;
import ru.playsoftware.j2meloader.util.ToolbarTint;
import ru.woesss.j2me.installer.BatchInstallerDialog;
import ru.woesss.j2me.installer.InstallerDialog;

public class AppsListFragment extends Fragment {
	private static final String TAG = AppsListFragment.class.getSimpleName();

	private final ActivityResultLauncher<String> openFileLauncher = registerForActivityResult(
			FileUtils.getFilePicker(),
			this::onPickFileResult);
	private final AppsListAdapter adapter = new AppsListAdapter(new AppsListAdapter.AppActionListener() {
		@Override
		public void onAppClicked(AppItem item) {
			showAppSheet(item);
		}

		@Override
		public void onRunClicked(AppItem item) {
			runApp(item);
		}
	});
	private Uri appUri;
	private SharedPreferences preferences;
	private AppRepository appRepository;
	private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
	private Runnable searchTask;
	private FragmentAppsListBinding binding;

	public static AppsListFragment newInstance(Uri data) {
		AppsListFragment fragment = new AppsListFragment();
		Bundle args = new Bundle();
		args.putParcelable(KEY_APP_URI, data);
		fragment.setArguments(args);
		return fragment;
	}

	@Override
	public void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		Bundle args = requireArguments();
		appUri = args.getParcelable(KEY_APP_URI);
		args.remove(KEY_APP_URI);
		FragmentActivity activity = requireActivity();
		preferences = PreferenceManager.getDefaultSharedPreferences(activity);
		AppListModel appListModel = new ViewModelProvider(activity).get(AppListModel.class);
		appRepository = appListModel.getAppRepository();
		appRepository.observeErrors(this, this::alertDbError);
		appRepository.observeApps(this, this::onDbUpdated);
	}

	@Override
	public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
		binding = FragmentAppsListBinding.inflate(inflater, container, false);
		return binding.getRoot();
	}

	@Override
	public void onResume() {
		super.onResume();
		refreshIconMode();
		syncSelectionState();
		// 新装完回到列表时主动重读一次，避免数据库观察者漏掉插入导致“要重开才出现”
		appRepository.refresh();
	}

	/** 设置里改了「游戏图标显示」后返回列表：重新绑定一次，让图标立刻换掉 */
	private void refreshIconMode() {
		if (binding == null) {
			return;
		}
		String mode = GameIconRenderer.isLetterMode(requireContext())
				? GameIconRenderer.MODE_LETTER
				: GameIconRenderer.MODE_BUILTIN;
		if (!mode.equals(boundIconMode)) {
			boundIconMode = mode;
			adapter.notifyDataSetChanged();
		}
	}

	/** 保证多选 UI 与适配器状态一致，避免出现“已退出多选但内核还在多选”的残留 */
	private void syncSelectionState() {
		if (binding == null) {
			return;
		}
		int count = adapter.getSelectedCount();
		if (adapter.isSelectionMode() && count > 0) {
			enterSelectionUi(count);
		} else if (selectionUiShown || adapter.isSelectionMode()) {
			adapter.exitSelection();
			leaveSelectionUi();
		}
	}

	@Override
	public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
		super.onViewCreated(view, savedInstanceState);
		initToolbar();
		initSearch(binding.searchInput);

		adapter.setSelectionListener(this::onSelectionChanged);
		// 返回键先退出多选，不直接退出 App，并给出提示
		selectionBackCallback = new ru.playsoftware.j2meloader.util.SelectionBackCallback(
				() -> exitSelection(true));
		requireActivity().getOnBackPressedDispatcher()
				.addCallback(getViewLifecycleOwner(), selectionBackCallback);

		adapter.setEmptyView(binding.empty);
		adapter.setRecentPaths(loadRecentPaths());
		binding.list.setLayoutManager(new LinearLayoutManager(requireContext()));
		// 多选/图标模式切换都是整表重绑，默认动画容易留下残影
		binding.list.setItemAnimator(null);
		binding.list.setAdapter(adapter);
		binding.floatingActionButton.setOnClickListener(v -> {
			String path = preferences.getString(PREF_LAST_PATH, null);
			if (path == null) {
				File dir = Environment.getExternalStorageDirectory();
				if (dir.canRead()) {
					path = dir.getAbsolutePath();
				}
			}
			try {
				openFileLauncher.launch(path);
			} catch (ActivityNotFoundException e) {
				Toast.makeText(getContext(), R.string.error_no_picker, Toast.LENGTH_SHORT).show();
				e.printStackTrace();
			}
		});
	}

	private void alertDbError(Throwable throwable) {
		Activity activity = getActivity();
		if (activity == null) {
			Log.e(TAG, "Db error detected", throwable);
			return;
		}
		if (throwable instanceof SQLiteDiskIOException) {
			Toast.makeText(activity, R.string.error_disk_io, Toast.LENGTH_SHORT).show();
		} else {
			String msg = activity.getString(R.string.error) + ": " + throwable.getMessage();
			Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
		}
	}

	private void onPickFileResult(List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			return;
		}
		preferences.edit()
				.putString(PREF_LAST_PATH, uris.get(0).getPath())
				.apply();
		if (uris.size() == 1) {
			InstallerDialog.newInstance(uris.get(0)).show(getParentFragmentManager(), "installer");
		} else {
			BatchInstallerDialog.newInstance(uris).show(getParentFragmentManager(), "installer");
		}
	}

	private void alertRename(AppItem item) {
		FragmentActivity activity = requireActivity();
		// dialog_text_input 的根是 LinearLayout（外层给对话框留左右 24dp 边距），
		// TextInputLayout 在它里面，不能直接把根强转成 TextInputLayout。
		android.view.View renameRoot = LayoutInflater.from(activity)
				.inflate(R.layout.dialog_text_input, null);
		com.google.android.material.textfield.TextInputLayout inputLayout =
				renameRoot.findViewById(R.id.textInput);
		com.google.android.material.textfield.TextInputEditText editText =
				renameRoot.findViewById(R.id.input);
		inputLayout.setHint(getString(R.string.enter_name));
		editText.setText(item.getTitle());
		editText.setSelection(editText.getText().length());
		MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
				.setTitle(R.string.action_context_rename)
				.setView(renameRoot)
				.setPositiveButton(android.R.string.ok, (dialogInterface, i) -> {
					String title = editText.getText().toString().trim();
					if (title.equals("")) {
						Toast.makeText(getActivity(), R.string.error, Toast.LENGTH_SHORT).show();
					} else {
						item.setTitle(title);
						appRepository.update(item);
					}
				})
				.setNegativeButton(android.R.string.cancel, null);
		builder.show();
	}

	private void alertDelete(AppItem item) {
		MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireActivity())
				.setTitle(android.R.string.dialog_alert_title)
				.setMessage(R.string.message_delete)
				.setPositiveButton(android.R.string.ok, (dialogInterface, i) -> {
					AppUtils.deleteApp(item);
					appRepository.delete(item);
				})
				.setNegativeButton(android.R.string.cancel, null);
		builder.show();
	}


	private void requestAddShortcut(AppItem appItem) {
		FragmentActivity activity = requireActivity();
		Bitmap bitmap = AppUtils.getIconBitmap(appItem);
		IconCompat icon;
		if (bitmap == null) {
			icon = IconCompat.createWithResource(activity, R.mipmap.ic_launcher);
		} else {
			int width = bitmap.getWidth();
			int height = bitmap.getHeight();
			ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
			int iconSize = am.getLauncherLargeIconSize();
			Rect src;
			if (width > height) {
				int left = (width - height) / 2;
				src = new Rect(left, 0, left + height, height);
			} else if (width < height) {
				int top = (height - width) / 2;
				src = new Rect(0, top, width, top + width);
			} else {
				src = null;
			}
			Bitmap scaled = Bitmap.createBitmap(iconSize, iconSize, Bitmap.Config.ARGB_8888);
			Canvas canvas = new Canvas(scaled);
			canvas.drawBitmap(bitmap, src, new RectF(0, 0, iconSize, iconSize), null);
			icon = IconCompat.createWithBitmap(scaled);
		}
		String title = appItem.getTitle();
		Intent launchIntent = new Intent(Intent.ACTION_DEFAULT, Uri.parse(appItem.getPathExt()),
				activity, ConfigActivity.class);
		launchIntent.putExtra(KEY_MIDLET_NAME, title);
		ShortcutInfoCompat shortcut = new ShortcutInfoCompat.Builder(activity, title)
				.setIntent(launchIntent)
				.setShortLabel(title)
				.setIcon(icon)
				.build();
		ShortcutManagerCompat.requestPinShortcut(activity, shortcut, null);
	}

	/** 顶栏归本板块所有：菜单、图标、点击都在这里自管，不再走 Activity 的 options menu。 */
	private void initToolbar() {
		binding.toolbar.getMenu().findItem(R.id.action_search).setVisible(false);
		ru.playsoftware.j2meloader.util.Toolbars.init(binding.toolbar, this::onMenuItemSelected);
	}

	/** 常显的 M3 搜索框，输入 300ms 防抖后过滤列表 */
	private void initSearch(TextInputEditText input) {
		ui.removeCallbacksAndMessages(null);
		searchTask = () -> adapter.getFilter().filter(
				input.getText() == null ? "" : input.getText().toString().toLowerCase());
		input.addTextChangedListener(new android.text.TextWatcher() {
			@Override
			public void beforeTextChanged(CharSequence s, int start, int count, int after) {
			}

			@Override
			public void onTextChanged(CharSequence s, int start, int before, int count) {
			}

			@Override
			public void afterTextChanged(android.text.Editable s) {
				ui.removeCallbacks(searchTask);
				ui.postDelayed(searchTask, 300);
			}
		});
	}

	private boolean onMenuItemSelected(MenuItem item) {
		int itemId = item.getItemId();
		if (itemId == R.id.action_sort) {
			showSortSheet();
		} else if (itemId == R.id.action_more) {
			showMoreSheet();
		} else if (itemId == R.id.action_select_all) {
			adapter.toggleSelectAll();
		} else if (itemId == R.id.action_delete_selected) {
			confirmDeleteSelected();
		} else {
			return false;
		}
		return true;
	}

	/** 顶栏「更多」：底部托盘，替代原来的下拉溢出菜单 */
	private void showMoreSheet() {
		Context context = requireContext();
		LinearLayout container = new LinearLayout(context);
		container.setOrientation(LinearLayout.VERTICAL);
		int padding = (int) (getResources().getDisplayMetrics().density * 8);
		container.setPadding(0, padding, 0, padding);

		BottomSheetDialog dialog = new BottomSheetDialog(context);
		addSheetAction(container, R.drawable.ic_settings, R.string.action_settings, false, () -> {
			dialog.dismiss();
			startActivity(new Intent(requireActivity(), SettingsActivity.class));
		});
		addSheetAction(container, R.drawable.ic_list, R.string.profiles, false, () -> {
			dialog.dismiss();
			startActivity(new Intent(requireActivity(), ProfilesActivity.class));
		});
		addSheetAction(container, R.drawable.ic_info, R.string.help, false, () -> {
			dialog.dismiss();
			new HelpDialogFragment().show(getChildFragmentManager(), "help");
		});
		addSheetAction(container, R.drawable.ic_info, R.string.about, false, () -> {
			dialog.dismiss();
			new AboutDialogFragment().show(getChildFragmentManager(), "about");
		});
		addSheetAction(container, R.drawable.ic_download, R.string.save_log, false, () -> {
			dialog.dismiss();
			try {
				LogUtils.writeLog();
				Toast.makeText(requireActivity(), R.string.log_saved, Toast.LENGTH_SHORT).show();
			} catch (IOException e) {
				e.printStackTrace();
				Toast.makeText(requireActivity(), R.string.error, Toast.LENGTH_SHORT).show();
			}
		});
		addSheetAction(container, R.drawable.ic_close, R.string.exit, true, () -> {
			dialog.dismiss();
			requireActivity().finish();
		});
		dialog.setContentView(container);
		M3Sheet.apply(dialog);
		dialog.show();
	}

	/** 直接运行（行右侧播放按钮），并记入最近运行 */
	private void runApp(AppItem item) {
		recordRecent(item);
		Config.startApp(requireContext(), item.getTitle(), item.getPathExt(), false);
	}

	private List<String> loadRecentPaths() {
		List<String> paths = new ArrayList<>();
		String raw = preferences == null ? null : preferences.getString(PREF_RECENT_APPS, "");
		if (raw == null || raw.isEmpty()) {
			return paths;
		}
		for (String path : raw.split("\n")) {
			if (!path.trim().isEmpty() && !paths.contains(path)) {
				paths.add(path);
			}
		}
		return paths;
	}

	private void recordRecent(AppItem item) {
		String path = item.getPathExt();
		List<String> paths = loadRecentPaths();
		paths.remove(path);
		paths.add(0, path);
		while (paths.size() > 6) {
			paths.remove(paths.size() - 1);
		}
		preferences.edit().putString(PREF_RECENT_APPS, android.text.TextUtils.join("\n", paths)).apply();
		adapter.setRecentPaths(paths);
	}

	/** 点击列表行：底部托盘菜单（运行 / 设置 / 重命名 / 快捷方式 / 文件信息 / 删除） */
	private void showAppSheet(AppItem item) {
		Context context = requireContext();
		View content = LayoutInflater.from(context).inflate(R.layout.sheet_app_actions, null);
		TextView title = content.findViewById(R.id.sheet_title);
		TextView subtitle = content.findViewById(R.id.sheet_subtitle);
		LinearLayout actions = content.findViewById(R.id.sheet_actions);
		title.setText(item.getTitle());
		subtitle.setText(buildSubtitle(item));

		BottomSheetDialog dialog = new BottomSheetDialog(context);
		addSheetAction(actions, R.drawable.ic_play, R.string.sheet_run, false, () -> {
			dialog.dismiss();
			runApp(item);
		});
		addSheetAction(actions, R.drawable.ic_cheat, R.string.sheet_cheat, false, () -> {
			dialog.dismiss();
			CheatConfigActivity.start(context, item.getPathExt(), item.getTitle());
		});
		addSheetAction(actions, R.drawable.ic_settings, R.string.sheet_settings, false, () -> {
			dialog.dismiss();
			Config.startApp(requireActivity(), item.getTitle(), item.getPathExt(), true);
		});
		addSheetAction(actions, R.drawable.ic_edit_custom, R.string.action_context_rename, false, () -> {
			dialog.dismiss();
			alertRename(item);
		});
		if (ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
			addSheetAction(actions, R.drawable.ic_shortcut, R.string.action_context_shortcut, false, () -> {
				dialog.dismiss();
				requestAddShortcut(item);
			});
		}
		if (new File(item.getPathExt() + Config.MIDLET_RES_FILE).exists()) {
			addSheetAction(actions, R.drawable.ic_refresh, R.string.action_reinstall, false, () -> {
				dialog.dismiss();
				InstallerDialog.newInstance(item.getId()).show(getParentFragmentManager(), "installer");
			});
		}
		addSheetAction(actions, R.drawable.ic_info, R.string.sheet_info, false, () -> {
			dialog.dismiss();
			showFileInfo(item);
		});
		addSheetAction(actions, R.drawable.ic_delete, R.string.action_context_delete, true, () -> {
			dialog.dismiss();
			alertDelete(item);
		});

		dialog.setContentView(content);
		M3Sheet.apply(dialog);
		dialog.show();
	}

	private String buildSubtitle(AppItem item) {
		StringBuilder builder = new StringBuilder();
		if (item.getAuthor() != null && !item.getAuthor().trim().isEmpty()) {
			builder.append(item.getAuthor().trim());
		}
		if (item.getVersion() != null && !item.getVersion().trim().isEmpty()) {
			if (builder.length() > 0) {
				builder.append(" · ");
			}
			builder.append(item.getVersion().trim());
		}
		return builder.toString();
	}

	private void addSheetAction(LinearLayout parent, int iconRes, int textRes, boolean error, Runnable action) {
		View row = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_sheet_action, parent, false);
		ImageView icon = row.findViewById(R.id.action_icon);
		TextView text = row.findViewById(R.id.action_text);
		icon.setImageResource(iconRes);
		text.setText(textRes);
		if (error) {
			int color = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.md_error);
			icon.setColorFilter(color);
			text.setTextColor(color);
		}
		row.setOnClickListener(v -> action.run());
		parent.addView(row);
	}

	private void showFileInfo(AppItem item) {
		FragmentActivity activity = getActivity();
		if (activity == null) {
			return;
		}
		File dir = new File(item.getPathExt());
		// 游戏是个目录（jar + 配置 + 数据），必须递归求和，否则目录 length() 恒为 0
		new Thread(() -> {
			long size = sizeOf(dir);
			long modified = dir.lastModified();
			activity.runOnUiThread(() -> {
				if (!isAdded()) {
					return;
				}
				showFileInfoDialog(item, dir, size, modified);
			});
		}, "app-info").start();
	}

	private void showFileInfoDialog(AppItem item, File dir, long size, long modified) {
		View content = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_app_info, null);
		TextView name = content.findViewById(R.id.info_name);
		TextView vendor = content.findViewById(R.id.info_vendor);
		TextView version = content.findViewById(R.id.info_version);
		TextView sizeView = content.findViewById(R.id.info_size);
		TextView modifiedView = content.findViewById(R.id.info_modified);
		TextView pathView = content.findViewById(R.id.info_path);

		name.setText(orDash(item.getTitle()));
		vendor.setText(orDash(item.getAuthor()));
		version.setText(orDash(item.getVersion()));
		sizeView.setText(formatSize(size));
		modifiedView.setText(modified > 0
				? new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(new Date(modified))
				: "—");
		pathView.setText(item.getPathExt());
		new MaterialAlertDialogBuilder(requireContext())
				.setTitle(R.string.sheet_info)
				.setView(content)
				.setPositiveButton(android.R.string.ok, null)
				.show();
	}

	private static String orDash(String value) {
		return value == null || value.trim().isEmpty() ? "—" : value;
	}

	private static long sizeOf(File file) {
		if (file == null || !file.exists()) {
			return 0;
		}
		if (file.isFile()) {
			return file.length();
		}
		File[] children = file.listFiles();
		if (children == null) {
			return 0;
		}
		long total = 0;
		for (File child : children) {
			total += sizeOf(child);
		}
		return total;
	}

	private static String formatSize(long bytes) {
		if (bytes < 1024) {
			return bytes + " B";
		}
		if (bytes < 1048576) {
			return String.format(Locale.US, "%.0f KB", bytes / 1024f);
		}
		return String.format(Locale.US, "%.1f MB", bytes / 1048576f);
	}

	/** 排序也走底部托盘：点已选中的项可切换升/降序 */
	private void showSortSheet() {
		Context context = requireContext();
		LinearLayout container = new LinearLayout(context);
		container.setOrientation(LinearLayout.VERTICAL);
		int padding = (int) (getResources().getDisplayMetrics().density * 8);
		container.setPadding(0, padding, 0, padding);

		BottomSheetDialog dialog = new BottomSheetDialog(context);
		String[] entries = getResources().getStringArray(R.array.pref_app_sort_entries);
		int variant = preferences.getInt(PREF_APP_SORT, 0);
		int current = variant & 0x7FFFFFFF;
		boolean ascending = variant >= 0;
		for (int i = 0; i < entries.length; i++) {
			boolean checked = i == current;
			View row = LayoutInflater.from(context).inflate(R.layout.item_sheet_action, container, false);
			ImageView icon = row.findViewById(R.id.action_icon);
			TextView text = row.findViewById(R.id.action_text);
			icon.setImageResource(checked
					? (ascending ? R.drawable.ic_arrow_up : R.drawable.ic_arrow_down)
					: R.drawable.ic_action_sort);
			icon.setAlpha(checked ? 1f : 0.6f);
			text.setText(entries[i]);
			final int sortVariant = i;
			row.setOnClickListener(v -> {
				setSort(sortVariant);
				dialog.dismiss();
			});
			container.addView(row);
		}
		dialog.setContentView(container);
		M3Sheet.apply(dialog);
		dialog.show();
	}

	private void setSort(int sortVariant) {
		if (preferences.getInt(PREF_APP_SORT, 0) == sortVariant) {
			sortVariant |= 0x80000000;
		}
		preferences.edit().putInt(PREF_APP_SORT, sortVariant).apply();
	}

	private String boundIconMode;
	private boolean selectionUiShown;
	private ru.playsoftware.j2meloader.util.SelectionBackCallback selectionBackCallback;

	private void onSelectionChanged(int count) {
		if (binding == null) {
			return;
		}
		if (count > 0) {
			enterSelectionUi(count);
		} else {
			leaveSelectionUi();
		}
	}

	private void enterSelectionUi(int count) {
		if (!selectionUiShown) {
			selectionUiShown = true;
			ru.playsoftware.j2meloader.util.Toolbars.enterSelection(binding.toolbar,
					R.menu.app_selection, () -> exitSelection(true));
			binding.searchBox.setVisibility(View.GONE);
			binding.floatingActionButton.setVisibility(View.GONE);
			if (selectionBackCallback != null) {
				selectionBackCallback.setEnabled(true);
			}
		}
		binding.toolbar.setTitle(getString(R.string.selection_count, count));
	}

	private void leaveSelectionUi() {
		if (!selectionUiShown || binding == null) {
			return;
		}
		selectionUiShown = false;
		ru.playsoftware.j2meloader.util.Toolbars.leaveSelection(binding.toolbar,
				R.menu.main, R.string.tab_emulator);
		binding.toolbar.getMenu().findItem(R.id.action_search).setVisible(false);
		binding.searchBox.setVisibility(View.VISIBLE);
		binding.floatingActionButton.setVisibility(View.VISIBLE);
		if (selectionBackCallback != null) {
			selectionBackCallback.setEnabled(false);
		}
	}

	private void exitSelection(boolean fromBack) {
		if (!adapter.isSelectionMode()) {
			return;
		}
		adapter.exitSelection();
		if (fromBack) {
			Toast.makeText(requireContext(), R.string.selection_cancelled, Toast.LENGTH_SHORT).show();
		}
	}

	private void confirmDeleteSelected() {
		List<AppItem> items = adapter.getSelectedItems();
		if (items.isEmpty()) {
			return;
		}
		new MaterialAlertDialogBuilder(requireActivity())
				.setTitle(android.R.string.dialog_alert_title)
				.setMessage(getResources().getQuantityString(R.plurals.selection_delete_message,
						items.size(), items.size()))
				.setPositiveButton(android.R.string.ok, (dialog, which) -> {
					for (AppItem item : items) {
						AppUtils.deleteApp(item);
					}
					appRepository.delete(items);
					adapter.exitSelection();
				})
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	private void onDbUpdated(List<AppItem> items) {
		adapter.setItems(items);
		if (appUri != null) {
			InstallerDialog.newInstance(appUri).show(getParentFragmentManager(), "installer");
			appUri = null;
		}
	}

	@Override
	public void onDestroyView() {
		super.onDestroyView();
		binding = null;
	}

	@Override
	public void onDestroy() {
		ui.removeCallbacksAndMessages(null);
		super.onDestroy();
	}
}
