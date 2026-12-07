/*
 * Copyright 2018 Nikita Shakarun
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

package ru.playsoftware.j2meloader.config;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.util.M3Sheet;

import static ru.playsoftware.j2meloader.util.Constants.*;

public class ProfilesActivity extends BaseActivity implements EditNameDialog.Callback {
	private ProfilesAdapter adapter;
	private SharedPreferences preferences;
	private final ActivityResultLauncher<String> editProfileLauncher = registerForActivityResult(
			new ActivityResultContract<String, String>() {
				@NonNull
				@Override
				public Intent createIntent(@NonNull Context context, String input) {
					return new Intent(ACTION_EDIT_PROFILE, Uri.parse(input),
							getApplicationContext(), ConfigActivity.class);
				}

				@Override
				public String parseResult(int resultCode, @Nullable Intent intent) {
					if (resultCode == Activity.RESULT_OK && intent != null) {
						return intent.getDataString();
					}
					return null;
				}
			},
			name -> {
				if (name != null) {
					adapter.addItem(new Profile(name));
				}
			});

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_profiles);
		setupToolbar();
		setTitle(R.string.profiles);

		preferences = PreferenceManager.getDefaultSharedPreferences(this);
		ArrayList<Profile> profiles = ProfilesManager.getProfiles();
		RecyclerView listView = findViewById(R.id.list_view);
		TextView emptyView = findViewById(R.id.empty_view);
		adapter = new ProfilesAdapter(getLayoutInflater(), profiles, this::showProfileSheet);
		listView.setLayoutManager(new LinearLayoutManager(this));
		listView.setAdapter(adapter);
		adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
			@Override
			public void onChanged() {
				updateEmpty(emptyView);
			}

			@Override
			public void onItemRangeInserted(int positionStart, int itemCount) {
				updateEmpty(emptyView);
			}

			@Override
			public void onItemRangeRemoved(int positionStart, int itemCount) {
				updateEmpty(emptyView);
			}
		});
		updateEmpty(emptyView);
		final String def = preferences.getString(PREF_DEFAULT_PROFILE, null);
		if (def != null) {
			for (int i = profiles.size() - 1; i >= 0; i--) {
				Profile profile = profiles.get(i);
				if (profile.getName().equals(def)) {
					adapter.setDefault(profile);
					break;
				}
			}
		}
	}

	private void updateEmpty(TextView emptyView) {
		emptyView.setVisibility(adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
	}

	/** 预设操作改走底部弹层，和模拟器页保持一致 */
	private void showProfileSheet(int position, View anchor) {
		if (position < 0 || position >= adapter.getItemCount()) {
			return;
		}
		Profile profile = adapter.getItem(position);
		boolean hasConfig = profile.hasConfig() || profile.hasOldConfig();

		View content = LayoutInflater.from(this).inflate(R.layout.sheet_app_actions, null);
		TextView title = content.findViewById(R.id.sheet_title);
		TextView subtitle = content.findViewById(R.id.sheet_subtitle);
		LinearLayout actions = content.findViewById(R.id.sheet_actions);
		title.setText(profile.getName());
		subtitle.setVisibility(View.GONE);

		BottomSheetDialog dialog = new BottomSheetDialog(this);
		if (hasConfig) {
			addSheetAction(actions, R.drawable.ic_check_circle, R.string.set_as_default, false, () -> {
				dialog.dismiss();
				preferences.edit().putString(PREF_DEFAULT_PROFILE, profile.getName()).apply();
				adapter.setDefault(profile);
			});
			addSheetAction(actions, R.drawable.ic_edit_custom, R.string.edit, false, () -> {
				dialog.dismiss();
				startActivity(new Intent(ACTION_EDIT_PROFILE, Uri.parse(profile.getName()),
						getApplicationContext(), ConfigActivity.class));
			});
		}
		addSheetAction(actions, R.drawable.ic_edit, R.string.action_context_rename, false, () -> {
			dialog.dismiss();
			EditNameDialog.newInstance(getString(R.string.enter_new_name), position, profile.getName())
					.show(getSupportFragmentManager(), "alert_rename_profile");
		});
		addSheetAction(actions, R.drawable.ic_delete, R.string.action_context_delete, true, () -> {
			dialog.dismiss();
			profile.delete();
			adapter.removeItem(position);
			updateEmpty(findViewById(R.id.empty_view));
		});
		dialog.setContentView(content);
		M3Sheet.apply(dialog);
		dialog.show();
	}

	private void addSheetAction(LinearLayout parent, int iconRes, int textRes, boolean error, Runnable action) {
		View row = LayoutInflater.from(this).inflate(R.layout.item_sheet_action, parent, false);
		ImageView icon = row.findViewById(R.id.action_icon);
		TextView text = row.findViewById(R.id.action_text);
		icon.setImageResource(iconRes);
		text.setText(textRes);
		if (error) {
			int color = androidx.core.content.ContextCompat.getColor(this, R.color.md_error);
			icon.setColorFilter(color);
			text.setTextColor(color);
		}
		row.setOnClickListener(v -> action.run());
		parent.addView(row);
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		getMenuInflater().inflate(R.menu.activity_profiles, menu);
		return super.onCreateOptionsMenu(menu);
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		int itemId = item.getItemId();
		if (itemId == android.R.id.home) {
			finish();
			return true;
		} else if (itemId == R.id.add) {
			EditNameDialog.newInstance(getString(R.string.enter_name), -1, null)
					.show(getSupportFragmentManager(), "alert_create_profile");
			return true;
		}
		return super.onOptionsItemSelected(item);
	}



	@Override
	public void onNameChanged(int id, String newName) {
		if (id == -1) {
			editProfileLauncher.launch(newName);
			return;
		}
		Profile profile = adapter.getItem(id);
		profile.renameTo(newName);
		adapter.notifyDataSetChanged();
		if (adapter.getDefault() == profile) {
			preferences.edit().putString(PREF_DEFAULT_PROFILE, newName).apply();
		}
	}

}
