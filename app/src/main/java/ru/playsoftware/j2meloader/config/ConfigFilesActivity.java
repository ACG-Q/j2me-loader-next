/*
 * Copyright 2026 Nikita Shakarun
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

import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import com.google.android.material.button.MaterialButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.reactivex.Completable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.schedulers.Schedulers;
import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.databinding.ActivityConfigFilesBinding;
import ru.playsoftware.j2meloader.databinding.ItemConfigFileBinding;
import ru.playsoftware.j2meloader.util.FileUtils;
import ru.playsoftware.j2meloader.util.SAFFileResultContract;

public class ConfigFilesActivity extends BaseActivity {
	protected enum FileType {
		SHADERS,
		SOUNDBANKS,
	}

	public static final String EXTRA_TYPE = "type";
	private static final String TAG = ConfigFilesActivity.class.getSimpleName();

	private final ActivityResultLauncher<String> addFileLauncher =
			registerForActivityResult(new SAFFileResultContract(), this::onFilesPicked);

	private ActivityConfigFilesBinding binding;
	private File dir;
	private FileAdapter adapter;
	private FileType type;
	private final CompositeDisposable disposables = new CompositeDisposable();

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		type = (FileType) getIntent().getSerializableExtra(EXTRA_TYPE);
		if (type == null) {
			finish();
			return;
		}
		String path;
		if (type == FileType.SHADERS) {
			setTitle(R.string.shaders);
			path = Config.getShadersDir();
		} else {
			setTitle(R.string.soundbanks);
			path = Config.getSoundbanksDir();
		}

		dir = new File(path);
		if (!dir.isDirectory() && !dir.mkdirs()) {
			Toast.makeText(this, R.string.error, Toast.LENGTH_SHORT).show();
			finish();
			return;
		}

		binding = ActivityConfigFilesBinding.inflate(getLayoutInflater());
		setContentView(binding.getRoot());
		setupToolbar(binding.toolbar);

		adapter = new FileAdapter();
		binding.fileList.setLayoutManager(new LinearLayoutManager(this));
		binding.fileList.setAdapter(adapter);
		binding.addFile.setOnClickListener(v -> openFilePicker());
		loadFiles();
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		MenuInflater inflater = getMenuInflater();
		inflater.inflate(R.menu.config_files, menu);
		return super.onCreateOptionsMenu(menu);
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		} else if (item.getItemId() == R.id.action_help) {
			showHelp();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	@Override
	protected void onDestroy() {
		disposables.clear();
		super.onDestroy();
	}

	private void showHelp() {
		int helpMessage = type == FileType.SHADERS ? R.string.config_files_shader_help :
				R.string.config_files_soundbank_help;
		new MaterialAlertDialogBuilder(this)
				.setTitle(R.string.help)
				.setMessage(helpMessage)
				.show();
	}

	private void openFilePicker() {
		try {
			addFileLauncher.launch("");
		} catch (Exception e) {
			Toast.makeText(this, R.string.error_no_picker, Toast.LENGTH_SHORT).show();
			Log.e(TAG, "Can't open file picker", e);
		}
	}

	private void onFilesPicked(@Nullable List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			return;
		}
		setResult(RESULT_OK);
		binding.addFile.setEnabled(false);
		disposables.add(Completable.fromCallable(() -> {
					for (Uri uri : uris) {
						String name = FileUtils.getDisplayName(this, uri);
						File dest = getUniqueFile(name);
						FileUtils.copyFileFromUri(this, uri, dest);
					}
					return true;
				})
				.subscribeOn(Schedulers.io())
				.observeOn(AndroidSchedulers.mainThread())
				.subscribe(() -> {
					binding.addFile.setEnabled(true);
					setResult(RESULT_OK);
					loadFiles();
				}, throwable -> {
					binding.addFile.setEnabled(true);
					Log.e(TAG, "Failed to add files", throwable);
					Toast.makeText(ConfigFilesActivity.this, R.string.error,
							Toast.LENGTH_SHORT).show();
				}));
	}

	private File getUniqueFile(String name) {
		File file = new File(dir, name);
		if (!file.exists()) {
			return file;
		}
		int dot = name.lastIndexOf('.');
		String base = dot > 0 ? name.substring(0, dot) : name;
		String extension = dot > 0 ? name.substring(dot) : "";
		for (int i = 1; ; i++) {
			file = new File(dir, base + " (" + i + ")" + extension);
			if (!file.exists()) {
				return file;
			}
		}
	}

	private void loadFiles() {
		File[] files = dir.listFiles(File::isFile);
		List<File> list = new ArrayList<>();
		if (files != null) {
			Collections.addAll(list, files);
		}
		Collections.sort(list);
		adapter.setFiles(list);
	}

	private void confirmDelete(File file) {
		if (file == null) {
			return;
		}
		new MaterialAlertDialogBuilder(this)
				.setTitle(R.string.delete_file_title)
				.setMessage(getString(R.string.delete_file_message, file.getName()))
				.setPositiveButton(R.string.action_context_delete, (dialog, which) -> {
					if (file.delete()) {
						setResult(RESULT_OK);
						loadFiles();
					} else {
						Toast.makeText(this, getString(R.string.error_delete_file, file.getName()),
								Toast.LENGTH_SHORT).show();
					}
				})
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	private class FileAdapter extends RecyclerView.Adapter<FileAdapter.ViewHolder> {
		private final List<File> files = new ArrayList<>();

		void setFiles(List<File> newFiles) {
			files.clear();
			files.addAll(newFiles);
			notifyDataSetChanged();
			binding.empty.setVisibility(files.isEmpty() ? View.VISIBLE : View.GONE);
		}

		@NonNull
		@Override
		public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			ItemConfigFileBinding item = ItemConfigFileBinding.inflate(getLayoutInflater(), parent, false);
			return new ViewHolder(item);
		}

		@Override
		public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
			File file = files.get(position);
			holder.name.setText(file.getName());
			holder.delete.setOnClickListener(v -> confirmDelete(file));
		}

		@Override
		public int getItemCount() {
			return files.size();
		}

		class ViewHolder extends RecyclerView.ViewHolder {
			final TextView name;
			final MaterialButton delete;

			ViewHolder(ItemConfigFileBinding binding) {
				super(binding.getRoot());
				name = binding.fileName;
				delete = binding.deleteFile;
			}
		}
	}
}
