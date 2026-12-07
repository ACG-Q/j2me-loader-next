package ru.playsoftware.j2meloader.cheat;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.textview.MaterialTextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.util.M3Sheet;

/**
 * 游戏里的浮层作弊面板。
 * <p>
 * 「检索」板块：
 * <ul>
 * <li>观察 —— 面板收起，玩 3 秒，只列这期间变了的数值字段；</li>
 * <li>搜索 —— 输入游戏里看到的值，第 1 轮列出所有等值字段，之后每轮只留“变过”的候选，
 * 两三轮回合就能缩到个位数。</li>
 * </ul>
 * 「使用」板块：收藏项，点数值直接改。
 * <p>
 * 不暂停游戏：采样两次即可判定“值有没有变”，比往字节码里插帧点稳得多。
 */
public final class CheatPanel {

	private static final int MODE_SEARCH = 0;
	private static final int MODE_USE = 1;

	/** 搜索的数值类型：自动按数值比较，也可以只看整型 / 浮点 / 文本 */
	private static final int TYPE_AUTO = 0;
	private static final int TYPE_INT = 1;
	private static final int TYPE_FLOAT = 2;
	private static final int TYPE_TEXT = 3;

	/** 观察窗口 / 继续筛时收起的时长 */

	/** 候选超过这个数就先折叠，只露前面几条 */
	private static final int FOLD_AT = 12;
	private static final int OBSERVE_FOLD_AT = 8;

	/** 一次最多渲染的行数 */
	private static final int MAX_ROWS = 300;

	/** 采样线程：一个进程一条，串行读游戏对象 */
	private static final ExecutorService SCANNER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "cheat-scan");
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});

	private final Activity activity;
	private final FrameLayout root;
	private final String appDir;
	private final CheatConfig config;
	private final Handler handler = new Handler(Looper.getMainLooper());
	/** 收起面板后的回调用它调度，避免被 onDismiss 清空 */
	private final Handler timer = new Handler(Looper.getMainLooper());
	private final List<CheatBookmark> bookmarks = new ArrayList<>();

	private BottomSheetDialog sheet;
	private RecyclerView listView;
	private CandAdapter candAdapter;
	private UseAdapter useAdapter;
	private ItemTouchHelper touchHelper;
	private MaterialTextView statusView;
	private MaterialTextView opsDesc;
	private View scanRow;
	private MaterialButtonToggleGroup typeGroup;
	private MaterialButton scanBtn;
	private MaterialButton resetBtn;
	private TextInputLayout searchWrap;
	private TextInputEditText searchBox;
	private TabLayout tabs;

	private int mode = MODE_SEARCH;
	private int valueType = TYPE_AUTO;
	private boolean searchVisible = true;
	private boolean attached;
	private boolean busy;
	private Runnable tick;

	/** 搜索会话：候选 + 轮次 + 是否在验证阶段 */
	private final List<Cand> searchList = new ArrayList<>();
	private int searchRound;
	private boolean searchExpanded;

	private CheatPanel(Activity activity, FrameLayout root, String appDir, CheatConfig config) {
		this.activity = activity;
		this.root = root;
		this.appDir = appDir;
		this.config = config;
	}

	private static final java.util.WeakHashMap<Activity, CheatPanel> PANELS = new java.util.WeakHashMap<>();

	public static boolean isAvailable(String appDir) {
		if (appDir == null) {
			return false;
		}
		CheatConfig cfg = CheatConfig.load(appDir);
		return cfg.patched && cfg.classCount() > 0;
	}

	public static void register(Activity activity, String appDir) {
		if (activity == null || appDir == null || !isAvailable(appDir)) {
			return;
		}
		if (!PANELS.containsKey(activity)) {
			PANELS.put(activity, new CheatPanel(activity, null, appDir, CheatConfig.load(appDir)));
		}
	}

	public static void mount(Activity activity, FrameLayout root, String appDir) {
		if (activity == null || root == null || appDir == null || !isAvailable(appDir)) {
			return;
		}
		CheatPanel panel = PANELS.get(activity);
		if (panel == null) {
			panel = new CheatPanel(activity, root, appDir, CheatConfig.load(appDir));
			PANELS.put(activity, panel);
		}
		panel.applySpeed();
	}

	public static void show(Activity activity, String appDir) {
		if (activity == null) {
			return;
		}
		CheatPanel panel = PANELS.get(activity);
		if (panel == null) {
			register(activity, appDir);
			panel = PANELS.get(activity);
		}
		if (panel == null) {
			Toast.makeText(activity, R.string.cheat_not_injected, Toast.LENGTH_SHORT).show();
			return;
		}
		panel.showSheet();
	}

	// ---------------------------------------------------------------- 入口

	/** 加速齿轮：原来挂在浮动按钮上，现在由游戏页顶栏菜单调用 */
	public static void askSpeed(Activity activity, String appDir) {
		if (activity == null || appDir == null) {
			return;
		}
		CheatPanel panel = PANELS.get(activity);
		if (panel == null) {
			register(activity, appDir);
			panel = PANELS.get(activity);
		}
		if (panel != null) {
			panel.showSpeedDialog();
		}
	}

	/** 把保存过的倍率应用到这一局 */
	private void applySpeed() {
		float saved = CheatConfig.load(appDir).speed;
		CheatBus.setSpeed(saved > 0 ? saved : 1f);
	}

	private void showSpeedDialog() {
		final String[] labels = {"0.5x", "1x", "1.5x", "2x", "3x", "5x"};
		final float[] values = {0.5f, 1f, 1.5f, 2f, 3f, 5f};
		float now = CheatBus.speed();
		int checked = 1;
		for (int i = 0; i < values.length; i++) {
			if (Math.abs(values[i] - now) < 0.01f) {
				checked = i;
			}
		}

		View content = LayoutInflater.from(activity).inflate(R.layout.dialog_game_speed, null);
		RadioGroup group = content.findViewById(R.id.speed_group);
		int pad = dp(4);
		for (int i = 0; i < labels.length; i++) {
			MaterialRadioButton row = new MaterialRadioButton(activity);
			row.setId(i + 1);
			row.setText(labels[i]);
			row.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
			row.setChecked(i == checked);
			row.setPadding(pad, dp(8), pad, dp(8));
			group.addView(row);
		}

		AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
				.setTitle(R.string.cheat_speed_title)
				.setView(content)
				.setNegativeButton(android.R.string.cancel, null)
				.create();
		group.setOnCheckedChangeListener((g, id) -> {
			if (id < 1 || id > values.length) {
				return;
			}
			float speed = values[id - 1];
			CheatBus.setSpeed(speed);
			CheatConfig cfg = CheatConfig.load(appDir);
			cfg.speed = speed;
			cfg.save();
			dialog.dismiss();
			Toast.makeText(activity, activity.getString(
					R.string.cheat_speed_fmt, labels[id - 1]), Toast.LENGTH_SHORT).show();
		});
		dialog.show();
	}


	// ---------------------------------------------------------------- 面板

	private void showSheet() {
		if (sheet != null && sheet.isShowing()) {
			refresh();
			return;
		}
		bookmarks.clear();
		bookmarks.addAll(CheatBookmark.Store.load(appDir));
		searchVisible = CheatConfig.load(appDir).isSearchVisible();
		if (!searchVisible) {
			mode = MODE_USE;
		} else if (mode == MODE_USE && bookmarks.isEmpty()) {
			mode = MODE_SEARCH;
		}

		View content = LayoutInflater.from(activity).inflate(R.layout.sheet_cheat_panel, null);
		MaterialTextView title = content.findViewById(R.id.cheat_title);
		MaterialButton close = content.findViewById(R.id.cheat_close);
		tabs = content.findViewById(R.id.cheat_tabs);
		searchWrap = content.findViewById(R.id.cheat_search_wrap);
		searchBox = content.findViewById(R.id.cheat_search);
		statusView = content.findViewById(R.id.cheat_status);
		listView = content.findViewById(R.id.cheat_list);
		MaterialTextView hint = content.findViewById(R.id.cheat_hint);
		opsDesc = content.findViewById(R.id.cheat_ops_desc);
		scanRow = content.findViewById(R.id.cheat_scan_row);
		typeGroup = content.findViewById(R.id.cheat_type_group);
		scanBtn = content.findViewById(R.id.cheat_scan_btn);
		resetBtn = content.findViewById(R.id.cheat_reset_btn);

		chrome(statusView, 0.62f);
		chrome(hint, 0.62f);
		chrome(opsDesc, 0.72f);
		close.setOnClickListener(v -> sheet.dismiss());
		MaterialButton logBtn = content.findViewById(R.id.cheat_log);
		if (logBtn != null) {
			logBtn.setOnClickListener(v -> showLog());
		}
		CheatLog.i("PANEL open bookmarks=%d mode=%d", bookmarks.size(), mode);

		candAdapter = new CandAdapter(this);
		useAdapter = new UseAdapter(this);
		listView.setLayoutManager(new LinearLayoutManager(activity));
		listView.setHasFixedSize(true);
		applySpeed();
		touchHelper = new ItemTouchHelper(new SwipeCallback(this));
		touchHelper.attachToRecyclerView(listView);

		tabs.removeAllTabs();
		tabs.addTab(tabs.newTab().setText(R.string.cheat_tab_search));
		tabs.addTab(tabs.newTab().setText(R.string.cheat_tab_use));
		tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
			@Override
			public void onTabSelected(TabLayout.Tab tab) {
				int next = tab.getPosition();
				if (mode != next) {
					mode = next;
					applyMode();
				}
			}

			@Override
			public void onTabUnselected(TabLayout.Tab tab) {
			}

			@Override
			public void onTabReselected(TabLayout.Tab tab) {
			}
		});

		searchBox.addTextChangedListener(new TextWatcher() {
			@Override
			public void beforeTextChanged(CharSequence s, int start, int count, int after) {
			}

			@Override
			public void onTextChanged(CharSequence s, int start, int before, int count) {
			}

			@Override
			public void afterTextChanged(Editable s) {
				refreshScanButton();
			}
		});

		typeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
			if (!isChecked) {
				return;
			}
			int next = checkedId == R.id.cheat_type_int ? TYPE_INT
					: checkedId == R.id.cheat_type_float ? TYPE_FLOAT
					: checkedId == R.id.cheat_type_text ? TYPE_TEXT : TYPE_AUTO;
			if (next != valueType) {
				valueType = next;
				if (searchBox != null) {
					searchBox.setHint(next == TYPE_TEXT
							? R.string.cheat_enter_text : R.string.cheat_enter_value);
				}
				searchList.clear();
				searchRound = 0;
				refresh();
			}
		});
		typeGroup.check(R.id.cheat_type_auto);
		scanBtn.setOnClickListener(v -> startScan());
		resetBtn.setOnClickListener(v -> {
			searchList.clear();
			searchRound = 0;
			if (searchBox != null) {
				searchBox.setText("");
			}
			applyMode();
		});

		if (!searchVisible) {
			tabs.setVisibility(View.GONE);
		}
		hint.setText(searchVisible
				? R.string.cheat_panel_hint : R.string.cheat_panel_hint_use_only);

		sheet = new BottomSheetDialog(activity);
		sheet.setContentView(content);
		sheet.setOnDismissListener(d -> {
			handler.removeCallbacksAndMessages(null);
			tick = null;
		});
		M3Sheet.apply(sheet);
		sheet.show();
		applyMode();
	}

	/** 收起面板 → 等一会儿 → 自己弹回来，接着执行下一步 */

	private void chrome(MaterialTextView tv, float alpha) {
		tv.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
		tv.setAlpha(alpha);
	}

	private void applyMode() {
		if (tabs != null && tabs.getTabCount() > MODE_USE) {
			TabLayout.Tab tab = tabs.getTabAt(S.visibleMode(mode, searchVisible));
			if (tab != null && tabs.getSelectedTabPosition() != S.visibleMode(mode, searchVisible)) {
				tab.select();
			}
			TabLayout.Tab useTab = tabs.getTabAt(MODE_USE);
			if (useTab != null) {
				useTab.setText(bookmarks.isEmpty()
						? activity.getString(R.string.cheat_tab_use)
						: activity.getString(R.string.cheat_tab_use_count, bookmarks.size()));
			}
			TabLayout.Tab searchTab = tabs.getTabAt(MODE_SEARCH);
			if (searchTab != null) {
				searchTab.setText(searchList.isEmpty()
						? activity.getString(R.string.cheat_tab_search)
						: activity.getString(R.string.cheat_tab_search_count, searchList.size()));
			}
		}

		boolean search = mode == MODE_SEARCH;
		if (typeGroup != null) {
			typeGroup.setVisibility(search ? View.VISIBLE : View.GONE);
		}

		if (opsDesc != null) {
			opsDesc.setText(searchList.isEmpty()
					? R.string.cheat_search_desc : R.string.cheat_refine_desc);
			opsDesc.setVisibility(searchVisible ? View.VISIBLE : View.GONE);
		}
		if (resetBtn != null) {
			resetBtn.setVisibility(search && !searchList.isEmpty() ? View.VISIBLE : View.GONE);
		}
		refreshScanButton();
		refresh();
		startTick();
	}

	/** 输入行常驻：首轮在全量里扫，之后同一按钮改为“在当前结果里再搜” */
	private void refreshScanButton() {
		if (scanBtn == null) {
			return;
		}
		boolean search = mode == MODE_SEARCH;
		if (scanRow != null) {
			scanRow.setVisibility(search ? View.VISIBLE : View.GONE);
		}
		scanBtn.setEnabled(!busy);
		if (searchList.isEmpty()) {
			scanBtn.setText(R.string.cheat_scan_btn);
		} else {
			scanBtn.setText(activity.getString(R.string.cheat_rescan_btn, searchList.size()));
		}
		if (searchBox != null) {
			searchBox.setEnabled(!busy);
		}
		if (searchWrap != null) {
			searchWrap.setEnabled(!busy);
		}
	}

	private void startTick() {
		handler.removeCallbacksAndMessages(null);
		if (mode != MODE_USE) {
			return;
		}
		tick = new Runnable() {
			@Override
			public void run() {
				if (sheet != null && sheet.isShowing()) {
					refresh();
					handler.postDelayed(this, 1500);
				}
			}
		};
		handler.postDelayed(tick, 1500);
	}

	private void refresh() {
		if (listView == null) {
			return;
		}
		if (mode == MODE_SEARCH) {
			renderSearch();
		} else {
			refreshUse();
			return;
		}
		if (mode == MODE_SEARCH) {
			refreshScanButton();
		}
	}

	// ---------------------------------------------------------------- 采样

	/** 按面板选中的类型过滤字段 */
	private static boolean accept(CheatBus.FieldRow row, int type) {
		String t = row.type;
		if (type == TYPE_TEXT) {
			return "String".equals(t);
		}
		boolean number = isNumberStatic(t);
		if (!number) {
			return false;
		}
		if (type == TYPE_INT) {
			return t.equals("int") || t.equals("long") || t.equals("short")
					|| t.equals("byte") || t.equals("char");
		}
		if (type == TYPE_FLOAT) {
			return t.equals("float") || t.equals("double");
		}
		return true;
	}

	private static boolean isNumberStatic(String type) {
		return type.equals("int") || type.equals("long") || type.equals("short")
				|| type.equals("byte") || type.equals("float") || type.equals("double")
				|| type.equals("char");
	}

	private List<Cand> collect() {
		List<Cand> out = new ArrayList<>();
		final int type = valueType;
		for (String cn : CheatBus.classes()) {
			int n = Math.min(CheatBus.liveCount(cn), 64);
			for (int i = 0; i < n; i++) {
				Object target = CheatBus.instance(cn, i);
				if (target == null) {
					continue;
				}
				for (CheatBus.FieldRow row : CheatBus.fields(target)) {
					if (!accept(row, type)) {
						continue;
					}
					out.add(new Cand(cn, i, row));
				}
				if (out.size() > MODE_MAX_COLLECT) {
					CheatLog.i("COLLECT 触顶 classes=%d rows=%d",
							CheatBus.classes().size(), out.size());
					return out;
				}
			}
		}
		CheatLog.i("COLLECT classes=%d rows=%d", CheatBus.classes().size(), out.size());
		return out;
	}

	private static final int MODE_MAX_COLLECT = 4000;

	// ---------------------------------------------------------------- 搜索（多轮）

	private void startScan() {
		if (busy) {
			return;
		}
		String raw = searchBox == null ? "" : String.valueOf(searchBox.getText()).trim();
		if (raw.isEmpty()) {
			Toast.makeText(activity, R.string.cheat_enter_value, Toast.LENGTH_SHORT).show();
			return;
		}
		final double value = num(raw);
		final boolean text = valueType == TYPE_TEXT;
		busy = true;
		if (scanBtn != null) {
			scanBtn.setEnabled(false);
		}
		statusView.setText(R.string.cheat_search_idle);
		if (!searchList.isEmpty()) {
			refineInResult(raw, value, text);
			return;
		}
		SCANNER.execute(() -> {
			List<Cand> all = collect();
			final List<Cand> hits = new ArrayList<>();
			for (Cand c : all) {
				boolean hit = text
						? raw.equals(c.cur)
						: Math.abs(c.value - value) < 1e-6;
				if (hit) {
					c.last = c.cur;
					hits.add(c);
					if (hits.size() <= 30) {
						CheatLog.i("HIT #%d %s#%d@%s %s : %s = %s%s",
								hits.size() - 1, c.cls, c.index,
								Integer.toHexString(System.identityHashCode(c.target)),
								c.name, c.type, c.cur,
								c.owner == null ? " owner=?" : " owner="
										+ CheatBus.simpleName(c.owner));
					}
				}
			}
			handler.post(() -> {
				busy = false;
				searchList.clear();
				searchList.addAll(hits);
				searchRound = 1;
				searchExpanded = false;
				applyMode();
				Toast.makeText(activity, activity.getString(R.string.cheat_first_result_fmt,
						searchList.size()), Toast.LENGTH_SHORT).show();
			});
		});
	}

	/** 在当前这批结果里再搜一次（不碰全量扫描，也不收起面板） */
	private void refineInResult(final String raw, final double value, final boolean text) {
		busy = true;
		refreshScanButton();
		SCANNER.execute(() -> {
			final List<Cand> keep = new ArrayList<>();
			for (Cand c : searchList) {
				// 元素行必须按下标原地重读，直接读 Field 会拿到 [S@hash
				c.refreshLive();
				if (c.row == null) {
					continue;
				}
				String now = c.cur;
				boolean hit = text ? raw.equals(now) : Math.abs(num(now) - value) < 1e-6;
				if (!hit) {
					continue;
				}
				keep.add(c);
			}
			handler.post(() -> {
				busy = false;
				if (keep.isEmpty()) {
					// 没命中就保留上一次的结果，别把用户攒的候选清掉
					applyMode();
					Toast.makeText(activity, R.string.cheat_refine_empty_keep,
							Toast.LENGTH_SHORT).show();
					return;
				}
				CheatLog.i("REFINE round=%d q=%s kept=%d", searchRound, raw, keep.size());
				searchList.clear();
				searchList.addAll(keep);
				searchRound++;
				searchExpanded = false;
				applyMode();
				Toast.makeText(activity, activity.getString(
						R.string.cheat_refine_keep_fmt, keep.size()), Toast.LENGTH_SHORT).show();
			});
		});
	}

	/** 写入之后收起面板，让用户回游戏确认 */

	private void renderSearch() {
		if (listView == null) {
			return;
		}
		listView.setAdapter(candAdapter);
		List<Cand> source = searchList;
		if (source.isEmpty()) {
			statusView.setText(R.string.cheat_search_idle);
			candAdapter.submit(new ArrayList<>());
			return;
		}
		statusView.setText(activity.getString(R.string.cheat_round_fmt, searchRound,
				source.size()));
		List<Item> items = new ArrayList<>();
		int limit = (searchExpanded || source.size() <= FOLD_AT)
				? source.size() : FOLD_AT;
		for (int i = 0; i < Math.min(limit, MAX_ROWS); i++) {
			items.add(Item.field(source.get(i)));
		}
		if (limit < source.size()) {
			items.add(Item.fold(source.size() - limit));
		}
		candAdapter.submit(items);
	}


	private void editCand(Cand c) {
		if (c.row == null) {
			c.row = CheatBus.rowOf(c.target, c.name, c.owner);
		}
		if (c.row == null) {
			return;
		}
		if (c.row.ref != null) {
			// 引用字段：先挑里面的数值，选中就直接改
			pickRow(R.string.cheat_pick_inner, c.row.ref,
					r -> editValue(r, guessName(r.name) + " (" + r.type + ")", () -> {
						// 改的是内部字段：这一行直接改为指向它，列表里才能看见新值
						c.written = true;
						c.row = r;
						c.name = c.name + ":" + r.name;
						c.type = r.type;
						c.owner = r.field.getDeclaringClass().getName();
						r.refresh();
						c.cur = r.value;
						c.value = num(c.cur);
						c.liveType = r.type;
						applyMode();
					}));
			return;
		}
		if (!c.row.editable) {
			Toast.makeText(activity, R.string.cheat_bookmark_need_value,
					Toast.LENGTH_SHORT).show();
			return;
		}
		editValue(c.row, guessName(c.name) + " (" + c.type + ")", () -> {
			c.written = true;
			c.row = CheatBus.rowOf(c.target, c.name, c.owner);
			c.cur = c.row == null ? c.cur : c.row.value;
			c.value = num(c.cur);
			applyMode();
		});
	}

	/** 弹输入框改一个具体数值；改成功后跑 after */
	private void editValue(final CheatBus.FieldRow row, String title, final Runnable after) {
		View input = numberInput(row.value);
		TextInputEditText edit = input.findViewById(R.id.cheat_input);
		new MaterialAlertDialogBuilder(activity)
				.setTitle(title)
				.setView(input)
				.setNegativeButton(android.R.string.cancel, null)
				.setPositiveButton(android.R.string.ok, (d, w) -> {
					String text = String.valueOf(edit.getText());
					row.refresh();
					String old = row.value;
					if (CheatBus.assign(row, text)) {
						if (after != null) {
							after.run();
						}
						Toast.makeText(activity,
								activity.getString(R.string.cheat_written,
										guessName(row.field.getName())),
								Toast.LENGTH_SHORT).show();
					} else {
						Toast.makeText(activity, R.string.cheat_bad_value,
								Toast.LENGTH_SHORT).show();
					}
				})
				.show();
	}

	/**
	 * 列出对象里能用的字段供挑选：可改的数值点一下回调；还是对象的继续往里挑。
	 * 自建视图 + 过滤框，避免说明文字和列表抢内容区（setMessage + setItems 会互相覆盖）。
	 */
	private void pickRow(int titleRes, final Object ref, final RowPick pick) {
		pickRow(titleRes, ref, pick, 0);
	}

	private void pickRow(int titleRes, final Object ref, final RowPick pick, final int depth) {
		if (ref == null || depth > 3) {
			Toast.makeText(activity, R.string.cheat_pick_inner_empty, Toast.LENGTH_SHORT).show();
			return;
		}
		final List<CheatBus.FieldRow> rows = new ArrayList<>();
		for (CheatBus.FieldRow r : CheatBus.fields(ref)) {
			if (r.editable || r.ref != null) {
				rows.add(r);
			}
			if (rows.size() >= 400) {
				break;
			}
		}
		if (rows.isEmpty()) {
			Toast.makeText(activity, R.string.cheat_pick_inner_empty, Toast.LENGTH_SHORT).show();
			return;
		}

		View content = LayoutInflater.from(activity).inflate(R.layout.dialog_pick_field, null);
		LinearLayout box = content.findViewById(R.id.pick_list);
		final AlertDialog[] holder = new AlertDialog[1];
		final int padV = dp(10);
		final int padH = dp(10);
		int shown = 0;
		for (final CheatBus.FieldRow r : rows) {
			shown++;
			if (shown > 200) {
				break;
			}
			MaterialTextView tv = new MaterialTextView(activity);
			tv.setText(r.name + "   " + r.type + "   =   " + r.value);
			tv.setTextAppearance(com.google.android.material.R.style
					.TextAppearance_Material3_BodyLarge);
			tv.setPadding(padH, padV, padH, padV);
			tv.setBackgroundResource(rippleBackground());
			tv.setClickable(true);
			tv.setOnClickListener(v -> {
				if (holder[0] != null) {
					holder[0].dismiss();
				}
				if (r.ref != null) {
					pickRow(titleRes, r.ref, pick, depth + 1);
				} else {
					pick.onPick(r);
				}
			});
			box.addView(tv);
		}

		holder[0] = new MaterialAlertDialogBuilder(activity)
				.setTitle(titleRes)
				.setView(content)
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	private interface RowPick {
		void onPick(CheatBus.FieldRow row);
	}

	private void saveCand(Cand c) {
		if (c.row == null || (!c.row.editable && c.row.ref == null)) {
			Toast.makeText(activity, R.string.cheat_bookmark_need_value,
					Toast.LENGTH_SHORT).show();
			return;
		}
		String label = guessName(c.name);
		boolean updated = false;
		for (CheatBookmark b : bookmarks) {
			if (b.sameTarget(c.cls, new ArrayList<>(), c.name)) {
				b.label = label;
				b.type = c.type;
				b.owner = c.owner;
				b.savedAt = System.currentTimeMillis();
				updated = true;
				break;
			}
		}
		if (!updated) {
			bookmarks.add(new CheatBookmark(label, c.cls, new ArrayList<>(), c.name, c.type,
					c.owner));
		}
		CheatBookmark.Store.save(appDir, bookmarks);
		searchList.remove(c);
		applyMode();
		Toast.makeText(activity, activity.getString(R.string.cheat_swipe_saved_fmt, label),
				Toast.LENGTH_SHORT).show();
	}

	private void hideCand(Cand c) {
		searchList.remove(c);
		applyMode();
		Toast.makeText(activity, R.string.cheat_swipe_hidden, Toast.LENGTH_SHORT).show();
	}

	// ---------------------------------------------------------------- 列表

	private static final class Cand {
		final String cls;
		final int index;
	final Object target;
		Field field;
		String name;
		String type;
		String owner;
		String last;
		String cur;
		/** 上一次手动写入前的值，用来显示「原 X → 现 Y」 */
		String prev;
		/** 最近一次实时读到的类型，与记录不符说明同名字段撞了 */
		String liveType;
		double value;
		double delta;
		boolean written;
		CheatBus.FieldRow row;

		Cand(String cls, int index, CheatBus.FieldRow row) {
			this.cls = cls;
			this.index = index;
			this.target = row.target;
			this.field = row.field;
			this.name = row.name;
			this.type = row.type;
			this.owner = row.field.getDeclaringClass().getName();
			this.cur = row.value;
			this.value = num(row.value);
			this.row = row;
		}

		/** 按当前 row 原地重读：不重新按名字找字段，避免同名字段把 int 显示成 Sprite */
		void refreshLive() {
			if (row == null) {
				row = CheatBus.rowOf(target, name, owner);
			}
			if (row == null) {
				liveType = null;
				return;
			}
			row.refresh();
			cur = row.value;
			value = num(cur);
			liveType = row.type;
		}

		String key() {
			return System.identityHashCode(target) + ":" + name;
		}
	}

	private static double num(String s) {
		if (s == null) {
			return 0;
		}
		try {
			return Double.parseDouble(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static final class Item {
		static final int FIELD = 0;
		static final int FOLD = 1;

		final int kind;
		final Cand cand;
		final int rest;

		private Item(int kind, Cand cand, int rest) {
			this.kind = kind;
			this.cand = cand;
			this.rest = rest;
		}

		static Item field(Cand c) {
			return new Item(FIELD, c, 0);
		}

		static Item fold(int rest) {
			return new Item(FOLD, null, rest);
		}
	}

	private static final class CandAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
		private final CheatPanel panel;
		private final List<Item> items = new ArrayList<>();

		CandAdapter(CheatPanel panel) {
			this.panel = panel;
		}

		void submit(List<Item> next) {
			items.clear();
			items.addAll(next);
			notifyDataSetChanged();
		}

		Cand candAt(int position) {
			if (position < 0 || position >= items.size()) {
				return null;
			}
			Item item = items.get(position);
			return item.kind == Item.FIELD ? item.cand : null;
		}

		@Override
		public int getItemViewType(int position) {
			return items.get(position).kind;
		}

		@NonNull
		@Override
		public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			LayoutInflater inflater = LayoutInflater.from(parent.getContext());
			if (viewType == Item.FOLD) {
				return new FoldHolder(inflater.inflate(R.layout.item_cheat_group, parent, false));
			}
			return new FieldHolder(inflater.inflate(R.layout.item_cheat_field, parent, false));
		}

		@Override
		public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
			Item item = items.get(position);
			if (holder instanceof FoldHolder) {
				FoldHolder f = (FoldHolder) holder;
				f.title.setText(panel.activity.getString(R.string.cheat_fold_fmt, item.rest));
				f.title.setOnClickListener(v -> {
					panel.searchExpanded = true;
					panel.refresh();
				});
				return;
			}
			FieldHolder h = (FieldHolder) holder;
			Cand c = item.cand;
			// 用同一个 FieldRow 原地重读：字段身份不变，就不会把 int 显示成同名 Sprite
			c.refreshLive();
			h.name.setText(panel.guessName(c.name));
			StringBuilder sub = new StringBuilder(c.cls).append(" · ").append(c.name)
					.append(" (").append(c.type).append(")");
			String declared = c.owner == null ? "" : CheatBus.simpleName(c.owner);
			if (!declared.isEmpty() && !declared.equals(c.cls)) {
				sub.append(" · 声明于 ").append(declared);
			}
			if (c.prev != null && !c.prev.equals(c.cur)) {
				sub.append(" · 原 ").append(c.prev);
			}
			h.sub.setText(sub.toString());
			h.value.setText(c.cur);
			h.value.setTextColor(panel.themeColor(
					com.google.android.material.R.attr.colorOnPrimaryContainer));
			h.chip.setCardBackgroundColor(panel.themeColor(
					com.google.android.material.R.attr.colorPrimaryContainer));
			h.value.setOnClickListener(v -> panel.editCand(c));
			h.itemView.setOnLongClickListener(v -> panel.bookmarkCand(c));
		}

		@Override
		public int getItemCount() {
			return items.size();
		}

		static final class FoldHolder extends RecyclerView.ViewHolder {
			final MaterialTextView title;

			FoldHolder(View v) {
				super(v);
				title = v.findViewById(R.id.cheat_group_title);
			}
		}

		static final class FieldHolder extends RecyclerView.ViewHolder {
			final MaterialTextView name;
			final MaterialTextView sub;
			final MaterialTextView value;
			final MaterialCardView chip;

			FieldHolder(View v) {
				super(v);
				name = v.findViewById(R.id.cheat_field_name);
				sub = v.findViewById(R.id.cheat_field_sub);
				value = v.findViewById(R.id.cheat_field_value);
				chip = v.findViewById(R.id.cheat_field_chip);
			}
		}
	}

	// ---------------------------------------------------------------- 滑动

	private static final class SwipeCallback extends ItemTouchHelper.SimpleCallback {
		private final CheatPanel panel;
		private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

		SwipeCallback(CheatPanel panel) {
			super(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT);
			this.panel = panel;
		}

		@Override
		public int getMovementFlags(RecyclerView rv, RecyclerView.ViewHolder vh) {
			if (panel.mode == MODE_SEARCH && vh instanceof CandAdapter.FieldHolder) {
				return makeMovementFlags(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT);
			}
			return makeMovementFlags(0, 0);
		}

		@Override
		public boolean onMove(RecyclerView rv, RecyclerView.ViewHolder vh,
							  RecyclerView.ViewHolder target) {
			return false;
		}

		@Override
		public float getSwipeThreshold(RecyclerView.ViewHolder vh) {
			return 0.28f;
		}

		@Override
		public void onSwiped(RecyclerView.ViewHolder vh, int direction) {
			int pos = vh.getBindingAdapterPosition();
			Cand c = panel.candAdapter == null ? null : panel.candAdapter.candAt(pos);
			if (c == null) {
				// 位置已经失效：把行弹回原位，别留一条空白
				if (panel.candAdapter != null) {
					panel.candAdapter.notifyDataSetChanged();
				}
				return;
			}
			if (direction == ItemTouchHelper.RIGHT) {
				panel.saveCand(c);
			} else {
				panel.hideCand(c);
			}
		}

		@Override
		public void onChildDraw(Canvas canvas, RecyclerView rv, RecyclerView.ViewHolder vh,
								float dX, float dY, int actionState, boolean isCurrentlyActive) {
			View item = vh.itemView;
			if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && Math.abs(dX) > 4) {
				if (dX > 0) {
					paint.setColor(panel.themeColor(
							com.google.android.material.R.attr.colorPrimaryContainer));
					canvas.drawRect(item.getLeft(), item.getTop(),
							item.getLeft() + dX, item.getBottom(), paint);
					paint.setColor(panel.themeColor(
							com.google.android.material.R.attr.colorOnPrimaryContainer));
					canvas.drawText(panel.getString(R.string.cheat_swipe_saved_short),
							item.getLeft() + panel.dp(16), item.getTop() + item.getHeight() / 2f
									+ panel.dp(4), paintText(paint, panel));
				} else {
					paint.setColor(panel.themeColor(
							com.google.android.material.R.attr.colorSurfaceVariant));
					canvas.drawRect(item.getRight() + dX, item.getTop(),
							item.getRight(), item.getBottom(), paint);
					paint.setColor(panel.themeColor(
							com.google.android.material.R.attr.colorOnSurfaceVariant));
					canvas.drawText(panel.getString(R.string.cheat_swipe_hidden_short),
							item.getRight() + dX + panel.dp(16),
							item.getTop() + item.getHeight() / 2f + panel.dp(4),
							paintText(paint, panel));
				}
			}
			super.onChildDraw(canvas, rv, vh, dX, dY, actionState, isCurrentlyActive);
		}

		private Paint paintText(Paint p, CheatPanel panel) {
			p.setTextSize(panel.dp(12));
			return p;
		}
	}

	// ---------------------------------------------------------------- 收藏（使用板块）

	private void refreshUse() {
		listView.setAdapter(useAdapter);
		useAdapter.submit(bookmarks);
		if (bookmarks.isEmpty()) {
			statusView.setText(searchVisible
					? R.string.cheat_no_bookmarks : R.string.cheat_search_off_hint);
		} else {
			statusView.setText(activity.getString(R.string.cheat_use_status_fmt, bookmarks.size()));
		}
		updateUseTabTitle();
	}

	private void updateUseTabTitle() {
		if (tabs == null) {
			return;
		}
		TabLayout.Tab tab = tabs.getTabAt(MODE_USE);
		if (tab != null) {
			tab.setText(bookmarks.isEmpty()
					? activity.getString(R.string.cheat_tab_use)
					: activity.getString(R.string.cheat_tab_use_count, bookmarks.size()));
		}
	}

	private static final class UseAdapter extends RecyclerView.Adapter<UseAdapter.UseHolder> {
		private final CheatPanel panel;
		private final List<CheatBookmark> items = new ArrayList<>();

		UseAdapter(CheatPanel panel) {
			this.panel = panel;
		}

		void submit(List<CheatBookmark> next) {
			items.clear();
			items.addAll(next);
			notifyDataSetChanged();
		}

		@NonNull
		@Override
		public UseHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			return new UseHolder(LayoutInflater.from(parent.getContext())
					.inflate(R.layout.item_cheat_use, parent, false));
		}

		@Override
		public void onBindViewHolder(@NonNull UseHolder h, int position) {
			CheatBookmark b = items.get(position);
			CheatBus.FieldRow row = CheatBus.rowFirst(b.className, b.path,
					b.pathOwners(), b.field, b.owner, b.type, b.instanceId, b.fieldSlot);
			CheatLog.i("RESOLVE field=%s storedType=%s storedOwner=%s inst=%s path=%s -> %s",
					b.field, b.type, b.owner == null ? "(空)" : b.owner,
					b.instanceId == 0 ? "(无)" : Integer.toHexString(b.instanceId),
					b.path == null || b.path.isEmpty() ? "[]" : b.path.toString(),
					row == null ? "未找到"
							: (CheatBus.simpleName(row.target.getClass().getName())
							+ "@" + Integer.toHexString(System.identityHashCode(row.target))
							+ " " + row.type + "=" + row.value
							+ " 声明于" + CheatBus.simpleName(
							row.field.getDeclaringClass().getName())));
			// 解析到的类型和存下的不一致（int 被解成了 Sprite），把这层身份钉死在收藏里
			if (row != null && b.type != null && !b.type.equals(row.type)) {
				CheatLog.i("MISMATCH stored=%s live=%s | %s", b.type, row.type,
						CheatBus.diagnose(row.target, b.field));
			}
			if (row != null && b.type != null && b.type.equals(row.type)) {
				// 类型已经对上：把身份钉死，下次直接用位置取，不再按名字猜
				if (b.fieldSlot < 0) {
					b.fieldSlot = CheatBus.slotOf(row);
				}
				if (b.owner == null || b.owner.isEmpty()
						|| !b.owner.equals(row.field.getDeclaringClass().getName())) {
					b.owner = row.field.getDeclaringClass().getName();
					CheatBookmark.Store.save(panel.appDir, panel.bookmarks);
					CheatLog.i("PIN -> owner=%s slot=%d", b.owner, b.fieldSlot);
				}
			}
			// 自愈：存的时候是数值字段，现在却解到了对象（同名 int / Sprite 撞车），
			// 就把这条收藏改挂到同名数值字段上，别让用户重头搜一遍
			if (row != null && !row.editable && row.ref != null
					&& CheatBus.isNumberType(b.type)) {
				CheatBus.FieldRow fix = CheatBus.rowOf(row.target, b.field);
				if (fix != null && fix.editable) {
					b.owner = fix.field.getDeclaringClass().getName();
					b.type = fix.type;
					CheatBookmark.Store.save(panel.appDir, panel.bookmarks);
					row = fix;
				}
			}
			final CheatBus.FieldRow r0 = row;
			boolean alive = r0 != null;
			boolean editable = alive && r0.editable;
			h.label.setText(b.label);
			h.value.setText(alive ? r0.value
					: panel.getString(R.string.cheat_bookmark_missing_short));
			String type = alive ? r0.type : b.type;
			StringBuilder sub = new StringBuilder(b.className)
					.append(b.path == null || b.path.isEmpty() ? "" : " › " + b.pathText())
					.append(" › ").append(b.field).append(" (").append(type).append(")");
			String declared = b.owner == null ? "" : CheatBus.simpleName(b.owner);
			if (!declared.isEmpty() && !declared.equals(b.className)) {
				sub.append(" · 声明于 ").append(declared);
			}
			h.sub.setText(sub.toString());
			if (alive && r0.ref != null) {
				// 引用字段：点一下就地展开，挑里面一个数值改成新的作弊项
				h.chip.setCardBackgroundColor(panel.themeColor(
						com.google.android.material.R.attr.colorSecondaryContainer));
				h.value.setTextColor(panel.themeColor(
						com.google.android.material.R.attr.colorOnSecondaryContainer));
				if (alive && CheatBus.sameNameRows(r0.target, b.field).size() > 1) {
				h.value.setOnClickListener(v -> panel.pickSameName(b, r0));
			} else {
				h.value.setOnClickListener(v -> panel.refTap(b, r0));
			}
			} else if (editable) {
				h.chip.setCardBackgroundColor(panel.themeColor(
						com.google.android.material.R.attr.colorPrimaryContainer));
				h.value.setTextColor(panel.themeColor(
						com.google.android.material.R.attr.colorOnPrimaryContainer));
				h.value.setOnClickListener(v -> panel.editBookmark(b));
			} else {
				h.chip.setCardBackgroundColor(panel.themeColor(
						com.google.android.material.R.attr.colorSurfaceVariant));
				h.value.setTextColor(panel.themeColor(
						com.google.android.material.R.attr.colorOnSurfaceVariant));
				final int msg = alive ? R.string.cheat_bookmark_need_value
						: R.string.cheat_bookmark_missing;
				h.value.setOnClickListener(v -> Toast.makeText(panel.activity, msg,
						Toast.LENGTH_LONG).show());
			}
			h.value.setOnLongClickListener(v -> panel.showBookmarkDetail(b, r0));
			h.itemView.setOnLongClickListener(v -> panel.bookmarkMenu(b));
		}

		@Override
		public int getItemCount() {
			return items.size();
		}

		static final class UseHolder extends RecyclerView.ViewHolder {
			final MaterialTextView label;
			final MaterialTextView sub;
			final MaterialTextView value;
			final MaterialCardView chip;

			UseHolder(View v) {
				super(v);
				label = v.findViewById(R.id.cheat_use_label);
				sub = v.findViewById(R.id.cheat_use_sub);
				value = v.findViewById(R.id.cheat_use_value);
				chip = v.findViewById(R.id.cheat_use_chip);
			}
		}
	}

	// ---------------------------------------------------------------- 命名 / 收藏对话框

	/** 字段名猜不出来就给原名，猜出来给个中文短名，之后还能改 */
	private String guessName(String field) {
		String lower = field.toLowerCase();
		if (lower.contains("coin") || lower.contains("gold") || lower.contains("money")) {
			return getString(R.string.cheat_auto_coin);
		}
		if (lower.contains("hp") || lower.contains("health") || lower.contains("life")) {
			return getString(R.string.cheat_auto_hp);
		}
		if (lower.contains("mp") || lower.contains("mana")) {
			return getString(R.string.cheat_auto_mp);
		}
		if (lower.contains("score") || lower.contains("point")) {
			return getString(R.string.cheat_auto_score);
		}
		if (lower.contains("level") || lower.contains("lv") || lower.contains("exp")) {
			return getString(R.string.cheat_auto_level);
		}
		if (lower.contains("gem") || lower.contains("diamond") || lower.contains("crystal")) {
			return getString(R.string.cheat_auto_gem);
		}
		return field;
	}

	private boolean bookmarkCand(final Cand c) {
		if (c.row == null || (!c.row.editable && c.row.ref == null)) {
			Toast.makeText(activity, R.string.cheat_bookmark_need_value,
					Toast.LENGTH_SHORT).show();
			return false;
		}
		String where = c.cls + " › " + c.name;
		View input = numberInput(guessName(c.name));
		TextInputEditText edit = input.findViewById(R.id.cheat_input);
		new MaterialAlertDialogBuilder(activity)
				.setTitle(R.string.cheat_bookmark_title)
				.setMessage(getString(R.string.cheat_bookmark_name_hint) + "\n" + where)
				.setView(input)
				.setNegativeButton(android.R.string.cancel, null)
				.setPositiveButton(android.R.string.ok, (d, w) -> {
					String label = String.valueOf(edit.getText()).trim();
					if (label.isEmpty()) {
						label = guessName(c.name);
					}
					CheatLog.i("BOOKMARK save cls=%s#%d@%s field=%s type=%s owner=%s label=%s",
							c.cls, c.index,
							Integer.toHexString(System.identityHashCode(c.target)), c.name, c.type,
							c.owner == null ? "(空)" : c.owner, label);
					CheatBookmark hit = null;
					for (CheatBookmark b : bookmarks) {
						// 先按「类 + 路径 + 字段名」认领同一条；同名但当初存成对象的，
						// 就直接改挂到这次的数值字段上，避免列表里出现两个 f 各说各话
						if (b.sameTarget(c.cls, new ArrayList<>(), c.name, b.owner)
								|| (b.path.isEmpty()
								&& b.sameTarget(c.cls, new ArrayList<>(), c.name))) {
							hit = b;
							break;
						}
					}
					if (hit == null) {
						hit = new CheatBookmark(label, c.cls, new ArrayList<>(),
								c.name, c.type, c.owner);
						bookmarks.add(hit);
					}
					hit.label = label;
					hit.field = c.name;
					hit.type = c.type;
					hit.owner = c.owner;
					hit.instanceId = System.identityHashCode(c.target);
					hit.fieldSlot = c.row == null ? -1 : CheatBus.slotOf(c.row);
					hit.savedAt = System.currentTimeMillis();
					CheatBookmark.Store.save(appDir, bookmarks);
					Toast.makeText(activity,
							activity.getString(R.string.cheat_bookmark_saved, label),
							Toast.LENGTH_SHORT).show();
					updateUseTabTitle();
				})
				.show();
		return true;
	}

	private boolean bookmarkMenu(final CheatBookmark b) {
		new MaterialAlertDialogBuilder(activity)
				.setTitle(b.label)
				.setItems(new CharSequence[]{
						activity.getString(R.string.cheat_rename),
						activity.getString(R.string.cheat_delete)},
						(d, which) -> {
							if (which == 0) {
								renameBookmark(b);
							} else {
								bookmarks.remove(b);
								CheatBookmark.Store.save(appDir, bookmarks);
								refresh();
							}
						})
				.show();
		return true;
	}

	/** 把一条引用字段的作弊项就地展开：挑里面一个数值，变成可改的作弊项 */
	/**
	 * 同一个名字在继承链上有好几个字段（这条游戏里 f 有 byte/int/Sprite/boolean 四个）：
	 * 直接列出来让用户按「类型 = 数值」挑，挑完按枚举位置钉死。
	 */
	private void pickSameName(final CheatBookmark b, final CheatBus.FieldRow row) {
		final List<CheatBus.FieldRow> cands = CheatBus.sameNameRows(row.target, b.field);
		CheatLog.i("SAME-NAME %s 共 %d 个：%s", b.field, cands.size(),
				CheatBus.diagnose(row.target, b.field));
		CharSequence[] items = new CharSequence[cands.size()];
		for (int i = 0; i < cands.size(); i++) {
			CheatBus.FieldRow c = cands.get(i);
			items[i] = c.type + " = " + c.value
					+ (c.editable ? "" : "（只读）")
					+ " · " + CheatBus.simpleName(c.field.getDeclaringClass().getName());
		}
		new MaterialAlertDialogBuilder(activity)
				.setTitle(activity.getString(R.string.cheat_same_name_title, b.field, cands.size()))
				.setItems(items, (d, which) -> {
					CheatBus.FieldRow pick = cands.get(which);
					b.field = pick.name;
					b.type = pick.type;
					b.owner = pick.field.getDeclaringClass().getName();
					b.fieldSlot = CheatBus.slotOf(pick);
					b.savedAt = System.currentTimeMillis();
					CheatBookmark.Store.save(appDir, bookmarks);
					CheatLog.i("SAME-NAME 选定 type=%s value=%s slot=%d", pick.type, pick.value,
							b.fieldSlot);
					refresh();
				})
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	/**
	 * 收藏项指向的是个对象（Sprite 之类）：先问清楚要改谁。
	 * 同类里若还有一个同名数值字段（int f / Sprite f 并存），直接给出来，
	 * 不要让用户点进对象里翻半天才发现里面没这个数。
	 */
	private void refTap(final CheatBookmark b, final CheatBus.FieldRow row) {
		final CheatBus.FieldRow num = CheatBus.numericSibling(row.target, b.field);
		CheatLog.i("REF-TAP field=%s liveType=%s 同名数值字段=%s | %s", b.field, row.type,
				num == null ? "无" : num.type + "=" + num.value,
				CheatBus.diagnose(row.target, b.field));
		if (num == null) {
			expandBookmark(b, row);
			return;
		}
		new MaterialAlertDialogBuilder(activity)
				.setTitle(b.label + " · " + row.type)
				.setMessage(activity.getString(R.string.cheat_ref_sibling_fmt,
						b.field, row.type, num.type, num.value))
				.setPositiveButton(activity.getString(R.string.cheat_ref_use_number, num.value),
						(d, w) -> {
							b.field = num.name;
							b.owner = num.field.getDeclaringClass().getName();
							b.type = num.type;
							b.savedAt = System.currentTimeMillis();
							CheatBookmark.Store.save(appDir, bookmarks);
							refresh();
						})
				.setNeutralButton(R.string.cheat_ref_expand,
						(d, w) -> expandBookmark(b, row))
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	private void expandBookmark(final CheatBookmark b, final CheatBus.FieldRow row) {
		pickRow(R.string.cheat_pick_inner, row.ref, pick -> {
			if (b.path == null) {
				b.path = new ArrayList<>();
			}
			b.path.add(b.field);
			// 这一跳（原来的 b.field）按它的声明类记下来，解析时不会跳到同名字段上
			b.pathOwners().add(b.owner == null ? "" : b.owner);
			b.field = pick.name;
			b.type = pick.type;
			b.owner = pick.field.getDeclaringClass().getName();
			b.savedAt = System.currentTimeMillis();
			CheatBookmark.Store.save(appDir, bookmarks);
			refresh();
			Toast.makeText(activity,
					activity.getString(R.string.cheat_bookmark_saved, b.label),
					Toast.LENGTH_SHORT).show();
		});
	}

	private void editBookmark(final CheatBookmark b) {
		String current = CheatBus.readFirst(b.className, b.path, b.pathOwners(),
				b.field, b.owner, b.type, b.instanceId, b.fieldSlot);
		View input = numberInput(current == null ? "" : current);
		TextInputEditText edit = input.findViewById(R.id.cheat_input);
		new MaterialAlertDialogBuilder(activity)
				.setTitle(b.label + " (" + b.type + ")")
				.setMessage(R.string.cheat_write_all_hint)
				.setView(input)
				.setNegativeButton(android.R.string.cancel, null)
				.setPositiveButton(android.R.string.ok, (d, w) -> {
					int n = CheatBus.writeAll(b.className, b.path, b.pathOwners(), b.field,
							String.valueOf(edit.getText()), b.owner, b.type, b.instanceId,
							b.fieldSlot);
					CheatLog.i("WRITE field=%s value=%s owner=%s path=%s -> 写入 %d 处",
							b.field, String.valueOf(edit.getText()),
							b.owner == null ? "(空)" : b.owner,
							b.path == null ? "[]" : b.path.toString(), n);
					if (n > 0) {
						Toast.makeText(activity,
								activity.getString(R.string.cheat_written_all, b.label, n),
								Toast.LENGTH_SHORT).show();
					} else {
						Toast.makeText(activity, R.string.cheat_bad_value,
								Toast.LENGTH_SHORT).show();
					}
					refresh();
				})
				.show();
	}

	/** 日志对话框：只读展示 + 一键复制，用户直接粘贴发回来即可 */
	private void showLog() {
		CheatLog.save(appDir);
		String text = CheatLog.dump();
		final MaterialTextView tv = new MaterialTextView(activity);
		tv.setText(text);
		tv.setTextAppearance(com.google.android.material.R.style
				.TextAppearance_Material3_BodySmall);
		tv.setTypeface(android.graphics.Typeface.MONOSPACE);
		tv.setTextIsSelectable(true);
		tv.setPadding(dp(16), dp(8), dp(16), dp(8));
		tv.setTextSize(11);
		ScrollView sv = new ScrollView(activity);
		sv.addView(tv, new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT,
				LinearLayout.LayoutParams.WRAP_CONTENT));
		new MaterialAlertDialogBuilder(activity)
				.setTitle(R.string.cheat_log_title)
				.setView(sv)
				.setPositiveButton(R.string.cheat_log_copy, (d, w) -> {
					android.content.ClipboardManager cm =
							(android.content.ClipboardManager) activity
									.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
					if (cm != null) {
						cm.setPrimaryClip(android.content.ClipData
								.newPlainText("cheat-log", CheatLog.dump()));
					}
					Toast.makeText(activity, R.string.cheat_log_copied,
							Toast.LENGTH_LONG).show();
				})
				.setNeutralButton(R.string.cheat_log_clear, (d, w) -> {
					CheatLog.clear();
					Toast.makeText(activity, R.string.cheat_log_clear,
							Toast.LENGTH_SHORT).show();
				})
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	/** 这条收藏到底指向哪个对象的哪个字段：出问题时靠它定位 */
	private boolean showBookmarkDetail(final CheatBookmark b, final CheatBus.FieldRow row) {
		StringBuilder sb = new StringBuilder();
		sb.append("条目字段：").append(b.field).append("\n");
		sb.append("存下的声明类：").append(b.owner == null ? "(空)" : b.owner).append("\n");
		if (b.path != null && !b.path.isEmpty()) {
			sb.append("路径：");
			for (int i = 0; i < b.path.size(); i++) {
				if (i > 0) {
					sb.append(" › ");
				}
				sb.append(b.path.get(i));
				List<String> po = b.pathOwners();
				if (i < po.size() && po.get(i) != null && !po.get(i).isEmpty()) {
					sb.append("（").append(CheatBus.simpleName(po.get(i))).append("）");
				}
			}
			sb.append("\n");
		}
		sb.append("根类：").append(b.className).append("\n");
		if (row == null) {
			sb.append("解析结果：没找到，这条已失效");
		} else {
			sb.append("目标对象：")
					.append(CheatBus.simpleName(row.target.getClass().getName()))
					.append('@').append(Integer.toHexString(System.identityHashCode(row.target)))
					.append("\n");
			sb.append("字段声明于：")
					.append(row.field.getDeclaringClass().getName())
					.append("（运行时类型 ").append(row.type).append("）\n");
			sb.append("当前值：").append(row.value).append("\n");
			sb.append(row.editable ? "可直接改" : "不可直接改");
		}
		new MaterialAlertDialogBuilder(activity)
				.setTitle(b.label)
				.setMessage(sb.toString())
				.setPositiveButton(android.R.string.ok, null)
				.show();
		return true;
	}

	private void renameBookmark(final CheatBookmark b) {
		View input = numberInput(b.label);
		TextInputEditText edit = input.findViewById(R.id.cheat_input);
		new MaterialAlertDialogBuilder(activity)
				.setTitle(R.string.cheat_rename)
				.setView(input)
				.setNegativeButton(android.R.string.cancel, null)
				.setPositiveButton(android.R.string.ok, (d, w) -> {
					String label = String.valueOf(edit.getText()).trim();
					if (!label.isEmpty()) {
						b.label = label;
						CheatBookmark.Store.save(appDir, bookmarks);
						refresh();
					}
				})
				.show();
	}

	/** 值输入框：M3 外观的 TextInputLayout，避免裸 EditText */
	private View numberInput(String initial) {
		TextInputLayout wrap = new TextInputLayout(activity);
		wrap.setHint(activity.getString(R.string.cheat_value_hint));
		wrap.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
		int pad = dp(24);
		wrap.setPadding(pad, dp(8), pad, 0);
		TextInputEditText edit = new TextInputEditText(activity);
		edit.setId(R.id.cheat_input);
		edit.setInputType(InputType.TYPE_CLASS_TEXT);
		edit.setSelectAllOnFocus(true);
		edit.setText(initial == null ? "" : initial);
		wrap.addView(edit);
		return wrap;
	}

	// ---------------------------------------------------------------- 工具

	private String getString(int res) {
		return activity.getString(res);
	}

	private int themeColor(int attr) {
		TypedValue tv = new TypedValue();
		activity.getTheme().resolveAttribute(attr, tv, true);
		return tv.data;
	}

	private int rippleBackground() {
		TypedValue tv = new TypedValue();
		activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
		return tv.resourceId;
	}

	private int dp(int value) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
				activity.getResources().getDisplayMetrics());
	}

	/** tab 位置换算：关掉检索时只剩「收藏」一页 */
	private static final class S {
		static int visibleMode(int mode, boolean searchVisible) {
			return searchVisible ? mode : 0;
		}
	}
}
