package ru.playsoftware.j2meloader.online;

import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.io.File;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.base.BaseActivity;
import ru.playsoftware.j2meloader.util.ToolbarTint;

/**
 * 源脚本编辑器：整页就是一块 JS 代码。
 *
 * id / 名称 / base 不再手填，保存时从脚本里的 source.id / source.name / source.base 取，
 * 白名单域名取 base 的 host；保存前会用 Rhino 真跑一遍，编译不过或没实现 search 就报错。
 */
public class SourceEditActivity extends BaseActivity {

	public static final String EXTRA_ID = "source_id";

	private static final int CALL_TIMEOUT_MS = 25000;

	private final ExecutorService bg = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "source-edit");
		t.setDaemon(true);
		return t;
	});

	private EditText editor;
	private CircularProgressIndicator progress;
	private MaterialToolbar toolbar;

	private String editingId;

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_source_edit);

		toolbar = findViewById(R.id.toolbar);
		toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
		toolbar.setNavigationOnClickListener(v -> finish());
		// 菜单已在 activity_source_edit.xml 里通过 app:menu 声明，这里只接管点击，避免重复 inflate
		toolbar.setOnMenuItemClickListener(this::onMenuItem);
		ToolbarTint.apply(toolbar);

		editor = findViewById(R.id.script_input);
		progress = findViewById(R.id.progress);

		editingId = getIntent().getStringExtra(EXTRA_ID);
		if (editingId == null) {
			toolbar.setTitle(R.string.online_source_new);
			editor.setText(TEMPLATE);
		} else {
			toolbar.setTitle(R.string.online_source_edit);
			load(editingId);
		}
	}

	private boolean onMenuItem(@NonNull MenuItem item) {
		if (item.getItemId() == R.id.action_save) {
			save();
			return true;
		}
		if (item.getItemId() == R.id.action_test) {
			testRun();
			return true;
		}
		if (item.getItemId() == R.id.action_logs) {
			android.content.Intent intent = new android.content.Intent(this, SourceLogActivity.class);
			if (editingId != null) {
				intent.putExtra(SourceLogActivity.EXTRA_ID, editingId);
			}
			startActivity(intent);
			return true;
		}
		if (item.getItemId() == R.id.action_revert) {
			if (editingId != null) {
				load(editingId);
			} else {
				editor.setText(TEMPLATE);
			}
			return true;
		}
		return false;
	}

	private void load(String id) {
		progress.setVisibility(android.view.View.VISIBLE);
		bg.execute(() -> {
			try {
				Sources.Config config = null;
				for (SourceStore.Entry entry : SourceStore.list(this)) {
					if (id.equals(entry.config.id)) {
						config = entry.config;
						break;
					}
				}
				if (config == null) {
					throw new java.io.IOException("找不到源 " + id);
				}
				String script = SourceStore.readScript(this, config);
				final String body = script;
				runOnUiThread(() -> {
					progress.setVisibility(android.view.View.GONE);
					editor.setText(body);
				});
			} catch (Exception e) {
				runOnUiThread(() -> {
					progress.setVisibility(android.view.View.GONE);
					toast(getString(R.string.online_source_load_failed,
							String.valueOf(e.getMessage())));
				});
			}
		});
	}

	private void save() {
		String script = editor.getText() == null ? "" : editor.getText().toString();
		if (TextUtils.isEmpty(script.trim())) {
			toast(R.string.online_source_error_script);
			return;
		}
		progress.setVisibility(android.view.View.VISIBLE);
		bg.execute(() -> {
			SourceEngine engine = null;
			try {
				// 先落到临时文件，校验通过再正式保存，避免把坏脚本写进当前源
				File tmp = new File(getCacheDir(), "source-edit.js");
				try (java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
					out.write(script.getBytes(java.nio.charset.StandardCharsets.UTF_8));
				}
				engine = SourceEngine.open(tmp, Collections.emptySet(), CALL_TIMEOUT_MS,
						getApplicationContext(), editingId != null ? editingId : "example");
				String base = engine.sourceBase();
				String id = editingId != null ? editingId : engine.sourceId();
				String name = engine.sourceName();
				if (TextUtils.isEmpty(base)) {
					throw new java.io.IOException("脚本里 source.base 不能为空");
				}
				if (TextUtils.isEmpty(id)) {
					throw new java.io.IOException("脚本里 source.id 不能为空");
				}
				if (!id.matches("[a-zA-Z0-9_-]{1,32}")) {
					throw new java.io.IOException("source.id 只能用字母、数字、下划线或短横线");
				}
				Sources.Config config = new Sources.Config();
				config.id = id;
				config.name = TextUtils.isEmpty(name) ? id : name;
				config.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
				String host = Uri.parse(config.base).getHost();
				config.hosts = new String[]{host == null ? config.base : host};
				config.script = id + ".js";

				SourceStore.save(this, config, script);
				if (editingId == null) {
					SourceStore.setActive(this, id);
				}
				// 保存后再开一次，确认能从仓库文件正常加载
				File saved = SourceStore.scriptFile(this, config);
				SourceEngine verify = SourceEngine.open(saved,
						new java.util.HashSet<>(java.util.Arrays.asList(config.hosts)), CALL_TIMEOUT_MS,
						getApplicationContext(), id);
				verify.close();
				runOnUiThread(() -> {
					progress.setVisibility(android.view.View.GONE);
					toast(getString(R.string.online_source_saved_as, config.name));
					finish();
				});
			} catch (Exception e) {
				String reason = String.valueOf(e.getMessage());
				runOnUiThread(() -> {
					progress.setVisibility(android.view.View.GONE);
					toast(getString(R.string.online_source_check_failed, reason));
				});
			} finally {
				if (engine != null) {
					engine.close();
				}
			}
		});
	}

	/**
	 * 试跑：把编辑框里的脚本在后台跑一次 search("", 1, 24, null)，
	 * 直接弹出 total、前几条标题与 jar 地址，或失败原因；请求同时会写进日志页。
	 */
	private void testRun() {
		final String script = editor.getText().toString();
		if (TextUtils.isEmpty(script.trim())) {
			toast(getString(R.string.online_source_test_empty));
			return;
		}
		final String host = firstHost(script);
		if (host == null) {
			toast(getString(R.string.online_source_test_no_host));
			return;
		}
		progress.setVisibility(android.view.View.VISIBLE);
		bg.execute(() -> {
			File tmp = new File(getCacheDir(), "source-test-" + System.currentTimeMillis() + ".js");
			SourceEngine engine = null;
			String message;
			try {
				try (java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
					out.write(script.getBytes(java.nio.charset.StandardCharsets.UTF_8));
				}
				engine = SourceEngine.open(tmp, Collections.singleton(host), CALL_TIMEOUT_MS,
						getApplicationContext(), editingId);
				SearchResult result = engine.search("", 1, 24, null);
				int count = result.items == null ? 0 : result.items.size();
				StringBuilder sb = new StringBuilder();
				sb.append(getString(R.string.online_source_test_ok, result.total, count));
				for (int i = 0; i < count && i < 5; i++) {
					OnlineGame game = result.items.get(i);
					sb.append("\n\n").append(i + 1).append(". ")
							.append(game.title == null ? "" : game.title)
							.append("  (").append(game.id).append(')')
							.append("\nvendor=").append(game.vendor)
							.append(" version=").append(game.version)
							.append("\njar=").append(game.jarUrl);
				}
				message = sb.toString();
			} catch (Exception e) {
				message = getString(R.string.online_source_test_failed,
						String.valueOf(e.getMessage()));
			} finally {
				if (engine != null) {
					engine.close();
				}
				//noinspection ResultOfMethodCallIgnored
				tmp.delete();
			}
			final String text = message;
			runOnUiThread(() -> {
				progress.setVisibility(android.view.View.GONE);
				if (isFinishing()) {
					return;
				}
				new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
						.setTitle(R.string.online_source_test_title)
						.setMessage(text)
						.setPositiveButton(android.R.string.ok, null)
						.setNeutralButton(R.string.online_source_test_logs, (d, w) -> {
							android.content.Intent intent = new android.content.Intent(
									this, SourceLogActivity.class);
							if (editingId != null) {
								intent.putExtra(SourceLogActivity.EXTRA_ID, editingId);
							}
							startActivity(intent);
						})
						.show();
			});
		});
	}

	/** 从脚本里挑出第一个 http(s) 地址，当作试跑的域名白名单 */
	private static String firstHost(String script) {
		java.util.regex.Matcher matcher = java.util.regex.Pattern
				.compile("https?://[^\\s\"'<>]+").matcher(script);
		while (matcher.find()) {
			try {
				String host = Uri.parse(matcher.group()).getHost();
				if (host != null && !host.isEmpty()) {
					return host;
				}
			} catch (Exception ignored) {
			}
		}
		return null;
	}

	private void toast(String text) {
		Toast.makeText(this, text, Toast.LENGTH_LONG).show();
	}

	private void toast(int res) {
		Toast.makeText(this, res, Toast.LENGTH_SHORT).show();
	}

	@Override
	protected void onDestroy() {
		bg.shutdownNow();
		super.onDestroy();
	}

	private static final String TEMPLATE = "/*\n"
			+ " * 源脚本模板：必须实现 search(keyword, page, pageSize, category)\n"
			+ " * 可选 categories(parent) 返回 [{path,name,count,hasChildren}]\n"
			+ " * 网络只能用 host.net(url)，返回响应体字符串；host.log(msg) 打日志。\n"
			+ " * id / name / base 会在保存时被读取，用来生成源配置。\n"
			+ " * 只支持 ES5.1：不要用箭头函数、模板字符串、let/const、async。\n"
			+ " */\n"
			+ "var BASE = \"https://example.com\";\n"
			+ "\n"
			+ "function abs(path) {\n"
			+ "\tif (!path) return null;\n"
			+ "\tif (path.indexOf(\"http\") === 0) return path;\n"
			+ "\treturn BASE + (path.charAt(0) === \"/\" ? path : \"/\" + path);\n"
			+ "}\n"
			+ "\n"
			+ "var source = {\n"
			+ "\tid: \"example\",\n"
			+ "\tname: \"example.com\",\n"
			+ "\tbase: BASE,\n"
			+ "\n"
			+ "\tcategories: function (parent) {\n"
			+ "\t\treturn [];\n"
			+ "\t},\n"
			+ "\n"
			+ "\tsearch: function (keyword, page, pageSize, category) {\n"
			+ "\t\tvar url = BASE + \"/api/games?page=\" + page + \"&pageSize=\" + pageSize;\n"
			+ "\t\tif (category) url += \"&category=\" + encodeURIComponent(category);\n"
			+ "\t\tif (keyword) url += \"&keyword=\" + encodeURIComponent(keyword);\n"
			+ "\t\tvar res = JSON.parse(host.net(url));\n"
			+ "\t\tvar items = [];\n"
			+ "\t\tvar list = res.games || [];\n"
			+ "\t\tfor (var i = 0; i < list.length; i++) {\n"
			+ "\t\t\tvar g = list[i];\n"
			+ "\t\t\titems.push({\n"
			+ "\t\t\t\tid: String(g.id), title: g.name, vendor: g.vendor, version: g.version,\n"
			+ "\t\t\t\tmainClass: g.mainClass, icon: abs(g.iconUrl), jar: abs(g.jarUrl),\n"
			+ "\t\t\t\trawPath: g.fileName || \"\"\n"
			+ "\t\t\t});\n"
			+ "\t\t}\n"
			+ "\t\treturn { total: res.total || items.length, page: page, pageSize: pageSize, items: items };\n"
			+ "\t}\n"
			+ "};\n";
}
