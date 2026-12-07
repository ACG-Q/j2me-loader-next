package ru.playsoftware.j2meloader.online;

import com.google.gson.Gson;

import org.junit.Test;

import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * 回归测试：站点路径是「已编码」的，任何一次重复编码都会让 jar 下载 404。
 * 这个用例的目的不是测 resolve 本身，而是把"错误写法长什么样"固化下来。
 */
public class UrlResolutionTest {

	private static final String BASE = "https://java.iwkk.cn";

	private static final String JAR_PATH =
			"/jar/%E2%99%A8%EF%B8%8F7723%E5%88%86%E7%B1%BB%E5%AE%8C%E6%95%B4%E7%89%88%2F"
					+ "%E7%9B%8A%E6%99%BA%2F%E2%80%9C%E7%8E%A9%E2%80%9D%E8%9B%8B%E9%80%9A%E7%94%A8%E7%89%88%2F"
					+ "%E8%AF%BA%E5%9F%BA%E4%BA%9A%20N70%E7%B3%BB%E5%88%97(176%C3%97208).jar";

	@Test
	public void resolveKeepsEncodedPathUntouched() {
		String url = Http.resolve(BASE, JAR_PATH);
		assertEquals(BASE + JAR_PATH, url);
		assertTrue(url.contains("%E2%99%A8"));      // 原始编码还在
		assertFalse(url.contains("%25E2%25%99"));    // 没有二次编码
		assertTrue(url.contains("(176%C3%97208)")); // 括号与 × 保持原样
	}

	@Test
	public void doubleEncodingIsExactlyTheBug() throws Exception {
		String wrong = BASE + URLEncoder.encode(JAR_PATH, "UTF-8");
		assertTrue(wrong.contains("%25E2%2599%25A8"));      // % 被编码成 %25，整段路径失真
		assertFalse(wrong.contains(JAR_PATH));
		assertNotEquals(Http.resolve(BASE, JAR_PATH), wrong);
	}

	@Test
	public void javaNetUrlPreservesRawPath() throws Exception {
		URL u = new URL(Http.resolve(BASE, JAR_PATH));
		assertEquals(JAR_PATH, new URI(u.toString()).getRawPath());
		assertEquals("java.iwkk.cn", u.getHost());
	}

	@Test
	public void absoluteUrlPassesThrough() {
		String icon = "https://java.iwkk.cn/generated/icons/6b77141f.png";
		assertEquals(icon, Http.resolve(BASE, icon));
	}

	@Test
	public void slashIsNotDoubled() {
		assertEquals(BASE + "/jar/a.jar", Http.resolve(BASE + "/", "/jar/a.jar"));
		assertEquals(BASE + "/api/games", Http.resolve(BASE, "api/games"));
	}

	@Test
	public void gsonParsesNormalizedPayload() {
		String json = "{\"total\":14519,\"page\":1,\"pageSize\":24,\"items\":[{"
				+ "\"id\":\"268543\",\"title\":\"“玩”蛋通用版\",\"vendor\":\"NewGround\","
				+ "\"version\":\"1.0\",\"mainClass\":\"EggsMIDlet\","
				+ "\"icon\":\"https://java.iwkk.cn/generated/icons/6b77.png\","
				+ "\"jar\":\"" + BASE + JAR_PATH + "\","
				+ "\"rawPath\":\"♨️7723分类完整版/益智/“玩”蛋通用版/诺基亚 N70系列(176×208).jar\"}]}";
		SearchResult r = new Gson().fromJson(json, SearchResult.class);
		assertNotNull(r.items);
		assertEquals(1, r.items.size());
		OnlineGame g = r.items.get(0);
		assertEquals(268543L, g.stableId());
		assertEquals(BASE + JAR_PATH, g.jarUrl);
		assertTrue(g.rawPath.contains("♨️"));      // 中文/emoji 正常
		assertTrue(r.hasMore());
	}

	@Test
	public void stableIdFallsBackWhenIdMissing() {
		OnlineGame a = new OnlineGame();
		a.title = "某游戏";
		a.mainClass = "Main";
		OnlineGame b = new OnlineGame();
		b.title = "某游戏";
		b.mainClass = "Main";
		assertEquals(a.stableId(), b.stableId());
	}
}
