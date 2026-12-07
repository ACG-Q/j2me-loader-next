package ru.playsoftware.j2meloader.online;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.content.Context;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;

import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.util.ToolbarTint;

/**
 * 游戏库（底部第二个 tab）：搜索 -> 下载 -> 安装。
 *
 * 数据流：SearchView -> SourceEngine（Rhino 跑源脚本）-> OnlineGame 列表
 *        -> 点击 -> DownloadCenter 队列 -> 全部完成 -> BatchInstallerDialog
 *
 * 长按进入多选，顶栏切换成"已选 N 项 / 下载所选 / 取消"。
 */
public class OnlineGamesFragment extends Fragment
		implements DownloadCenter.Listener, OnlineGamesAdapter.Callback {

	private static final int PAGE_SIZE = 24;
	private static final int CALL_TIMEOUT_MS = 25000;
	private static final String SOURCE_ID = Sources.DEFAULT_ID;

	private final ExecutorService bg = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "online-ui");
		t.setDaemon(true);
		return t;
	});

	private MaterialToolbar toolbar;
	private RecyclerView list;
	private CircularProgressIndicator progress;
	private LinearLayout empty;
	private TextView emptyText;
	private MaterialButton emptyAction;
	private TextInputEditText input;
	/** 搜索框外壳（含放大镜图标），多选时和模拟器页一样整体收起 */
	private android.view.View searchBox;
	private final Handler ui = new Handler(Looper.getMainLooper());
	private final Runnable searchTask = () -> {
		if (input == null) {
			return;
		}
		keyword = input.getText().toString().trim();
		loadPage(1, true);
	};
	private OnlineGamesAdapter adapter;

	private final ru.playsoftware.j2meloader.util.SelectionBackCallback selectionBack =
			new ru.playsoftware.j2meloader.util.SelectionBackCallback(() -> {
				exitSelection();
				toast(getString(R.string.selection_cancelled));
			});
	private DownloadCenter downloads;
	private InstallCoordinator installer;

	private ChipGroup categoryRoot;
	private ChipGroup categoryChild;
	private HorizontalScrollView categoryRootScroll;
	private HorizontalScrollView categoryChildScroll;

	private SourceEngine engine;
	private String baseUrl;
	private String keyword = "";
	/** 当前选中的分类 path；null 表示全站 */
	private String category;
	private String activeSourceId;
	private long activeSourceMtime;
	private int page;
	private boolean loading;
	private boolean pendingReset;
	private boolean hasMore = true;
	private boolean opening;
	/** 当前列表是否来自缓存（网络失败时给出提示而不是直接清空） */
	private boolean showingCache;

	@Nullable
	@Override
	public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
							 @Nullable Bundle savedInstanceState) {
		return inflater.inflate(R.layout.fragment_online_games, container, false);
	}

	@Override
	public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
		super.onViewCreated(view, savedInstanceState);
		toolbar = view.findViewById(R.id.toolbar);
		list = view.findViewById(R.id.list);
		progress = view.findViewById(R.id.progress);
		empty = view.findViewById(R.id.empty);
		emptyText = view.findViewById(R.id.empty_text);
		emptyAction = view.findViewById(R.id.empty_action);
		searchBox = view.findViewById(R.id.search_box);
		input = view.findViewById(R.id.search_input);
		categoryRoot = view.findViewById(R.id.category_root);
		categoryChild = view.findViewById(R.id.category_child);
		categoryRootScroll = view.findViewById(R.id.category_root_scroll);
		categoryChildScroll = view.findViewById(R.id.category_child_scroll);
		categoryRoot.setOnCheckedStateChangeListener((group, checkedIds) -> onRootChipChecked(checkedIds));
		categoryChild.setOnCheckedStateChangeListener((group, checkedIds) -> onChildChipChecked(checkedIds));
		requireActivity().getOnBackPressedDispatcher()
				.addCallback(getViewLifecycleOwner(), selectionBack);
		initToolbar();
		refreshInstalled();
		installedPrefs = requireContext().getSharedPreferences("online_installed",
				android.content.Context.MODE_PRIVATE);
		installedListener = (sp, key) -> refreshInstalled();
		installedPrefs.registerOnSharedPreferenceChangeListener(installedListener);

		adapter = new OnlineGamesAdapter(this);
		list.setLayoutManager(new LinearLayoutManager(requireContext()));
		// 多选切换会频繁重绑，默认动画会把旧行留在屏上，和刷新后的行叠在一起
		list.setItemAnimator(null);
		list.setAdapter(adapter);
		list.addOnScrollListener(new RecyclerView.OnScrollListener() {
			@Override
			public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
				if (dy <= 0 || loading || !hasMore) {
					return;
				}
				LinearLayoutManager lm = (LinearLayoutManager) recyclerView.getLayoutManager();
				if (lm != null && lm.findLastVisibleItemPosition() >= adapter.size() - 4) {
					loadPage(page + 1, false);
				}
			}
		});

		input.addTextChangedListener(new TextWatcher() {
			@Override
			public void beforeTextChanged(CharSequence s, int start, int count, int after) {
			}

			@Override
			public void onTextChanged(CharSequence s, int start, int before, int count) {
			}

			@Override
			public void afterTextChanged(Editable s) {
				ui.removeCallbacks(searchTask);
				ui.postDelayed(searchTask, 350);
			}
		});

		downloads = DownloadCenter.get(requireContext());
		downloads.addListener(this);
		installer = new InstallCoordinator(requireContext(), getChildFragmentManager());
		installer.start();
		openSource();
	}

	@Override
	public void onResume() {
		super.onResume();
		refreshInstalled();
		if (activeSourceId == null) {
			return;
		}
		String id = SourceStore.activeId(requireContext());
		long mtime = 0;
		try {
			Sources.Config config = SourceStore.active(requireContext());
			mtime = SourceStore.scriptFile(requireContext(), config).lastModified();
		} catch (Exception ignored) {
		}
		if (!id.equals(activeSourceId) || mtime != activeSourceMtime) {
			// 源被切换或脚本被编辑过，重新加载
			if (engine != null) {
				engine.close();
				engine = null;
			}
			adapter.submit(new ArrayList<>());
			category = null;
			keyword = "";
			if (input != null) {
				input.setText("");
			}
			openSource();
		}
	}

	private android.content.SharedPreferences installedPrefs;
	private android.content.SharedPreferences.OnSharedPreferenceChangeListener installedListener;

	/** 从 App 目录回推“哪些在线游戏已经装过”，让列表正确显示已下载 */
	private void refreshInstalled() {
		if (adapter == null) {
			return;
		}
		android.content.Context ctx = getContext();
		if (ctx == null) {
			return;
		}
		final android.content.Context app = ctx.getApplicationContext();
		bg.execute(() -> {
			OnlineInstaller.InstalledInfo installed = OnlineInstaller.installedInfo(app);
			ui.post(() -> {
				if (adapter != null) {
					adapter.setInstalledInfo(installed.ids, installed.keys);
				}
			});
		});
	}

	// ---- 本板块自己的 M3 顶栏 ----

	private void initToolbar() {
		ru.playsoftware.j2meloader.util.Toolbars.init(toolbar, item -> {
			int id = item.getItemId();
			if (id == R.id.action_select_all) {
				if (adapter != null) {
					adapter.toggleSelectAll();
				}
				return true;
			}
			if (id == R.id.action_selection_download) {
				downloadSelected();
				return true;
			}
			if (id == R.id.action_selection_cancel) {
				exitSelection();
				return true;
			}
			if (id == R.id.action_refresh) {
				forceRefresh();
				return true;
			}
			if (id == R.id.action_sources) {
				startActivity(new Intent(requireContext(), SourcesActivity.class));
				return true;
			}
			if (id == R.id.action_queue) {
				startActivity(new Intent(requireContext(), DownloadsActivity.class));
				return true;
			}
			return false;
		});
		syncMenu();
	}

	/** 只动本板块 toolbar 上的三个 action，不碰模拟器那一组 */
	private void syncMenu() {
		if (toolbar == null) {
			return;
		}
		Menu menu = toolbar.getMenu();
		boolean selection = adapter != null && adapter.isSelectionMode();
		MenuItem download = menu.findItem(R.id.action_selection_download);
		MenuItem cancel = menu.findItem(R.id.action_selection_cancel);
		MenuItem queue = menu.findItem(R.id.action_queue);
		MenuItem sources = menu.findItem(R.id.action_sources);
		MenuItem refresh = menu.findItem(R.id.action_refresh);
		if (refresh != null) {
			refresh.setVisible(!selection);
		}
		if (download != null) {
			download.setVisible(selection);
		}
		if (cancel != null) {
			cancel.setVisible(selection);
		}
		if (queue != null) {
			queue.setVisible(!selection);
		}
		if (sources != null) {
			sources.setVisible(!selection);
		}
	}

	/** 清缓存并重新请求：顶栏刷新按钮 */
	private void forceRefresh() {
		OnlineCache.clear(requireContext());
		showingCache = false;
		hasMore = true;
		adapter.submit(new ArrayList<>());
		empty.setVisibility(View.GONE);
		if (engine == null) {
			openSource();
		} else {
			loadPage(1, true);
		}
		toast(getString(R.string.online_cache_cleared));
	}

	private void downloadSelected() {
		List<OnlineGame> games = adapter.selectedGames();
		if (games.isEmpty() || baseUrl == null) {
			return;
		}
		OnlineInstaller.enqueueAll(requireContext(), games, baseUrl);
		installer.scheduleFlush();
		toast(getString(R.string.online_selection_added, games.size()));
		exitSelection();
	}

	private boolean selectionUiShown;

	private void exitSelection() {
		adapter.setSelectionMode(false);
		leaveSelectionUi();
	}

	/** 和模拟器列表保持一致：工具栏换成返回箭头 + 选择菜单 */
	private void enterSelectionUi(int count) {
		if (toolbar == null) {
			return;
		}
		if (!selectionUiShown) {
			selectionUiShown = true;
			ru.playsoftware.j2meloader.util.Toolbars.enterSelection(toolbar,
					R.menu.online_selection, () -> {
						exitSelection();
						toast(getString(R.string.selection_cancelled));
					});
			selectionBack.setEnabled(true);
			if (searchBox != null) {
				searchBox.setVisibility(View.GONE);
			}
		}
		toolbar.setTitle(getString(R.string.selection_count, count));
	}

	private void leaveSelectionUi() {
		if (!selectionUiShown || toolbar == null) {
			return;
		}
		selectionUiShown = false;
		ru.playsoftware.j2meloader.util.Toolbars.leaveSelection(toolbar,
				R.menu.online_games, R.string.tab_library);
		selectionBack.setEnabled(false);
		if (searchBox != null) {
			searchBox.setVisibility(View.VISIBLE);
		}
		// 兜底：退出多选后整表重绑一次，避免个别行还留着勾选框
		if (adapter != null) {
			adapter.notifyDataSetChanged();
		}
	}

	private void openSource() {
		if (opening) {
			return;
		}
		opening = true;
		progress.setVisibility(View.VISIBLE);
		bg.execute(() -> {
			SourceEngine opened = null;
			try {
				Context app = requireContext().getApplicationContext();
				Sources.Config config = SourceStore.active(app);
				Set<String> hosts = new HashSet<>(Arrays.asList(config.hosts));
				File script = SourceStore.scriptFile(app, config);
				opened = SourceEngine.open(script, hosts, CALL_TIMEOUT_MS, app, config.id);
				final SourceEngine ready = opened;
				final String base = config.base;
				final String sourceId = config.id;
				final long mtime = script.lastModified();
				post(() -> {
					opening = false;
					progress.setVisibility(View.GONE);
					engine = ready;
					baseUrl = base;
					activeSourceId = sourceId;
					activeSourceMtime = mtime;
					category = null;
					loadCategories();
					loadPage(1, true);
				});
			} catch (Exception e) {
				if (opened != null) {
					opened.close();
				}
				final String reason = String.valueOf(e.getMessage());
				post(() -> {
					opening = false;
					progress.setVisibility(View.GONE);
					showError(getString(R.string.online_source_unavailable, reason), true);
				});
			}
		});
	}

	private void loadPage(final int target, final boolean reset) {
		if (engine == null) {
			return;
		}
		if (loading) {
			// 切分类/改关键词时正在请求：等这次结束再重来，避免列表还停在旧分类
			if (reset) {
				pendingReset = true;
			}
			return;
		}
		if (!hasMore && !reset) {
			return;
		}
		loading = true;
		progress.setVisibility(View.VISIBLE);
		final String kw = keyword;
		final String cat = category;
		final String sourceId = activeSourceId == null ? SOURCE_ID : activeSourceId;
		final String cacheKey = OnlineCache.searchKey(sourceId, cat, kw, target);
		if (reset) {
			OnlineCache.CachedSearch cached = OnlineCache.cachedSearchResult(requireContext(), cacheKey);
			if (cached != null) {
				adapter.submit(cached.items);
				empty.setVisibility(View.GONE);
				page = target;
				hasMore = cached.hasMore;
				showingCache = true;
			}
		}
		final android.content.Context appContext = requireContext().getApplicationContext();
		bg.execute(() -> {
			try {
				SearchResult result = engine.search(kw, target, PAGE_SIZE, cat);
				final List<OnlineGame> items = result.items == null
						? new ArrayList<>() : new ArrayList<>(result.items);
				final boolean more = result.hasMore();
				post(() -> {
					loading = false;
					page = target;
					hasMore = more;
					if (pendingReset) {
						pendingReset = false;
						// 先收掉这一轮的进度圈，否则切换分类时会一直转
						progress.setVisibility(View.GONE);
						loadPage(1, true);
						return;
					}
					progress.setVisibility(View.GONE);
					showingCache = false;
					OnlineCache.putSearch(appContext, cacheKey, items, more);
					if (reset) {
						adapter.submit(items);
					} else {
						adapter.append(items);
					}
					if (adapter.size() == 0) {
						showError(getString(R.string.online_empty), false);
					} else {
						empty.setVisibility(View.GONE);
					}
				});
			} catch (Exception e) {
				post(() -> {
					loading = false;
					progress.setVisibility(View.GONE);
					if (showingCache && adapter.size() > 0) {
						toast(getString(R.string.online_cache_offline));
					} else {
						toast(getString(R.string.online_loading_failed, String.valueOf(e.getMessage())));
					}
				});
			}
		});
	}

	// ---- 分类 ----

	private void loadCategories() {
		if (engine == null) {
			return;
		}
		categoryRootScroll.setVisibility(View.GONE);
		categoryChildScroll.setVisibility(View.GONE);
		final android.content.Context appContext = requireContext().getApplicationContext();
		final String key = OnlineCache.categoriesKey(
				activeSourceId == null ? SOURCE_ID : activeSourceId, "");
		final List<OnlineCategory> cached = OnlineCache.cachedCategories(appContext, key);
		if (cached != null) {
			populateRoot(cached);
		}
		engineWorker(() -> {
			try {
				List<OnlineCategory> roots = engine.categories("");
				OnlineCache.putCategories(appContext, key, roots);
				post(() -> populateRoot(roots));
			} catch (Exception e) {
				post(() -> {
					if (cached == null) {
						toast(getString(R.string.online_categories_failed,
								String.valueOf(e.getMessage())));
					}
				});
			}
		});
	}

	private void populateRoot(List<OnlineCategory> roots) {
		if (categoryRoot == null) {
			return;
		}
		categoryRoot.removeAllViews();
		if (roots == null || roots.isEmpty()) {
			categoryRootScroll.setVisibility(View.GONE);
			return;
		}
		categoryRoot.addView(chip(getString(R.string.online_categories_all), null, true));
		for (OnlineCategory item : roots) {
			categoryRoot.addView(chip(item.shortName(), item, false));
		}
		categoryRootScroll.setVisibility(View.VISIBLE);
	}

	private void onRootChipChecked(List<Integer> checkedIds) {
		if (checkedIds == null || checkedIds.isEmpty() || adapter == null) {
			return;
		}
		Object tag = categoryRoot.findViewById(checkedIds.get(0)).getTag();
		if (!(tag instanceof OnlineCategory)) {
			// "全部"
			category = null;
			categoryChild.removeAllViews();
			categoryChildScroll.setVisibility(View.GONE);
			keyword = input.getText() == null ? "" : input.getText().toString().trim();
			loadPage(1, true);
			return;
		}
		OnlineCategory selected = (OnlineCategory) tag;
		category = selected.path;
		keyword = input.getText() == null ? "" : input.getText().toString().trim();
		if (selected.hasChildren) {
			loadChildren(selected);
		} else {
			categoryChild.removeAllViews();
			categoryChildScroll.setVisibility(View.GONE);
		}
		loadPage(1, true);
	}

	private void loadChildren(OnlineCategory parent) {
		final android.content.Context appContext = requireContext().getApplicationContext();
		final String key = OnlineCache.categoriesKey(
				activeSourceId == null ? SOURCE_ID : activeSourceId, parent.path);
		final List<OnlineCategory> cached = OnlineCache.cachedCategories(appContext, key);
		if (cached != null && !cached.isEmpty()) {
			categoryChild.removeAllViews();
			categoryChild.addView(chip(getString(R.string.online_categories_all), parent, true));
			for (OnlineCategory item : cached) {
				categoryChild.addView(chip(item.shortName(), item, false));
			}
			categoryChildScroll.setVisibility(View.VISIBLE);
		}
		engineWorker(() -> {
			try {
				List<OnlineCategory> children = engine.categories(parent.path);
				OnlineCache.putCategories(appContext, key, children);
				post(() -> {
					categoryChild.removeAllViews();
					if (children == null || children.isEmpty()) {
						categoryChildScroll.setVisibility(View.GONE);
						return;
					}
					categoryChild.addView(chip(getString(R.string.online_categories_all), parent, true));
					for (OnlineCategory item : children) {
						categoryChild.addView(chip(item.shortName(), item, false));
					}
					categoryChildScroll.setVisibility(View.VISIBLE);
				});
			} catch (Exception e) {
				post(() -> toast(getString(R.string.online_categories_failed,
						String.valueOf(e.getMessage()))));
			}
		});
	}

	private void onChildChipChecked(List<Integer> checkedIds) {
		if (checkedIds == null || checkedIds.isEmpty()) {
			return;
		}
		Object tag = categoryChild.findViewById(checkedIds.get(0)).getTag();
		if (tag instanceof OnlineCategory) {
			category = ((OnlineCategory) tag).path;
		}
		keyword = input.getText() == null ? "" : input.getText().toString().trim();
		loadPage(1, true);
	}

	private Chip chip(String label, @Nullable OnlineCategory value, boolean checked) {
		Chip chip = (Chip) LayoutInflater.from(requireContext())
				.inflate(R.layout.chip_filter, null, false);
		chip.setText(label);
		chip.setTag(value);
		chip.setChecked(checked);
		return chip;
	}

	private void engineWorker(Runnable task) {
		bg.execute(task);
	}

	/**
	 * 空态/错误态统一成一个 M3 卡片区：主文案 + 可选重试按钮。
	 */
	private void showError(String message, boolean retryable) {
		if (empty == null) {
			return;
		}
		ru.playsoftware.j2meloader.util.Toolbars.setEmptyText(empty, message);
		emptyAction.setVisibility(retryable ? View.VISIBLE : View.GONE);
		emptyAction.setOnClickListener(retryable ? v -> {
			empty.setVisibility(View.GONE);
			openSource();
		} : null);
		empty.setVisibility(View.VISIBLE);
	}

	private void post(Runnable action) {
		if (!isAdded()) {
			return;
		}
		requireActivity().runOnUiThread(() -> {
			if (isAdded() && getView() != null) {
				action.run();
			}
		});
	}

	// ---- OnlineGamesAdapter.Callback ----

	@Override
	public void onDownload(OnlineGame game) {
		try {
			DownloadRecord record = OnlineInstaller.enqueue(requireContext(), game, baseUrl);
			adapter.setState(record);
			installer.scheduleFlush();
		} catch (Exception e) {
			toast(getString(R.string.online_download_failed, String.valueOf(e.getMessage())));
		}
	}

	@Override
	public void onCancel(DownloadRecord record) {
		downloads.cancel(record.id);
	}

	@Override
	public void onLongPress(OnlineGame game) {
		adapter.beginSelection(game.id);
	}

	@Override
	public void onSelectionChanged(int count) {
		if (count > 0) {
			enterSelectionUi(count);
		} else {
			leaveSelectionUi();
		}
	}

	// ---- DownloadCenter.Listener ----

	@Override
	public void onUpdate(DownloadRecord record) {
		adapter.setState(record);
	}

	@Override
	public void onCompleted(DownloadRecord record, File file) {
		adapter.setState(record);
		// 安装弹窗统一交给 InstallCoordinator，等队列空了才弹一次
	}

	private void toast(String message) {
		View root = getView();
		if (root == null) {
			return;
		}
		Snackbar.make(root, message, Snackbar.LENGTH_LONG)
				.setAnchorView(requireActivity().findViewById(R.id.bottom_nav))
				.show();
	}

	@Override
	public void onDestroyView() {
		if (installedPrefs != null && installedListener != null) {
			installedPrefs.unregisterOnSharedPreferenceChangeListener(installedListener);
		}
		installedPrefs = null;
		installedListener = null;
		if (downloads != null) {
			downloads.removeListener(this);
		}
		if (installer != null) {
			installer.stop();
			installer = null;
		}
		if (engine != null) {
			engine.close();
			engine = null;
		}
		ui.removeCallbacksAndMessages(null);
		bg.shutdownNow();
		super.onDestroyView();
	}
}
