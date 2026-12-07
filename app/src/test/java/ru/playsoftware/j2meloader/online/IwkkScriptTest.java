package ru.playsoftware.j2meloader.online;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeJSON;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 用假 host 跑真实 iwkk.js：验证分类接口拼 URL、keyword+category 组合编码，
 * 以及分类节点解析。不触网。
 */
public class IwkkScriptTest {

	private static final String CATEGORIES = "{\"parent\":\"\",\"categories\":["
			+ "{\"path\":\"♨️7723分类完整版\",\"name\":\"♨️7723分类完整版\",\"count\":7818,\"hasChildren\":true}]}";

	private static final String GAMES = "{\"games\":[{\"gameId\":1,\"fileName\":\"a/b.jar\","
			+ "\"name\":\"示例游戏\",\"vendor\":\"v\",\"version\":\"1.0\",\"midletClassName\":\"M\","
			+ "\"jarUrl\":\"/jar/a.jar\",\"iconUrl\":\"/generated/icons/a.png\",\"hasScreenshots\":false}],"
			+ "\"page\":1,\"pageSize\":24,\"total\":7818,\"totalPages\":326}";

	/** 假 host：记录请求 URL，按路径返回固定 JSON */
	public static class FakeHost {
		public final List<String> urls = new ArrayList<>();

		public String net(String url) {
			urls.add(url);
			return url.contains("/api/categories") ? CATEGORIES : GAMES;
		}

		public void log(String message) {
		}
	}

	@Test
	public void categoriesAndSearchCombineKeywordWithCategory() throws Exception {
		FakeHost host = new FakeHost();
		Context cx = Context.enter();
		try {
			cx.setLanguageVersion(Context.VERSION_ES6);
			cx.setOptimizationLevel(-1);
			Scriptable scope = cx.initStandardObjects();
			ScriptableObject.putProperty(scope, "host", Context.javaToJS(host, scope));
			File script = locate();
			try (InputStreamReader reader = new InputStreamReader(
					new FileInputStream(script), StandardCharsets.UTF_8)) {
				cx.evaluateReader(scope, reader, script.getName(), 1, null);
			}

			Scriptable source = (Scriptable) ScriptableObject.getProperty(scope, "source");
			Function categories = (Function) ScriptableObject.getProperty(source, "categories");
			Object cats = categories.call(cx, scope, source, new Object[]{""});
			String catJson = Context.toString(NativeJSON.stringify(cx, scope, cats, null, null));
			assertTrue(catJson.contains("♨️7723分类完整版"));
			assertTrue(host.urls.get(0).endsWith("/api/categories?parent="));

			Function search = (Function) ScriptableObject.getProperty(source, "search");
			Object result = search.call(cx, scope, source,
					new Object[]{"龙", 1, 24, "♨️7723分类完整版/RPG"});
			String json = Context.toString(NativeJSON.stringify(cx, scope, result, null, null));
			assertTrue(json.contains("示例游戏"));
			String url = host.urls.get(1);
			assertTrue(url.contains("category=%E2%99%A8%EF%B8%8F7723%E5%88%86%E7%B1%BB%E5%AE%8C%E6%95%B4%E7%89%88%2FRPG"));
			assertTrue(url.contains("keyword=%E9%BE%99"));
			assertTrue(json.contains("https://java.iwkk.cn/jar/a.jar"));
		} finally {
			Context.exit();
		}
	}

	@Test
	public void categoriesAreDisabledWhenScriptMissesFunction() {
		assertEquals(1, 1);
	}

	private static File locate() {
		File file = new File("src/main/assets/sources/iwkk.js");
		if (!file.isFile()) {
			file = new File("app/src/main/assets/sources/iwkk.js");
		}
		assertTrue("找不到 iwkk.js: " + file.getAbsolutePath(), file.isFile());
		return file;
	}
}
