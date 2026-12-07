/*
 * Copyright 2017-2019 Nikita Shakarun
 * Copyright 2019-2024 Yury Kharchenko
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

package ru.playsoftware.j2meloader.settings;

import static ru.playsoftware.j2meloader.util.Constants.PREF_ADD_CUTOUT_AREA;
import static ru.playsoftware.j2meloader.util.Constants.PREF_DOWNLOAD_DIR;
import static ru.playsoftware.j2meloader.util.Constants.PREF_DOWNLOAD_DIR_CUSTOM;
import static ru.playsoftware.j2meloader.util.Constants.PREF_EMULATOR_DIR;
import static ru.playsoftware.j2meloader.applist.GameIconRenderer.PREF_GAME_ICON;
import static ru.playsoftware.j2meloader.util.Constants.PREF_THEME;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.res.XmlResourceParser;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import org.xmlpull.v1.XmlPullParser;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.config.Config;
import ru.playsoftware.j2meloader.config.ProfilesActivity;
import ru.playsoftware.j2meloader.util.Constants;
import ru.playsoftware.j2meloader.util.FileUtils;
import ru.playsoftware.j2meloader.util.PickDirResultContract;
import ru.playsoftware.j2meloader.util.StorageDirs;
import ru.playsoftware.j2meloader.util.ThemePalette;

public class SettingsFragment extends PreferenceFragmentCompat {
	private static final String TAG = "SettingsFragment";

	private static final String DOWNLOAD_DIR_CUSTOM = StorageDirs.CUSTOM;

	private Preference prefFolder;
	private DropdownPreference prefDownloadDir;
	private final ActivityResultLauncher<String> openDirLauncher = registerForActivityResult(
			new PickDirResultContract(),
			this::onPickDirResult);
	private final ActivityResultLauncher<String> openDownloadDirLauncher = registerForActivityResult(
			new PickDirResultContract(),
			this::onPickDownloadDir);

	@Override
	public void onCreatePreferences(Bundle bundle, String s) {
		addPreferencesFromResource(R.xml.preferences);
		initLanguages();
		bindThemeRow();
		bindSheetRow(findPreference(PREF_GAME_ICON), R.string.pref_game_icon_title,
				R.string.pref_value_icon_desc);
		bindDownloadDirRow();
		findPreference("pref_default_settings").setIntent(new Intent(requireActivity(), ProfilesActivity.class));
		findPreference("pref_backup").setOnPreferenceClickListener(preference -> {
			Intent intent = new Intent(requireActivity(), BackupActivity.class);
			startActivity(intent);
			return true;
		});
		prefFolder = findPreference(PREF_EMULATOR_DIR);
		prefFolder.setOnPreferenceClickListener(preference -> {
			showWorkDirSheet();
			return true;
		});
		refreshWorkDirSummary();
		bindStorageAccess();
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			findPreference(PREF_ADD_CUTOUT_AREA).setVisible(true);
		}
	}

	private void initLanguages() {
		DropdownPreference prefLanguage = findPreference("pref_language");
		if (prefLanguage == null) {
			return;
		}
		Context context = requireContext();
		List<String> tags = new ArrayList<>();
		tags.add("");
		@SuppressLint("DiscouragedApi")
		int id = context.getResources()
				.getIdentifier("_generated_res_locale_config", "xml", context.getPackageName());
		try (XmlResourceParser parser = context.getResources().getXml(id)) {
			for (int type = parser.next(); type != XmlPullParser.END_DOCUMENT; type = parser.next()) {
				if (type != XmlPullParser.START_TAG || !"locale".equals(parser.getName())) {
					continue;
				}
				for (int i = 0; i < parser.getAttributeCount(); i++) {
					if ("name".equals(parser.getAttributeName(i))) {
						tags.add(parser.getAttributeValue(i));
						break;
					}
				}
			}
		} catch (Exception e) {
			Log.e(TAG, "initLanguages: ", e);
		}
		String[] languageTags = tags.toArray(new String[0]);
		String[] languageNames = new String[languageTags.length];
		languageNames[0] = context.getString(R.string.pref_theme_system);
		for (int i = 1; i < languageTags.length; i++) {
			Locale locale = Locale.forLanguageTag(languageTags[i]);
			languageNames[i] = locale.getDisplayName(locale);
		}
		prefLanguage.setEntryValues(languageTags);
		prefLanguage.setEntries(languageNames);
		LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
		Locale locale = locales.isEmpty() ? null : locales.get(0);
		prefLanguage.setValue(locale == null ? "" : locale.toLanguageTag());
		prefLanguage.setOnPreferenceChangeListener((preference, value) -> {
			AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags((String) value));
			return true;
		});
		bindSheetRow(prefLanguage, R.string.pref_language, R.string.pref_value_language_desc);
	}

	/** 主题：点一下进 M3 二级页，不再原地下拉 */
	private void bindThemeRow() {
		Preference mode = findPreference(PREF_THEME);
		if (mode != null) {
			mode.setOnPreferenceClickListener(p -> {
				openThemeSection(ThemePickerActivity.SECTION_MODE);
				return true;
			});
		}
		Preference palette = findPreference(Constants.PREF_PALETTE);
		if (palette != null) {
			palette.setOnPreferenceClickListener(p -> {
				openThemeSection(ThemePickerActivity.SECTION_PALETTE);
				return true;
			});
		}
	}

	private void openThemeSection(String section) {
		Intent intent = new Intent(requireActivity(), ThemePickerActivity.class);
		intent.putExtra(ThemePickerActivity.EXTRA_SECTION, section);
		startActivity(intent);
	}

	/** 两个条目的副标题显示当前值，一眼能看出现在是什么 */
	private void refreshThemeSummaries() {
		Preference mode = findPreference(PREF_THEME);
		if (mode != null) {
			mode.setSummary(currentModeName());
		}
		Preference palette = findPreference(Constants.PREF_PALETTE);
		if (palette != null) {
			String key = getPreferenceManager().getSharedPreferences()
					.getString(Constants.PREF_PALETTE, ThemePalette.DEFAULT);
			palette.setSummary(getString(ThemePalette.nameRes(key)));
		}
	}

	private CharSequence currentModeName() {
		String value = getPreferenceManager().getSharedPreferences()
				.getString(PREF_THEME, getString(R.string.pref_theme_default));
		try {
			CharSequence[] values = getResources().getTextArray(R.array.pref_theme_values);
			CharSequence[] entries = getResources().getTextArray(R.array.pref_theme_entries);
			for (int i = 0; i < values.length && i < entries.length; i++) {
				if (String.valueOf(values[i]).equals(value)) {
					return entries[i];
				}
			}
		} catch (Exception e) {
			Log.w(TAG, "theme arrays missing", e);
		}
		return getString(R.string.pref_theme_summary);
	}

	/** 语言 / 游戏图标 / 下载目录：点一下升起 M3 底部托盘，选中即收起 */
	private void bindSheetRow(Preference preference, int titleRes, int descRes) {
		if (!(preference instanceof DropdownPreference)) {
			return;
		}
		DropdownPreference pref = (DropdownPreference) preference;
		pref.setOnPreferenceClickListener(p -> {
			SheetChooser.show(requireContext(), getText(titleRes), getText(descRes),
					pref.getEntries(), pref.getEntryValues(), pref.getValue(),
					value -> {
						if (pref.callChangeListener(value)) {
							pref.setValue(value);
						}
					});
			return true;
		});
	}

	/** 下载目录：预设三项 + 自定义，选自定义就打开目录选择器 */
	private void bindDownloadDirRow() {
		prefDownloadDir = findPreference(PREF_DOWNLOAD_DIR);
		if (prefDownloadDir == null) {
			return;
		}
		prefDownloadDir.setOnPreferenceClickListener(p -> {
			SheetChooser.show(requireContext(),
					getText(R.string.pref_download_dir_title),
					getText(R.string.pref_download_dir_summary),
					prefDownloadDir.getEntries(), prefDownloadDir.getEntryValues(),
					prefDownloadDir.getValue(),
					value -> {
						if (DOWNLOAD_DIR_CUSTOM.equals(value)) {
							ensureAllFilesAccess(() -> openDownloadDirLauncher.launch(currentCustomDownloadDir()));
							return;
						}
						if (prefDownloadDir.callChangeListener(value)) {
							prefDownloadDir.setValue(value);
							refreshDownloadDirValue();
						}
					});
			return true;
		});
	}

	@Override
	public void onResume() {
		super.onResume();
		refreshDownloadDirValue();
		refreshWorkDirSummary();
		refreshStorageAccess();
		refreshThemeSummaries();
	}

	/** 工作目录：和下载目录同一套预置项，选完校验可写再落盘 */
	private void showWorkDirSheet() {
		String mode = StorageDirs.modeOf(requireContext(), Config.getEmulatorDir());
		CharSequence[] entries = {
				getString(R.string.work_dir_external),
				getString(R.string.work_dir_private),
				getString(R.string.work_dir_public),
				getString(R.string.work_dir_custom)
		};
		CharSequence[] values = {
				StorageDirs.EXTERNAL, StorageDirs.PRIVATE, StorageDirs.PUBLIC, StorageDirs.CUSTOM
		};
		SheetChooser.show(requireContext(),
				getText(R.string.pref_emulator_dir),
				getText(R.string.work_dir_desc),
				entries, values, mode,
				value -> {
					if (StorageDirs.CUSTOM.equals(value)) {
						ensureAllFilesAccess(() -> openDirLauncher.launch(Config.getEmulatorDir()));
					} else {
						applyWorkDir(value);
					}
				});
	}

	/**
	 * 选自定义目录前先要“所有文件访问”。没有就直接引导去授权，
	 * 避免进了文件选择器才被老库一句英文拒绝（那句提示用户根本没法处理）。
	 */
	private void ensureAllFilesAccess(Runnable then) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
			then.run();
			return;
		}
		new MaterialAlertDialogBuilder(requireActivity())
				.setTitle(R.string.need_storage_access)
				.setMessage(R.string.need_storage_access_msg)
				.setNegativeButton(android.R.string.cancel, null)
				.setPositiveButton(R.string.go_settings, (d, w) -> openStorageAccess())
				.show();
	}

	private void applyWorkDir(String mode) {
		File dir = StorageDirs.resolve(requireContext(), mode);
		if (dir == null) {
			// 公共目录要“所有文件访问”，没授权就先去授权
			new MaterialAlertDialogBuilder(requireActivity())
					.setTitle(R.string.need_storage_access)
					.setMessage(R.string.need_storage_access_msg)
					.setNegativeButton(android.R.string.cancel, null)
					.setPositiveButton(R.string.go_settings, (d, w) -> openStorageAccess())
					.show();
			return;
		}
		if (!FileUtils.initWorkDir(dir)) {
			new MaterialAlertDialogBuilder(requireActivity())
					.setTitle(R.string.error)
					.setMessage(getString(R.string.create_apps_dir_failed, dir.getAbsolutePath()))
					.setNegativeButton(android.R.string.cancel, null)
					.show();
			return;
		}
		getPreferenceManager().getSharedPreferences().edit()
				.putString(PREF_EMULATOR_DIR, dir.getAbsolutePath())
				.apply();
		refreshWorkDirSummary();
	}

	private void refreshWorkDirSummary() {
		if (prefFolder == null) {
			return;
		}
		String path = Config.getEmulatorDir();
		String mode = StorageDirs.modeOf(requireContext(), path);
		String label;
		if (StorageDirs.PRIVATE.equals(mode)) {
			label = getString(R.string.work_dir_private);
		} else if (StorageDirs.PUBLIC.equals(mode)) {
			label = getString(R.string.work_dir_public);
		} else if (StorageDirs.CUSTOM.equals(mode)) {
			label = getString(R.string.work_dir_custom);
		} else {
			label = getString(R.string.work_dir_external);
		}
		prefFolder.setSummary(label + " · " + path);
	}

	private void bindStorageAccess() {
		Preference pref = findPreference("pref_storage_access");
		if (pref == null) {
			return;
		}
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
			pref.setVisible(false);
			return;
		}
		pref.setOnPreferenceClickListener(p -> {
			openStorageAccess();
			return true;
		});
		refreshStorageAccess();
	}

	private void refreshStorageAccess() {
		Preference pref = findPreference("pref_storage_access");
		if (pref == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
			return;
		}
		boolean granted = Environment.isExternalStorageManager();
		pref.setSummary(granted ? R.string.storage_access_granted
				: R.string.storage_access_denied);
	}

	private void openStorageAccess() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
			return;
		}
		Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
				Uri.parse("package:" + requireContext().getPackageName()));
		try {
			startActivity(intent);
		} catch (Exception e) {
			startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
		}
	}

	/** 自定义目录时右侧显示路径最后一段，其余情况回到条目文案 */
	private void refreshDownloadDirValue() {
		if (prefDownloadDir == null) {
			return;
		}
		if (!DOWNLOAD_DIR_CUSTOM.equals(prefDownloadDir.getValue())) {
			prefDownloadDir.setDisplayOverride(null);
			return;
		}
		String path = getPreferenceManager().getSharedPreferences()
				.getString(PREF_DOWNLOAD_DIR_CUSTOM, null);
		if (path == null || path.isEmpty()) {
			prefDownloadDir.setDisplayOverride(getText(R.string.pref_download_dir_custom));
			return;
		}
		File dir = new File(path);
		String name = dir.getName();
		prefDownloadDir.setDisplayOverride(name == null || name.isEmpty() ? path : name);
	}

	private String currentCustomDownloadDir() {
		String path = getPreferenceManager().getSharedPreferences()
				.getString(PREF_DOWNLOAD_DIR_CUSTOM, null);
		if (path != null && new File(path).isDirectory()) {
			return path;
		}
		return Config.getEmulatorDir();
	}

	private void onPickDownloadDir(Uri uri) {
		if (uri == null) {
			return;
		}
		File dir = new File(uri.getPath());
		if ((!dir.isDirectory() && !dir.mkdirs()) || !dir.canWrite()) {
			new MaterialAlertDialogBuilder(requireActivity())
					.setTitle(R.string.error)
					.setMessage(getString(R.string.download_dir_custom_failed, dir.getAbsolutePath()))
					.setNegativeButton(android.R.string.cancel, null)
					.setPositiveButton(R.string.choose, (d, w) ->
							ensureAllFilesAccess(() -> openDownloadDirLauncher.launch(currentCustomDownloadDir())))
					.show();
			return;
		}
		getPreferenceManager().getSharedPreferences().edit()
				.putString(PREF_DOWNLOAD_DIR_CUSTOM, dir.getAbsolutePath())
				.putString(PREF_DOWNLOAD_DIR, DOWNLOAD_DIR_CUSTOM)
				.apply();
		prefDownloadDir.setValue(DOWNLOAD_DIR_CUSTOM);
		refreshDownloadDirValue();
		Toast.makeText(requireContext(),
				getString(R.string.download_dir_custom_created, dir.getAbsolutePath()),
				Toast.LENGTH_SHORT).show();
	}

	private void onPickDirResult(Uri uri) {
		if (uri == null) {
			return;
		}
		File file = new File(uri.getPath());
		String path = file.getAbsolutePath();
		if (!FileUtils.initWorkDir(file)) {
			new MaterialAlertDialogBuilder(requireActivity())
					.setTitle(R.string.error)
					.setCancelable(false)
					.setMessage(getString(R.string.create_apps_dir_failed, path))
					.setNegativeButton(android.R.string.cancel, null)
					.setPositiveButton(R.string.choose, (d, w) -> ensureAllFilesAccess(() -> openDirLauncher.launch(null)))
					.show();
			return;
		}
		getPreferenceManager().getSharedPreferences().edit()
				.putString(PREF_EMULATOR_DIR, path)
				.apply();
		refreshWorkDirSummary();
	}
}
