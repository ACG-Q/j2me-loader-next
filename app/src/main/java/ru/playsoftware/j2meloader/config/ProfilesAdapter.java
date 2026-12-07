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

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;

import ru.playsoftware.j2meloader.R;

public class ProfilesAdapter extends RecyclerView.Adapter<ProfilesAdapter.ViewHolder> {
	private final ArrayList<Profile> list;
	private final LayoutInflater layoutInflater;
	private Profile def;
	private final OnProfileSelected listener;

	interface OnProfileSelected {
		void onProfileSelected(int position, View anchor);
	}

	ProfilesAdapter(LayoutInflater layoutInflater, ArrayList<Profile> list, OnProfileSelected listener) {
		if (list != null) {
			this.list = list;
			Collections.sort(list);
		} else {
			this.list = new ArrayList<>();
		}
		this.layoutInflater = layoutInflater;
		this.listener = listener;
	}

	@NonNull
	@Override
	public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		View view = layoutInflater.inflate(R.layout.list_row_profile, parent, false);
		return new ViewHolder(view);
	}

	@Override
	public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
		Profile profile = list.get(position);
		String name = profile.getName();
		if (profile == def) {
			name = holder.itemView.getResources().getString(R.string.default_label, name);
		}
		holder.name.setText(name);
		View.OnClickListener open = v ->
				listener.onProfileSelected(holder.getBindingAdapterPosition(), holder.itemView);
		holder.itemView.setOnClickListener(open);
		holder.more.setOnClickListener(open);
	}

	@Override
	public int getItemCount() {
		return list.size();
	}

	public Profile getItem(int position) {
		return list.get(position);
	}

	void removeItem(int position) {
		list.remove(position);
		notifyItemRemoved(position);
		notifyItemRangeChanged(position, list.size() - position);
	}

	public void setDefault(Profile profile) {
		def = profile;
		notifyDataSetChanged();
	}

	void addItem(Profile profile) {
		if (!list.contains(profile)) {
			list.add(profile);
			Collections.sort(list);
			notifyDataSetChanged();
		}
	}

	public Profile getDefault() {
		return def;
	}

	static class ViewHolder extends RecyclerView.ViewHolder {
		final TextView name;
		final View more;

		ViewHolder(@NonNull View itemView) {
			super(itemView);
			name = itemView.findViewById(R.id.profile_name);
			more = itemView.findViewById(R.id.profile_more);
		}
	}
}
