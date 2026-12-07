/*
 * Copyright 2015-2016 Nickolay Savchenko
 * Copyright 2017-2018 Nikita Shakarun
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

package ru.playsoftware.j2meloader;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewConfiguration;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.Nullable;
import androidx.activity.result.contract.ActivityResultContracts;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.content.ContextCompat;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.PreferenceManager;

import java.io.File;
import java.util.Map;

import ru.playsoftware.j2meloader.applist.AppListModel;
import ru.playsoftware.j2meloader.applist.AppsListFragment;
import ru.playsoftware.j2meloader.base.BaseActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import ru.playsoftware.j2meloader.config.Config;
import ru.playsoftware.j2meloader.online.OnlineGamesFragment;
import ru.playsoftware.j2meloader.util.FileUtils;
import ru.playsoftware.j2meloader.util.PickDirResultContract;
import ru.woesss.j2me.installer.InstallerDialog;

import static ru.playsoftware.j2meloader.util.Constants.PREF_EMULATOR_DIR;
import static ru.playsoftware.j2meloader.util.Constants.PREF_STORAGE_WARNING_SHOWN;
import static ru.playsoftware.j2meloader.util.Constants.PREF_TOOLBAR;
import static ru.playsoftware.j2meloader.util.Constants.PREF_TOOLBAR_MIGRATED;

public class MainActivity extends BaseActivity {
	private static final String[] STORAGE_PERMISSIONS = {Manifest.permission.WRITE_EXTERNAL_STORAGE};

	private final ActivityResultLauncher<String[]> permissionsLauncher = registerForActivityResult(
			new ActivityResultContracts.RequestMultiplePermissions(),
			this::onPermissionResult);
	private final ActivityResultLauncher<String> notificationLauncher = registerForActivityResult(
			new ActivityResultContracts.RequestPermission(), granted -> {
				if (!granted) {
					showNotificationGuide();
				}
			});
	private final ActivityResultLauncher<String> openDirLauncher = registerForActivityResult(
			new PickDirResultContract(),
			this::onPickDirResult);

	private SharedPreferences preferences;
	private long lastBackPressTime;
	private Uri pendingUri;
	private AppListModel appListModel;

	@Override
	public void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		// 上次崩过、而且崩溃页还没展示过：交给独立进程的崩溃页展示一次，不阻塞本次启动
		String lastCrash = ru.playsoftware.j2meloader.crashes.CrashLog.read(this);
		if (lastCrash != null && !lastCrash.isEmpty()
				&& !ru.playsoftware.j2meloader.crashes.CrashLog.isShown(this)) {
			try {
				android.content.Intent crash = new android.content.Intent(
						this, ru.playsoftware.j2meloader.crashes.CrashViewActivity.class);
				crash.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
						| android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
				startActivity(crash);
			} catch (Exception ignored) {
			}
		}
		try {
			initUi(savedInstanceState);
		} catch (Throwable t) {
			ru.playsoftware.j2meloader.crashes.CrashLog.save(this, t);
			showCrashScreen(ru.playsoftware.j2meloader.crashes.CrashLog.describe(t));
		}
	}

	private void initUi(@Nullable Bundle savedInstanceState) {
		setContentView(R.layout.activity_main);
		if (FileUtils.isExternalStorageLegacy()) {
			permissionsLauncher.launch(STORAGE_PERMISSIONS);
		}
		appListModel = new ViewModelProvider(this).get(AppListModel.class);
		setupBottomNavigation(savedInstanceState);
		preferences = PreferenceManager.getDefaultSharedPreferences(this);
		if (!preferences.contains(PREF_TOOLBAR)) {
			boolean enable = !ViewConfiguration.get(this).hasPermanentMenuKey();
			preferences.edit().putBoolean(PREF_TOOLBAR, enable).apply();
		}
		// 一次性迁移：老版本里游戏页默认没有顶栏，导致顶部空白、作弊/加速只能靠浮动图标。
		// 这里给所有存量安装把顶栏打开一次，之后仍然尊重用户在设置里的开关。
		if (!preferences.getBoolean(PREF_TOOLBAR_MIGRATED, false)) {
			preferences.edit()
					.putBoolean(PREF_TOOLBAR, true)
					.putBoolean(PREF_TOOLBAR_MIGRATED, true)
					.apply();
		}
		boolean warningShown = preferences.getBoolean(PREF_STORAGE_WARNING_SHOWN, false);
		if (!FileUtils.isExternalStorageLegacy() && !warningShown) {
			showScopedStorageDialog();
			preferences.edit().putBoolean(PREF_STORAGE_WARNING_SHOWN, true).apply();
		}
		setVolumeControlStream(AudioManager.STREAM_MUSIC);
		setupBackToExit();
	}

	@Override
	protected void onResume() {
		super.onResume();
		ensureNotificationPermission();
		promptPendingInstalls();
	}

	/** 本次进程里是否已经弹过系统授权框，避免每次 onResume 都弹 */
	private boolean notificationPrompted;

	private void ensureNotificationPermission() {
		if (Build.VERSION.SDK_INT < 33) {
			return;
		}
		if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
				== PackageManager.PERMISSION_GRANTED) {
			return;
		}
		if (notificationPrompted) {
			return;
		}
		notificationPrompted = true;
		notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
	}

	/** 用户拒绝了通知权限：后台下载完成就没法提醒，直接给个去设置的入口 */
	private void showNotificationGuide() {
		new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
				.setTitle(R.string.notification_permission_title)
				.setMessage(R.string.notification_permission_message)
				.setPositiveButton(R.string.notification_permission_open, (dialog, which) -> {
					try {
						Intent intent = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
								.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
						startActivity(intent);
					} catch (Exception e) {
						startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
								.setData(android.net.Uri.parse("package:" + getPackageName())));
					}
				})
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	private final ru.playsoftware.j2meloader.online.DownloadCenter.Listener downloadListener =
			new ru.playsoftware.j2meloader.online.DownloadCenter.Listener() {
				@Override
				public void onUpdate(ru.playsoftware.j2meloader.online.DownloadRecord record) {
				}

				@Override
				public void onCompleted(ru.playsoftware.j2meloader.online.DownloadRecord record,
										java.io.File file) {
					handler.removeCallbacks(installCheck);
					handler.postDelayed(installCheck, 900);
				}

			};

	private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

	/** 等队列空了再弹，避免边下边弹 */
	private final Runnable installCheck = new Runnable() {
		@Override
		public void run() {
			if (!ru.playsoftware.j2meloader.EmulatorApplication.isAppForeground()) {
				return;
			}
			for (ru.playsoftware.j2meloader.online.DownloadRecord r
					: ru.playsoftware.j2meloader.online.DownloadCenter.get(MainActivity.this).snapshot()) {
				if (r.isActive()) {
					handler.postDelayed(this, 700);
					return;
				}
			}
			promptPendingInstalls();
		}
	};

	@Override
	protected void onStart() {
		super.onStart();
		ru.playsoftware.j2meloader.online.DownloadCenter.get(this).addListener(downloadListener);
	}

	@Override
	protected void onStop() {
		ru.playsoftware.j2meloader.online.DownloadCenter.get(this).removeListener(downloadListener);
		handler.removeCallbacksAndMessages(null);
		super.onStop();
	}

	/**
	 * 后台下载完成时只发了通知，回到前台补弹安装对话框。
	 * 队列在 PendingInstalls 里，跨页面、跨进程都不会丢。
	 */
	private void promptPendingInstalls() {
		if (isFinishing() || getSupportFragmentManager().isStateSaved()) {
			return;
		}
		if (getSupportFragmentManager().findFragmentByTag("installer") != null) {
			return;
		}
		java.util.List<java.io.File> files =
				ru.playsoftware.j2meloader.online.PendingInstalls.take(this);
		if (files.isEmpty()) {
			return;
		}
		ru.playsoftware.j2meloader.online.InstallNotifier.cancel(this);
		ru.playsoftware.j2meloader.online.OnlineInstaller
				.showInstallDialog(getSupportFragmentManager(), files);
	}

	/** 返回键：先回模拟器页，再按一次提示、两次内再按才退出 */
	private void setupBackToExit() {
		getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
			@Override
			public void handleOnBackPressed() {
				long now = System.currentTimeMillis();
				if (now - lastBackPressTime < 2000) {
					finish();
					return;
				}
				lastBackPressTime = now;
				Toast.makeText(MainActivity.this, R.string.press_back_again_to_exit,
						Toast.LENGTH_SHORT).show();
			}
		});
	}

	/** 直接用原生控件铺满屏，绕开所有主题/布局依赖，保证一定能显示并能继续启动 */
	private void showCrashScreen(String trace) {
		int pad = (int) (16 * getResources().getDisplayMetrics().density);
		android.widget.LinearLayout root = new android.widget.LinearLayout(this);
		root.setOrientation(android.widget.LinearLayout.VERTICAL);

		android.widget.ScrollView scroll = new android.widget.ScrollView(this);
		android.widget.TextView text = new android.widget.TextView(this);
		text.setPadding(pad, pad, pad, pad);
		text.setTextSize(11);
		text.setTypeface(android.graphics.Typeface.MONOSPACE);
		text.setTextIsSelectable(true);
		text.setText(trace);
		scroll.addView(text);
		root.addView(scroll, new android.widget.LinearLayout.LayoutParams(
				android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		android.widget.LinearLayout bar = new android.widget.LinearLayout(this);
		bar.setOrientation(android.widget.LinearLayout.HORIZONTAL);
		bar.setGravity(android.view.Gravity.END);
		bar.setPadding(pad, 0, pad, pad);

		android.widget.Button copy = new android.widget.Button(this);
		copy.setText(R.string.crash_report_copy);
		copy.setOnClickListener(v -> {
			android.content.ClipboardManager cm =
					(android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
			if (cm != null) {
				cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", trace));
			}
			android.widget.Toast.makeText(this, R.string.crash_report_copied,
					android.widget.Toast.LENGTH_SHORT).show();
		});
		android.widget.Button proceed = new android.widget.Button(this);
		proceed.setText(R.string.crash_report_continue);
		proceed.setOnClickListener(v -> {
			ru.playsoftware.j2meloader.crashes.CrashLog.clear(this);
			recreate();
		});
		bar.addView(copy);
		bar.addView(proceed);
		root.addView(bar);

		setContentView(root);
	}

	private void setupBottomNavigation(@Nullable Bundle savedInstanceState) {
		BottomNavigationView nav = findViewById(R.id.bottom_nav);
		nav.setOnItemSelectedListener(item -> {
			int id = item.getItemId();
			if (id == R.id.tab_emulator) {
				showTab(R.id.tab_emulator);
			} else if (id == R.id.tab_library) {
				showTab(R.id.tab_library);
			}
			return true;
		});
		if (savedInstanceState == null) {
			Intent intent = getIntent();
			Uri uri = null;
			if ((intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
				uri = intent.getData();
			}
			pendingUri = uri;
			nav.setSelectedItemId(R.id.tab_emulator);
		}
	}

	private void showTab(int itemId) {
		Fragment target = itemId == R.id.tab_library
				? libraryFragment()
				: emulatorFragment();
		FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
		tx.setReorderingAllowed(true);
		for (Fragment f : getSupportFragmentManager().getFragments()) {
			if (f != target && !f.isHidden()) {
				tx.hide(f);
			}
		}
		if (target.isAdded()) {
			tx.show(target);
		} else {
			tx.add(R.id.container, target, "tab-" + itemId);
		}
		tx.commit();
	}

	private Fragment emulatorFragment() {
		Fragment f = getSupportFragmentManager().findFragmentByTag("tab-" + R.id.tab_emulator);
		if (f == null) {
			f = AppsListFragment.newInstance(pendingUri);
			pendingUri = null;
		}
		return f;
	}

	private Fragment libraryFragment() {
		Fragment f = getSupportFragmentManager().findFragmentByTag("tab-" + R.id.tab_library);
		return f != null ? f : new OnlineGamesFragment();
	}

	private void checkAndCreateDirs() {
		String emulatorDir = Config.getEmulatorDir();
		File dir = new File(emulatorDir);
		if (dir.isDirectory() && dir.canWrite()) {
			FileUtils.initWorkDir(dir);
			appListModel.onWorkDirReady();
			return;
		}
		if (dir.exists() || dir.getParentFile() == null || !dir.getParentFile().isDirectory()
				|| !dir.getParentFile().canWrite()) {
			alertDirCannotCreate(emulatorDir);
			return;
		}
		alertCreateDir();
	}

	private void alertDirCannotCreate(String emulatorDir) {
		new MaterialAlertDialogBuilder(this)
				.setTitle(R.string.error)
				.setCancelable(false)
				.setMessage(getString(R.string.create_apps_dir_failed, emulatorDir))
				.setNegativeButton(R.string.exit, (d, w) -> finish())
				.setPositiveButton(R.string.choose, (d, w) -> openDirLauncher.launch(null))
				.show();
	}

	private void onPermissionResult(Map<String, Boolean> status) {
		if (!status.containsValue(false)) {
			checkAndCreateDirs();
		} else if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
			new MaterialAlertDialogBuilder(this)
					.setTitle(android.R.string.dialog_alert_title)
					.setCancelable(false)
					.setMessage(R.string.permission_request_failed)
					.setNegativeButton(R.string.retry, (d, w) ->
							permissionsLauncher.launch(STORAGE_PERMISSIONS))
					.setPositiveButton(R.string.exit, (d, w) -> finish())
					.show();
		} else {
			Toast.makeText(this, R.string.permission_request_failed, Toast.LENGTH_SHORT).show();
			finish();
		}
	}

	private void showScopedStorageDialog() {
		String message = getString(R.string.scoped_storage_warning) + Config.getEmulatorDir();
		new MaterialAlertDialogBuilder(this)
				.setTitle(R.string.warning)
				.setCancelable(false)
				.setMessage(message)
				.setPositiveButton(android.R.string.ok, null)
				.show();
	}

	private void onPickDirResult(Uri uri) {
		if (uri == null) {
			checkAndCreateDirs();
			return;
		}
		File file = new File(uri.getPath());
		applyWorkDir(file);
	}

	private void alertCreateDir() {
		String emulatorDir = Config.getEmulatorDir();
		String lblChange = getString(R.string.change);
		String msg = getString(R.string.alert_msg_workdir_not_exists, emulatorDir, lblChange);
		new MaterialAlertDialogBuilder(this)
				.setTitle(android.R.string.dialog_alert_title)
				.setCancelable(false)
				.setMessage(msg)
				.setPositiveButton(R.string.create, (d, w) -> applyWorkDir(new File(emulatorDir)))
				.setNeutralButton(lblChange, (d, w) -> openDirLauncher.launch(emulatorDir))
				.setNegativeButton(R.string.exit, (d, w) -> finish())
				.show();
	}

	private void applyWorkDir(File file) {
		String path = file.getAbsolutePath();
		if (!FileUtils.initWorkDir(file)) {
			alertDirCannotCreate(path);
			return;
		}
		preferences.edit().putString(PREF_EMULATOR_DIR, path).apply();
	}

	@Override
	protected void onNewIntent(Intent intent) {
		super.onNewIntent(intent);
		Uri uri = intent.getData();
		if (uri != null) {
			InstallerDialog.newInstance(uri).show(getSupportFragmentManager(), "installer");
		}
	}
}
