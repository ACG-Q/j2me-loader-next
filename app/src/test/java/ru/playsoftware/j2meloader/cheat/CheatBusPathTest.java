package ru.playsoftware.j2meloader.cheat;

import org.junit.After;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * 作弊项路径解析：类 → 若干层引用字段 → 目标字段。
 * 这是「使用」板块改值的基础：书签里存类名 + 路径 + 字段名，运行时再解析到真实对象。
 */
@RunWith(RobolectricTestRunner.class)
public class CheatBusPathTest {

	public static class Inner {
		public int v;
	}

	public static class Holder {
		public Inner inner = new Inner();
		public int coins = 7;
	}

	@After
	public void tearDown() {
		CheatBus.reset();
	}

	@Test
	public void readWriteDirectField() {
		Holder holder = new Holder();
		CheatBus.attach(holder, "g.holder");

		assertEquals("7", CheatBus.readFirst("g.holder", Collections.emptyList(), "coins"));
		assertEquals(1, CheatBus.writeAll("g.holder", Collections.emptyList(), "coins", "999"));
		assertEquals(999, holder.coins);
	}

	@Test
	public void readWriteThroughReferencePath() {
		Holder holder = new Holder();
		CheatBus.attach(holder, "g.holder");

		assertEquals("0", CheatBus.readFirst("g.holder", Collections.singletonList("inner"), "v"));
		assertEquals(1, CheatBus.writeAll("g.holder", Collections.singletonList("inner"), "v", "42"));
		assertEquals(42, holder.inner.v);
		assertEquals("42", CheatBus.readFirst("g.holder", Collections.singletonList("inner"), "v"));
	}

	@Test
	public void writesEveryLiveInstance() {
		Holder a = new Holder();
		Holder b = new Holder();
		CheatBus.attach(a, "g.holder");
		CheatBus.attach(b, "g.holder");

		assertEquals(2, CheatBus.writeAll("g.holder", Collections.emptyList(), "coins", "500"));
		assertEquals(500, a.coins);
		assertEquals(500, b.coins);
	}

	@Test
	public void badPathResolvesToNull() {
		Holder holder = new Holder();
		CheatBus.attach(holder, "g.holder");

		assertNull(CheatBus.readFirst("g.holder", Arrays.asList("nope"), "v"));
		assertEquals(0, CheatBus.writeAll("g.holder", Arrays.asList("nope"), "v", "1"));
		assertNull(CheatBus.readFirst("g.holder", Collections.emptyList(), "nope"));
	}
}
