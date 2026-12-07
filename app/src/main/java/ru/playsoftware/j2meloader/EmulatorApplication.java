/*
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

import android.annotation.SuppressLint;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;

import org.acra.ACRA;
import org.acra.config.CoreConfigurationBuilder;
import org.acra.config.DialogConfigurationBuilder;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

import ru.playsoftware.j2meloader.util.Constants;
import ru.playsoftware.j2meloader.util.FileUtils;
import ru.playsoftware.j2meloader.util.ThemePalette;

public class EmulatorApplication extends Application {
	private static final String[] VALID_SIGNATURES = {
			"78EF7758720A9902F731ED706F72C669C39B765C", // GPlay
			"289F84A32207DF89BE749481ED4BD07E15FC268F", // F-Droid
			"FA8AA497194847D5715BAA62C6344D75A936EBA6" // Private
	};

	private static EmulatorApplication instance;
	/** 有多少个 Activity 处于 started 状态：用来判断 App 是否在前台 */
	private static int startedCount;

	private final SharedPreferences.OnSharedPreferenceChangeListener themeListener = (sharedPreferences, key) -> {
		if (key.equals(Constants.PREF_THEME)) {
			setNightMode(sharedPreferences.getString(Constants.PREF_THEME, null));
		}
	};
	private abstract static class SimpleActivityLifecycle
			implements android.app.Application.ActivityLifecycleCallbacks {
		@Override
		public void onActivityCreated(@NonNull android.app.Activity activity,
									  android.os.Bundle savedInstanceState) {
		}

		@Override
		public void onActivityResumed(@NonNull android.app.Activity activity) {
		}

		@Override
		public void onActivityPaused(@NonNull android.app.Activity activity) {
		}

		@Override
		public void onActivityDestroyed(@NonNull android.app.Activity activity) {
		}

		@Override
		public void onActivitySaveInstanceState(@NonNull android.app.Activity activity,
												@NonNull android.os.Bundle outState) {
		}
	}

	public static EmulatorApplication getInstance() {
		return instance;
	}

	public static boolean isAppForeground() {
		return startedCount > 0;
	}

	@SuppressWarnings("ConstantConditions")
	@Override
	public void onCreate() {
		super.onCreate();
		registerActivityLifecycleCallbacks(new SimpleActivityLifecycle() {
			@Override
			public void onActivityStarted(@NonNull android.app.Activity activity) {
				startedCount++;
			}

			@Override
			public void onActivityStopped(@NonNull android.app.Activity activity) {
				if (startedCount > 0) {
					startedCount--;
				}
			}
		});
	}

	@SuppressWarnings("ConstantConditions")
	@Override
	protected void attachBaseContext(Context base) {
		super.attachBaseContext(base);
		instance = this;

		ACRA.init(this, new CoreConfigurationBuilder()
				.withBuildConfigClass(BuildConfig.class)
				.withParallel(false)
				.withSendReportsInDevMode(false)
				.withPluginConfigurations(new DialogConfigurationBuilder()
						.withTitle(getString(R.string.crash_dialog_title))
						.withText(getString(R.string.crash_dialog_message))
						.withPositiveButtonText(getString(R.string.report_crash))
						.withResTheme(androidx.appcompat.R.style.Theme_AppCompat_DayNight_Dialog)
						.withEnabled(true)
						.build()
				));
		boolean enabled = isSignatureValid() && !BuildConfig.FLAVOR.equals("dev");
		ACRA.getErrorReporter().setEnabled(enabled);
		// dev 版 ACRA 是关的，这里自建兜底，闪退后能直接看到堆栈
		// :crash 进程只负责展示崩溃页，不要再装一遍兜底，否则会自己捕自己
		if (!enabled && !getProcessName().endsWith(":crash")) {
			ru.playsoftware.j2meloader.crashes.CrashLog.install(this);
		}
		SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
		migrateLegacyTheme(sp);
		sp.registerOnSharedPreferenceChangeListener(themeListener);
		setNightMode(sp.getString(Constants.PREF_THEME, null));
		AppCompatDelegate.setCompatVectorFromResourcesEnabled(true);
	}

	@NonNull
	public static String getProcessName() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			return Application.getProcessName();
		} else {
			return FileUtils.getText("/proc/self/cmdline").trim();
		}
	}

	@SuppressLint("PackageManagerGetSignatures")
	private boolean isSignatureValid() {
		try {
			Signature[] signatures;
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
				PackageInfo info = getPackageManager()
						.getPackageInfo(getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
				if (info == null || info.signingInfo == null) {
					// 极少数 ROM/测试环境拿不到签名信息，按未授权处理即可，不能因此崩溃
					return false;
				}
				signatures = info.signingInfo.getApkContentsSigners();
			} else {
				PackageInfo info = getPackageManager()
						.getPackageInfo(getPackageName(), PackageManager.GET_SIGNATURES);
				if (info == null || info.signatures == null) {
					return false;
				}
				signatures = info.signatures;
			}
			MessageDigest md = MessageDigest.getInstance("SHA-1");
			for (Signature signature : signatures) {
				md.update(signature.toByteArray());
				String sha1 = String.format("%032X", new BigInteger(1, md.digest()));
				if (Arrays.asList(VALID_SIGNATURES).contains(sha1)) {
					return true;
				}
			}
		} catch (PackageManager.NameNotFoundException e) {
			e.printStackTrace();
		} catch (NoSuchAlgorithmException e) {
			e.printStackTrace();
		}
		return false;
	}

	/** 老用户的 pref_theme=monet 迁移成“跟随系统 + 壁纸取色配色” */
	private void migrateLegacyTheme(SharedPreferences sp) {
		if (!"monet".equals(sp.getString(Constants.PREF_THEME, null))) {
			return;
		}
		sp.edit()
				.putString(Constants.PREF_THEME, "system")
				.putString(Constants.PREF_PALETTE, ThemePalette.MONET)
				.apply();
	}

	/** 供设置页即时应用深浅模式；内部只调 AppCompatDelegate，模式真变了它会自己重建页面 */
	public void setNightMode(String theme) {
		if (theme == null) {
			theme = getString(R.string.pref_theme_default);
		}
		switch (theme) {
			case "light":
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
				break;
			case "dark":
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
				break;
			case "auto-battery":
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_AUTO_BATTERY);
				break;
			case "auto-time":
				//noinspection deprecation
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_AUTO_TIME);
				break;
			case "monet":
				// 旧版把“壁纸取色”塞进了深浅模式，现在拆成独立项：这里只当跟随系统处理
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
				break;
			default:
			case "system":
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
				break;
		}
	}
}
