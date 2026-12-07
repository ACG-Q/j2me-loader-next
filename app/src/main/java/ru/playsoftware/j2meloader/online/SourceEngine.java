package ru.playsoftware.j2meloader.online;

import android.util.Log;

import com.google.gson.Gson;

import org.mozilla.javascript.ClassShutter;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeJSON;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import androidx.annotation.Nullable;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Rhino 沙箱封装。
 *
 * 线程模型：Rhino 的 Context 是线程绑定的，所以引擎独占一条单线程 executor，
 * 脚本只初始化一次、复用同一个 scope，所有调用都投递到这条线程上串行执行。
 * 主线程绝不直接触碰 Context。
 *
 * 隔离手段：
 * 1) ClassShutter 全部返回 false —— 脚本看不到任何 java.* / Packages / getClass 反射入口；
 * 2) 解释模式 + 指令计数观察器 —— 死循环会被按时限打断；
 * 3) Future.get 超时兜底；
 * 4) 网络能力只在 JsHostBridge 里，且限白名单域名与调用次数。
 */
public final class SourceEngine implements Closeable {

	private static final String TAG = "SourceEngine";
	private static final Gson GSON = new Gson();

	private final ExecutorService worker;
	private final Scriptable scope;
	private final JsHostBridge host;
	private final Function fnSearch;
	@Nullable
	private final Function fnCategories;
	private final String sourceId;
	private final String sourceName;
	private final String sourceBase;
	private final int callTimeoutMs;
	private final android.content.Context appContext;
	private final String logSourceId;

	private SourceEngine(ExecutorService worker, Scriptable scope, JsHostBridge host,
						 Function fnSearch, @Nullable Function fnCategories,
						 String sourceId, String sourceName, String sourceBase, int callTimeoutMs,
						 android.content.Context appContext, String logSourceId) {
		this.worker = worker;
		this.scope = scope;
		this.host = host;
		this.fnSearch = fnSearch;
		this.fnCategories = fnCategories;
		this.sourceId = sourceId;
		this.sourceName = sourceName;
		this.sourceBase = sourceBase;
		this.callTimeoutMs = callTimeoutMs;
		this.appContext = appContext;
		this.logSourceId = logSourceId;
	}

	/** 把脚本调试信息写进 SourceLog（日志页能直接看到） */
	private void toLog(String message) {
		SourceLog.append(appContext, logSourceId, message);
	}

	public static SourceEngine open(final File script, final Set<String> allowedHosts,
									final int callTimeoutMs) throws IOException {
		return open(script, allowedHosts, callTimeoutMs, null, null);
	}

	/**
	 * @param appContext   用于把 host.log / 网络请求写进脚本日志，可为 null
	 * @param logSourceId  日志归属的源 id，可为 null（默认用脚本文件名）
	 */
	public static SourceEngine open(final File script, final Set<String> allowedHosts,
									final int callTimeoutMs,
									final android.content.Context appContext,
									final String logSourceId) throws IOException {
		ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "js-source");
			t.setDaemon(true);
			return t;
		});
		try {
			Future<SourceEngine> init = worker.submit(() -> {
				SandboxFactory factory = new SandboxFactory(Long.MAX_VALUE);
				Context cx = factory.enterContext();
				try {
					ScriptableObject scope = cx.initStandardObjects();
					String hint = logSourceId;
					if (hint == null) {
						hint = script.getName();
						if (hint.toLowerCase().endsWith(".js")) {
							hint = hint.substring(0, hint.length() - 3);
						}
					}
					JsHostBridge host = JsHostBridge.create(scope, allowedHosts, appContext, hint);
					ScriptableObject.putProperty(scope, "host", host);

					try (InputStreamReader reader = new InputStreamReader(
							new FileInputStream(script), StandardCharsets.UTF_8)) {
						cx.evaluateReader(scope, reader, script.getName(), 1, null);
					}

					Object source = ScriptableObject.getProperty(scope, "source");
					if (!(source instanceof Scriptable)) {
						throw new IOException("脚本必须定义 source 对象: " + script.getName());
					}
					Object search = ScriptableObject.getProperty((Scriptable) source, "search");
					if (!(search instanceof Function)) {
						throw new IOException("source 必须实现 search(keyword, page, pageSize)");
					}
					String id = strProperty((Scriptable) source, "id");
					if (host != null && id != null && !id.isEmpty()) {
						host.setLogSourceId(id);
					}
					String name = strProperty((Scriptable) source, "name");
					String base = strProperty((Scriptable) source, "base");
					Object categories = ScriptableObject.getProperty((Scriptable) source, "categories");
					Function fnCategories = categories instanceof Function ? (Function) categories : null;
					// 初始化完成后再封口，避免脚本运行期往全局作用域塞东西
					scope.sealObject();
					String hintId = (id != null && !id.isEmpty()) ? id
							: (logSourceId != null ? logSourceId : script.getName());
					SourceLog.append(appContext, hintId, "[open] 载入 " + script.getName()
							+ " · source.id=" + id + " base=" + base);
					return new SourceEngine(worker, scope, host, (Function) search, fnCategories,
							id, name, base, callTimeoutMs, appContext, hintId);
				} finally {
					Context.exit();
				}
			});
			return init.get(15, TimeUnit.SECONDS);
		} catch (ExecutionException e) {
			worker.shutdownNow();
			Throwable cause = e.getCause();
			String msg = cause != null ? cause.getMessage() : e.getMessage();
			throw new IOException(msg, cause != null ? cause : e);
		} catch (Exception e) {
			worker.shutdownNow();
			throw new IOException("脚本初始化失败: " + e.getMessage(), e);
		}
	}

	/** 脚本里 source.id / name / base 的声明值，用于自动生成源配置 */
	public String sourceId() {
		return sourceId;
	}

	public String sourceName() {
		return sourceName;
	}

	public String sourceBase() {
		return sourceBase;
	}

	private static String strProperty(Scriptable source, String key) {
		Object value = ScriptableObject.getProperty(source, key);
		if (value == null || value instanceof Undefined || value == Scriptable.NOT_FOUND) {
			return null;
		}
		String text = Context.toString(value);
		return text == null || text.isEmpty() ? null : text;
	}

	public SearchResult search(final String keyword, final int page, final int pageSize)
			throws SourceException {
		return search(keyword, page, pageSize, null);
	}

	/** category 为 null/空表示全站 */
	public SearchResult search(final String keyword, final int page, final int pageSize,
							   @Nullable final String category) throws SourceException {
		toLog("[search] keyword=" + keyword + " page=" + page + " size=" + pageSize
				+ " category=" + category);
		try {
			SearchResult result = searchInternal(keyword, page, pageSize, category);
			toLog("[search] → " + (result.items == null ? 0 : result.items.size())
					+ " 条, total=" + result.total);
			return result;
		} catch (SourceException e) {
			toLog("[error] search: " + e.getMessage());
			throw e;
		}
	}

	private SearchResult searchInternal(final String keyword, final int page, final int pageSize,
										@Nullable final String category) throws SourceException {
		return callOnWorker(() -> {
			SandboxFactory factory = new SandboxFactory(
					System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(callTimeoutMs));
			Context cx = factory.enterContext();
			try {
				host.resetBudget();
				Object[] args = {keyword == null ? "" : keyword, page, pageSize,
						category == null ? "" : category};
				Object result = fnSearch.call(cx, fnSearch.getParentScope(), scope, args);
				if (result == null || result instanceof Undefined) {
					return SearchResult.empty(page, pageSize);
				}
				Object json = NativeJSON.stringify(cx, scope, result, null, null);
				String text = Context.toString(json);
				SearchResult parsed = GSON.fromJson(text, SearchResult.class);
				if (parsed == null || parsed.items == null) {
					return SearchResult.empty(page, pageSize);
				}
				return parsed;
			} finally {
				Context.exit();
			}
		});
	}

	/** 分类列表；脚本没实现 categories() 时返回空表 */
	public List<OnlineCategory> categories(final String parent) throws SourceException {
		if (fnCategories == null) {
			return Collections.emptyList();
		}
		toLog("[categories] parent=" + parent);
		try {
			List<OnlineCategory> result = categoriesInternal(parent);
			toLog("[categories] → " + result.size() + " 个");
			return result;
		} catch (SourceException e) {
			toLog("[error] categories: " + e.getMessage());
			throw e;
		}
	}

	private List<OnlineCategory> categoriesInternal(final String parent) throws SourceException {
		return callOnWorker(() -> {
			SandboxFactory factory = new SandboxFactory(
					System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(callTimeoutMs));
			Context cx = factory.enterContext();
			try {
				host.resetBudget();
				Object[] args = {parent == null ? "" : parent};
				Object result = fnCategories.call(cx, fnCategories.getParentScope(), scope, args);
				if (result == null || result instanceof Undefined) {
					return Collections.emptyList();
				}
				Object json = NativeJSON.stringify(cx, scope, result, null, null);
				String text = Context.toString(json);
				OnlineCategory[] parsed = GSON.fromJson(text, OnlineCategory[].class);
				if (parsed == null) {
					return Collections.emptyList();
				}
				return new java.util.ArrayList<>(java.util.Arrays.asList(parsed));
			} finally {
				Context.exit();
			}
		});
	}

	public List<OnlineGame> list(String keyword, int page, int pageSize) throws SourceException {
		SearchResult r = search(keyword, page, pageSize);
		return r.items == null ? Collections.emptyList() : r.items;
	}

	private <T> T callOnWorker(Callable<T> task) throws SourceException {
		Future<T> future = worker.submit(task);
		try {
			return future.get(callTimeoutMs + 2000L, TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			future.cancel(true);
			throw new SourceException("脚本执行超时（" + callTimeoutMs + "ms）", e);
		} catch (ExecutionException e) {
			Throwable cause = e.getCause();
			toLog("[error] " + (cause == null ? e.toString() : cause.toString()));
			throw new SourceException(cause == null ? e.toString() : cause.getMessage(), cause);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new SourceException("已中断", e);
		}
	}

	@Override
	public void close() {
		worker.shutdownNow();
	}

	/**
	 * 解释模式 + 指令计数，用于打断死循环。Rhino 官方要求的组合：
	 * setOptimizationLevel(-1) + setGenerateObserverCount(true) + threshold。
	 */
	private static final class SandboxFactory extends ContextFactory {

		private final long deadlineNanos;

		SandboxFactory(long deadlineNanos) {
			this.deadlineNanos = deadlineNanos;
		}

		@Override
		protected Context makeContext() {
			Context cx = super.makeContext();
			cx.setLanguageVersion(Context.VERSION_ES6);
			cx.setOptimizationLevel(-1);
			cx.setGenerateObserverCount(true);
			cx.setInstructionObserverThreshold(20000);
			// 所有 Java 类对脚本不可见
			cx.setClassShutter(ClassShutterBlock.INSTANCE);
			return cx;
		}

		/**
		 * 关掉 E4X：Rhino 初始化 XML 支持时会对 DocumentBuilderFactory 设置 FEATURE_SECURE_PROCESSING，
		 * Android 的实现不支持这个特性，直接抛
		 * "XML parser (DocumentBuilderFactory) cannot be securely configured."，整个源脚本都起不来。
		 * 我们的源脚本只用 JSON，不需要 E4X。
		 */
		@Override
		protected boolean hasFeature(Context cx, int featureIndex) {
			if (featureIndex == Context.FEATURE_E4X) {
				return false;
			}
			return super.hasFeature(cx, featureIndex);
		}

		@Override
		protected void observeInstructionCount(Context cx, int instructionCount) {
			if (System.nanoTime() > deadlineNanos) {
				throw new Error("脚本执行超时");
			}
		}
	}

	private static final class ClassShutterBlock implements ClassShutter {
		static final ClassShutterBlock INSTANCE = new ClassShutterBlock();

		@Override
		public boolean visibleToScripts(String fullClassName) {
			Log.w(TAG, "blocked java access: " + fullClassName);
			return false;
		}
	}

	public static class SourceException extends Exception {
		public SourceException(String message, Throwable cause) {
			super(message, cause);
		}
	}
}
