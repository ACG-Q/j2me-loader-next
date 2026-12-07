package ru.playsoftware.j2meloader.online;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * 真机上报过「源脚本不可用：Method "log" not found in JsHostBridge」，
 * 这里把最小脚本跑一遍，确保 host.log / host.net 都能从 JS 侧解析到。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = android.app.Application.class)
public class HostBridgeTest {

	private File script(String body) throws Exception {
		File f = File.createTempFile("src", ".js");
		try (FileOutputStream fos = new FileOutputStream(f)) {
			fos.write(body.getBytes(StandardCharsets.UTF_8));
		}
		f.deleteOnExit();
		return f;
	}

	@Test
	public void hostLogIsCallable() throws Exception {
		File f = script("var source = { search: function (kw, page, size) {"
				+ " host.log('kw=' + kw);"
				+ " return { total: 1, page: page, pageSize: size, items: [] }; } };");
		SourceEngine engine = SourceEngine.open(f, Collections.singleton("example.com"), 5000);
		SearchResult result = engine.search("三国", 1, 24);
		engine.close();
		assertNotNull(result);
		assertEquals(1, result.total);
	}

	/** 真机上 Rhino 初始化 E4X 会因 DocumentBuilderFactory 不支持安全特性而直接失败，这里确认已关掉 */
	@Test
	public void e4xIsDisabled() throws Exception {
		File f = script("if (typeof XML !== 'undefined') { throw new Error('E4X still enabled'); }"
				+ "var source = { search: function (kw, page, size) {"
				+ " return { total: 0, page: page, pageSize: size, items: [] }; } };");
		SourceEngine engine = SourceEngine.open(f, Collections.singleton("example.com"), 5000);
		engine.close();
	}

	@Test
	public void bundledSourceLoads() throws Exception {
		File f = new File("src/main/assets/sources/iwkk.js");
		SourceEngine engine = SourceEngine.open(f, Collections.singleton("java.iwkk.cn"), 8000);
		engine.close();
	}
}
