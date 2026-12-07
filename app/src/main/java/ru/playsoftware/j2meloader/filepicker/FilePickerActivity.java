package ru.playsoftware.j2meloader.filepicker;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.Editable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.util.StorageDirs;

/**
 * 自建的 M3 文件/目录选择器，用来替掉 com.github.nikita36078:filepicker。
 * <p>
 * 换掉那个库的原因：它只判断 WRITE_EXTERNAL_STORAGE，Android 11+ 上这个权限永远拿不到，
 * 于是即便给了「所有文件访问」也照样弹一句英文 “Permisson to access filesystem denied”；
 * 而且它的界面是 AppCompat 老样式，跟 M3 主题、配色主题都接不上。
 */
public class FilePickerActivity extends BaseActivity {

	public static final String EXTRA_MODE = "picker_mode";
	public static final String EXTRA_START_PATH = "picker_start";
	public static final String EXTRA_MULTI = "picker_multi";
	/** 返回：选中的文件 / 目录的绝对路径 */
	public static final String EXTRA_PATHS = "picker_paths";

	public static final int MODE_DIR = 1;
	public static final int MODE_FILE = 2;

	private static final List<String> EXT_LIST = Arrays.asList(".jad", ".jar", ".kjx");

	private final List<File> items = new ArrayList<>();
	private final Set<File> selected = new LinkedHashSet<>();

	private int mode = MODE_FILE;
	private boolean multi = true;
	private File current;
	private File root;

	/** 读不到目录时的提示区（低版本没授权、或分区存储挡住） */
	private LinearLayout deniedBox;
	private TextView deniedText;
	private MaterialButton deniedAction;

	/** 请求写外部存储的请求码，只对 Android 6.0–9.0 有意义 */
	private static final int REQ_WRITE_STORAGE = 1;
	/** 分区存储机型改走系统的 SAF 选择器 */
	private static final int REQ_SAF_TREE = 2;

	private TextView pathView;
	private TextView emptyView;
	private MaterialButton confirmButton;
	private MaterialButton newDirButton;
	private PickerAdapter adapter;

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_file_picker);
		setupToolbar();

		mode = getIntent().getIntExtra(EXTRA_MODE, MODE_FILE);
		multi = getIntent().getBooleanExtra(EXTRA_MULTI, true);
		setTitle(mode == MODE_DIR ? R.string.file_picker_title_dir
				: R.string.file_picker_title_file);

		boolean isDir = mode == MODE_DIR;
		pathView = findViewById(R.id.picker_path);
		emptyView = findViewById(R.id.picker_empty);
		confirmButton = findViewById(R.id.picker_confirm);
		newDirButton = findViewById(R.id.picker_new_dir);
		newDirButton.setVisibility(isDir ? View.VISIBLE : View.GONE);
		confirmButton.setText(isDir ? R.string.file_picker_confirm_dir
				: R.string.file_picker_confirm);

		RecyclerView list = findViewById(R.id.picker_list);
		list.setLayoutManager(new LinearLayoutManager(this));
		adapter = new PickerAdapter();
		list.setAdapter(adapter);

		deniedBox = findViewById(R.id.picker_denied);
		deniedText = findViewById(R.id.picker_denied_text);
		deniedAction = findViewById(R.id.picker_denied_action);

		pathView.setOnClickListener(v -> goUp());
		newDirButton.setOnClickListener(v -> showNewDirDialog());
		confirmButton.setOnClickListener(v -> finishWithResult());

		if (canBrowseWithFiles()) {
			startBrowsing();
		} else {
			askForAccess();
		}
	}

	private void startBrowsing() {
		deniedBox.setVisibility(View.GONE);
		File start = startDir();
		root = storageRoot(start);
		goToDir(start);
	}

	/**
	 * 各版本判断“能不能直接用 File 浏览公共存储”：
	 * 5.0–9.0：有 WRITE_EXTERNAL_STORAGE 就行（6.0 起要运行时授予）；
	 * 10（Q）：targetSdk 36 已进分区存储，只能靠系统 SAF 选择器；
	 * 11+：看有没有“所有文件访问”。
	 */
	private boolean canBrowseWithFiles() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			return Environment.isExternalStorageManager();
		}
		if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
			return false;
		}
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
			// 6.0 以前是安装时授权，装上就是有的
			return true;
		}
		return ContextCompat.checkSelfPermission(this,
				Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
	}

	/** 按版本走不同的获取方式，拿不到就换成能看懂的中文提示 */
	private void askForAccess() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			showDenied(R.string.file_picker_need_all_files,
					R.string.go_settings, () -> {
						Intent intent = new Intent(
								android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
								Uri.parse("package:" + getPackageName()));
						try {
							startActivity(intent);
						} catch (Exception e) {
							startActivity(new Intent(
									android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
						}
					});
			return;
		}
		if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
			// Android 10 没有“所有文件访问”，只能用系统自带的 SAF 目录选择
			launchSafTree();
			return;
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
			if (ContextCompat.checkSelfPermission(this,
					Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
				requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
						REQ_WRITE_STORAGE);
				return;
			}
		}
		showDenied(R.string.file_picker_need_storage, R.string.go_settings,
				() -> openAppSettings());
	}

	@Override
	public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
										   @NonNull int[] grantResults) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults);
		if (requestCode != REQ_WRITE_STORAGE) {
			return;
		}
		if (grantResults.length > 0
				&& grantResults[0] == PackageManager.PERMISSION_GRANTED) {
			startBrowsing();
		} else {
			showDenied(R.string.file_picker_need_storage, R.string.go_settings,
					() -> openAppSettings());
		}
	}

	private void openAppSettings() {
		Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
				Uri.parse("package:" + getPackageName()));
		try {
			startActivity(intent);
		} catch (ActivityNotFoundException ignored) {
			showDenied(R.string.file_picker_need_storage, 0, null);
		}
	}

	/** Android 10 走 SAF：系统目录选择器，选完把 tree Uri 还原成真实路径 */
	private void launchSafTree() {
		Intent intent = new Intent(mode == MODE_DIR
				? Intent.ACTION_OPEN_DOCUMENT_TREE
				: Intent.ACTION_OPEN_DOCUMENT);
		intent.addCategory(Intent.CATEGORY_OPENABLE);
		intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
		if (mode == MODE_FILE) {
			intent.setType("*/*");
		}
		try {
			startActivityForResult(intent, REQ_SAF_TREE);
		} catch (ActivityNotFoundException e) {
			showDenied(R.string.file_picker_need_storage, 0, null);
		}
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
		super.onActivityResult(requestCode, resultCode, data);
		if (requestCode != REQ_SAF_TREE) {
			return;
		}
		if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
			finish();
			return;
		}
		String path = pathFromTreeUri(data.getData());
		if (path == null) {
			showDenied(R.string.file_picker_saf_unresolved, 0, null);
			return;
		}
		ArrayList<String> paths = new ArrayList<>();
		paths.add(path);
		Intent out = new Intent();
		out.putStringArrayListExtra(EXTRA_PATHS, paths);
		setResult(Activity.RESULT_OK, out);
		finish();
	}

	/**
	 * 把 SAF 返回的 Uri 还原成 /storage/emulated/0/... 这样的真实路径。
	 * 只处理主存储（primary），其它卷（SD 卡）尽力映射，失败就返回 null。
	 */
	@Nullable
	private String pathFromTreeUri(@Nullable Uri uri) {
		if (uri == null) {
			return null;
		}
		String docId = null;
		try {
			docId = android.provider.DocumentsContract.getTreeDocumentId(uri);
		} catch (IllegalArgumentException ignored) {
			// 不是 tree Uri，退回单文件解析
		}
		if (docId == null) {
			try {
				docId = android.provider.DocumentsContract.getDocumentId(uri);
			} catch (IllegalArgumentException e) {
				return null;
			}
		}
		if (docId == null) {
			return null;
		}
		int colon = docId.indexOf(':');
		if (colon < 0) {
			return null;
		}
		String volume = docId.substring(0, colon);
		String rest = docId.substring(colon + 1);
		File base = "primary".equalsIgnoreCase(volume)
				? Environment.getExternalStorageDirectory()
				: new File("/storage/" + volume);
		File target = rest.isEmpty() ? base : new File(base, rest);
		return target.getAbsolutePath();
	}

	/** 提示区：一句话 + 一个按钮，替代老库那句看不懂的英文 */
	private void showDenied(int textRes, int actionRes, @Nullable Runnable action) {
		deniedBox.setVisibility(View.VISIBLE);
		deniedText.setText(textRes);
		if (actionRes == 0 || action == null) {
			deniedAction.setVisibility(View.GONE);
		} else {
			deniedAction.setVisibility(View.VISIBLE);
			deniedAction.setText(actionRes);
			deniedAction.setOnClickListener(v -> action.run());
		}
	}

	@Override
	protected void onResume() {
		super.onResume();
		// 从系统授权页回来（或 Android 10 从 SAF 回来）要重新判断一次
		if (deniedBox != null && deniedBox.getVisibility() == View.VISIBLE
				&& canBrowseWithFiles()) {
			startBrowsing();
		}
	}

	/** 起始目录：入参路径 → 工作目录 → 外部私有目录，必须存在且可读 */
	private File startDir() {
		String path = getIntent().getStringExtra(EXTRA_START_PATH);
		if (path != null) {
			File f = new File(path);
			if (f.isDirectory() && f.canRead()) {
				return f;
			}
		}
		File fallback = StorageDirs.external(this);
		return fallback.isDirectory() ? fallback : Environment.getExternalStorageDirectory();
	}

	/** 上界：公共存储根，避免一路翻到 /system、/data 里去 */
	private File storageRoot(File start) {
		File external = Environment.getExternalStorageDirectory();
		String sp = start.getAbsolutePath();
		if (sp.startsWith(external.getAbsolutePath())) {
			return external;
		}
		return start;
	}

	private void goToDir(File dir) {
		current = dir;
		selected.clear();
		items.clear();
		File[] children = dir.listFiles();
		if (children != null) {
			for (File child : children) {
				if (child.getName().startsWith(".")) {
					continue;
				}
				if (child.isDirectory()) {
					items.add(child);
				} else if (mode == MODE_FILE && isPickable(child)) {
					items.add(child);
				}
			}
		}
		Collections.sort(items, FILE_ORDER);
		pathView.setText(dir.getAbsolutePath());
		emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
		adapter.notifyDataSetChanged();
		updateConfirm();
	}

	/** 返回上一级，到存储根就停住 */
	private void goUp() {
		File parent = current == null ? null : current.getParentFile();
		if (parent == null || (!current.equals(root)
				&& !current.getAbsolutePath().startsWith(root.getAbsolutePath()))) {
			return;
		}
		if (current.equals(root)) {
			return;
		}
		goToDir(parent);
	}

	private static boolean isPickable(File file) {
		String name = file.getName();
		int dot = name.lastIndexOf('.');
		if (dot < 0) {
			return false;
		}
		return EXT_LIST.contains(name.substring(dot).toLowerCase());
	}

	private void toggle(File file) {
		if (selected.contains(file)) {
			selected.remove(file);
		} else {
			if (!multi) {
				selected.clear();
			}
			selected.add(file);
		}
		adapter.notifyDataSetChanged();
		updateConfirm();
	}

	private void updateConfirm() {
		if (mode == MODE_DIR) {
			confirmButton.setEnabled(current != null);
			return;
		}
		int count = selected.size();
		confirmButton.setEnabled(count > 0);
		confirmButton.setText(count > 1
				? getString(R.string.file_picker_confirm_count, count)
				: getString(R.string.file_picker_confirm));
	}

	private void finishWithResult() {
		ArrayList<String> paths = new ArrayList<>();
		if (mode == MODE_DIR) {
			if (current == null) {
				return;
			}
			paths.add(current.getAbsolutePath());
		} else {
			for (File file : selected) {
				paths.add(file.getAbsolutePath());
			}
		}
		if (paths.isEmpty()) {
			return;
		}
		Intent data = new Intent();
		data.putStringArrayListExtra(EXTRA_PATHS, paths);
		setResult(Activity.RESULT_OK, data);
		finish();
	}

	private void showNewDirDialog() {
		EditText input = new EditText(this);
		input.setHint(R.string.file_picker_new_dir_hint);
		int pad = (int) (20 * getResources().getDisplayMetrics().density);
		LinearLayout wrap = new LinearLayout(this);
		wrap.setPadding(pad, pad / 2, pad, 0);
		wrap.addView(input, new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
		new MaterialAlertDialogBuilder(this)
				.setTitle(R.string.file_picker_new_dir)
				.setView(wrap)
				.setNegativeButton(android.R.string.cancel, null)
				.setPositiveButton(android.R.string.ok, (d, w) -> {
					Editable text = input.getText();
					String name = text == null ? "" : text.toString().trim();
					if (name.isEmpty() || current == null) {
						return;
					}
					File dir = new File(current, name);
					if (dir.exists() || !dir.mkdirs()) {
						Toast.makeText(this, getString(R.string.file_picker_new_dir_failed, name),
								Toast.LENGTH_SHORT).show();
						return;
					}
					goToDir(current);
				})
				.show();
	}

	/** 目录在前、文件在后，同类按名字排，跟系统文件管理器一致 */
	private static final Comparator<File> FILE_ORDER = (a, b) -> {
		boolean da = a.isDirectory();
		boolean db = b.isDirectory();
		if (da != db) {
			return da ? -1 : 1;
		}
		return a.getName().compareToIgnoreCase(b.getName());
	};

	private class PickerAdapter extends RecyclerView.Adapter<PickerAdapter.Row> {

		@NonNull
		@Override
		public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			View view = LayoutInflater.from(parent.getContext())
					.inflate(R.layout.item_file_picker, parent, false);
			return new Row(view);
		}

		@Override
		public void onBindViewHolder(@NonNull Row holder, int position) {
			File file = items.get(position);
			boolean dir = file.isDirectory();
			holder.name.setText(file.getName());
			holder.icon.setImageResource(dir ? R.drawable.ic_folder : R.drawable.ic_file);
			holder.chevron.setVisibility(dir ? View.VISIBLE : View.GONE);
			holder.check.setVisibility(dir ? View.GONE : View.VISIBLE);
			holder.check.setChecked(!dir && selected.contains(file));
			holder.desc.setVisibility(View.GONE);
			holder.itemView.setOnClickListener(v -> {
				if (dir) {
					goToDir(file);
				} else {
					toggle(file);
				}
			});
		}

		@Override
		public int getItemCount() {
			return items.size();
		}

		class Row extends RecyclerView.ViewHolder {
			final ImageView icon;
			final TextView name;
			final TextView desc;
			final MaterialCheckBox check;
			final ImageView chevron;

			Row(@NonNull View itemView) {
				super(itemView);
				icon = itemView.findViewById(R.id.row_icon);
				name = itemView.findViewById(R.id.row_name);
				desc = itemView.findViewById(R.id.row_desc);
				check = itemView.findViewById(R.id.row_check);
				chevron = itemView.findViewById(R.id.row_chevron);
			}
		}
	}
}
