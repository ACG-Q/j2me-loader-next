package ru.playsoftware.j2meloader.online;

import android.util.Log;

import org.mozilla.javascript.BaseFunction;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;

import java.io.IOException;
import java.net.URL;
import java.util.Collections;
import java.util.Set;

/**
 * 暴露给脚本的 host 对象。能力刻意做小：只能打日志、只能访问白名单域名的 GET 文本。
 * 脚本没有文件系统、没有 java.* 反射（由 SourceEngine 的 ClassShutter 兜底）、
 * 也不能自己下载文件 —— 落盘与安装永远在 Java 侧。
 */
public class JsHostBridge extends ScriptableObject {

	private static final String TAG = "JsHost";
	private static final int NET_TIMEOUT_MS = 15000;
	private static final int MAX_CALLS_PER_RUN = 16;

	private final Set<String> allowedHosts;
	private int remainingCalls = MAX_CALLS_PER_RUN;
	private final android.content.Context appContext;
	private String logSourceId;

	private JsHostBridge(Set<String> allowedHosts, android.content.Context appContext,
						 String logSourceId) {
		this.allowedHosts = allowedHosts;
		this.appContext = appContext;
		this.logSourceId = logSourceId;
	}

	@Override
	public String getClassName() {
		return "Host";
	}

	/** 脚本里 source.id 解析出来后，把后续日志归到它名下 */
	public void setLogSourceId(String id) {
		if (id != null && !id.trim().isEmpty()) {
			this.logSourceId = id;
		}
	}

	private void toLog(String message) {
		if (appContext == null || message == null) {
			return;
		}
		SourceLog.append(appContext, logSourceId, message);
	}

	public static JsHostBridge create(Scriptable scope, Set<String> allowedHosts) {
		return create(scope, allowedHosts, null, null);
	}

	public static JsHostBridge create(Scriptable scope, Set<String> allowedHosts,
									  android.content.Context appContext, String logSourceId) {
		JsHostBridge host = new JsHostBridge(
				allowedHosts == null ? Collections.emptySet() : allowedHosts,
				appContext, logSourceId);
		host.setParentScope(scope);
		host.setPrototype(ScriptableObject.getObjectPrototype(scope));
		// 直接用 JS 函数对象挂属性，不依赖 Rhino 的反射式 defineFunctionProperties：
		// 后者在部分设备/类加载顺序下会解析失败，表现为 "Method \"log\" not found"。
		host.defineProperty("log", new BaseFunction() {
			@Override
			public Object call(Context cx, Scriptable s, Scriptable thisObj, Object[] args) {
				host.log(args.length > 0 ? args[0] : Undefined.instance);
				return Undefined.instance;
			}
		}, ScriptableObject.DONTENUM | ScriptableObject.READONLY);

		host.defineProperty("net", new BaseFunction() {
			@Override
			public Object call(Context cx, Scriptable s, Scriptable thisObj, Object[] args) {
				if (args.length < 1) {
					throw Context.reportRuntimeError("net(url) 需要一个 url");
				}
				try {
					return host.net(Context.toString(args[0]));
				} catch (IOException e) {
					throw Context.throwAsScriptRuntimeEx(e);
				}
			}
		}, ScriptableObject.DONTENUM | ScriptableObject.READONLY);

		// 脚本不能给 host 挂新成员，也不能删掉已有成员
		host.sealObject();
		return host;
	}

	void resetBudget() {
		remainingCalls = MAX_CALLS_PER_RUN;
	}

	public void jsFunction_log(Object value) {
		log(value);
	}

	/**
	 * 同名 Java 方法：某些情况下脚本侧拿到的是 NativeJavaObject 包装（例如脚本把 host
	 * 传进 Java 回调再取回），这时 Rhino 按 JavaMembers 查找名为 log 的方法。
	 * 两个入口都留一份，避免 "Method \"log\" not found in JsHostBridge"。
	 */
	public void log(Object value) {
		String text = Context.toString(value);
		Log.d(TAG, text);
		toLog("[log] " + clip(text, 2000));
	}

	/**
	 * @return 响应正文；非 2xx 或网络异常抛 JS 错误，脚本可用 try/catch 接住
	 */
	public String jsFunction_net(String url) throws IOException {
		return net(url);
	}

	public String net(String url) throws IOException {
		if (url == null || url.isEmpty()) {
			toLog("[net] 空 url");
			throw new IOException("empty url");
		}
		if (remainingCalls-- <= 0) {
			toLog("[net] 请求次数超限，拒绝: " + clip(url, 400));
			throw new IOException("单次运行网络请求次数超过 " + MAX_CALLS_PER_RUN);
		}
		if (!isAllowed(url)) {
			toLog("[net] 域名不在白名单，拒绝: " + clip(url, 400));
			throw new IOException("域名不在白名单: " + url);
		}
		long start = android.os.SystemClock.elapsedRealtime();
		try {
			String body = Http.getText(url, NET_TIMEOUT_MS);
			toLog("[net] 200 " + clip(url, 500) + "  →  " + (body == null ? 0 : body.length())
					+ " chars, " + (android.os.SystemClock.elapsedRealtime() - start) + "ms");
			return body;
		} catch (IOException e) {
			toLog("[net] 失败 " + clip(url, 500) + "  →  " + e.getMessage()
					+ ", " + (android.os.SystemClock.elapsedRealtime() - start) + "ms");
			throw e;
		}
	}

	private static String clip(String text, int max) {
		if (text == null) {
			return "";
		}
		return text.length() <= max ? text : text.substring(0, max) + "…";
	}

	private boolean isAllowed(String url) {
		if (allowedHosts.isEmpty()) {
			return false;
		}
		String host;
		try {
			host = new URL(url).getHost();
		} catch (Exception e) {
			return false;
		}
		if (host == null) {
			return false;
		}
		host = host.toLowerCase();
		for (String allowed : allowedHosts) {
			String a = allowed.toLowerCase();
			if (host.equals(a) || host.endsWith('.' + a)) {
				return true;
			}
		}
		return false;
	}
}
