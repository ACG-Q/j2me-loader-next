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

import static ru.playsoftware.j2meloader.util.Constants.KEY_CONFIG_PATH;
import static ru.playsoftware.j2meloader.util.Constants.PREF_DEFAULT_PROFILE;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.Collections;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.databinding.DialogLoadProfileBinding;
import ru.playsoftware.j2meloader.databinding.ItemChoiceRowBinding;

public class LoadProfileDialog extends DialogFragment {
	private ArrayList<Profile> profiles;
	private ChoiceAdapter adapter;
	private int selected = RecyclerView.NO_POSITION;

	DialogLoadProfileBinding binding;

	static LoadProfileDialog newInstance(String parent) {
		LoadProfileDialog fragment = new LoadProfileDialog();
		Bundle args = new Bundle();
		args.putString(KEY_CONFIG_PATH, parent);
		fragment.setArguments(args);
		return fragment;
	}

	@Override
	public void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		profiles = ProfilesManager.getProfiles();
		Collections.sort(profiles);
	}

	@NonNull
	@Override
	public Dialog onCreateDialog(Bundle savedInstanceState) {
		String configPath = requireArguments().getString(KEY_CONFIG_PATH);
		binding = DialogLoadProfileBinding.inflate(LayoutInflater.from(getContext()));
		adapter = new ChoiceAdapter();
		binding.list.setLayoutManager(new LinearLayoutManager(requireContext()));
		binding.list.setAdapter(adapter);
		MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireActivity());
		builder.setTitle(R.string.load_profile)
				.setView(binding.getRoot())
				.setPositiveButton(android.R.string.ok, (dialog, which) -> {
					try {
						final int pos = selected;
						final boolean configChecked = binding.cbConfig.isChecked();
						final boolean vkChecked = binding.cbKeyboard.isChecked();
						if (pos == RecyclerView.NO_POSITION) {
							Toast.makeText(requireActivity(), R.string.error, Toast.LENGTH_SHORT).show();
							return;
						}
						ProfilesManager.load(profiles.get(pos), configPath,
								configChecked, vkChecked);
						((ConfigActivity) requireActivity()).loadParams(true);
					} catch (Exception e) {
						e.printStackTrace();
						Toast.makeText(requireActivity(), R.string.error, Toast.LENGTH_SHORT).show();
					}
				})
				.setNegativeButton(android.R.string.cancel, null);
		final String def = PreferenceManager.getDefaultSharedPreferences(requireContext())
				.getString(PREF_DEFAULT_PROFILE, null);

		if (def != null) {
			for (int i = 0, size = profiles.size(); i < size; i++) {
				Profile profile = profiles.get(i);
				if (profile.getName().equals(def)) {
					selected = i;
					adapter.notifyDataSetChanged();
					updateChecks(profile);
					break;
				}
			}
		}
		return builder.create();
	}

	private void selectProfile(int pos) {
		selected = pos;
		adapter.notifyDataSetChanged();
		updateChecks(profiles.get(pos));
	}

	private void updateChecks(Profile profile) {
		final boolean hasConfig = profile.hasConfig() || profile.hasOldConfig();
		final boolean hasVk = profile.hasKeyLayout();
		binding.cbConfig.setEnabled(hasConfig && hasVk);
		binding.cbConfig.setChecked(hasConfig);
		binding.cbKeyboard.setEnabled(hasVk && hasConfig);
		binding.cbKeyboard.setChecked(hasVk);
	}

	private class ChoiceAdapter extends RecyclerView.Adapter<ChoiceAdapter.ViewHolder> {
		@NonNull
		@Override
		public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			ItemChoiceRowBinding item = ItemChoiceRowBinding.inflate(
					LayoutInflater.from(parent.getContext()), parent, false);
			return new ViewHolder(item);
		}

		@Override
		public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
			holder.text.setText(profiles.get(position).getName());
			holder.button.setChecked(position == selected);
			holder.itemView.setOnClickListener(v -> selectProfile(holder.getBindingAdapterPosition()));
		}

		@Override
		public int getItemCount() {
			return profiles.size();
		}

		class ViewHolder extends RecyclerView.ViewHolder {
			final TextView text;
			final com.google.android.material.radiobutton.MaterialRadioButton button;

			ViewHolder(ItemChoiceRowBinding binding) {
				super(binding.getRoot());
				text = binding.choiceText;
				button = binding.choiceButton;
			}
		}
	}

	@Override
	public void onDestroyView() {
		super.onDestroyView();
		binding = null;
	}
}
