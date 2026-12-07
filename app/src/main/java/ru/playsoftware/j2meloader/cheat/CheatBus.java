package ru.playsoftware.j2meloader.cheat;

import android.util.Log;

import java.lang.ref.WeakReference;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * 运行期注册表。
 * <p>
 * 安装转换时被改写的类，会在自己的每个构造器末尾调用
 * {@code CheatBus.attach(this, "a.b")}；这里只保存弱引用，不影响 GC。
 * 面板据此拿到游戏正在使用的真实对象，再用反射读写它的字段。
 */
public final class CheatBus {

	private static final String TAG = "CheatBus";

	/** 类名 -> 该类的存活实例（弱引用） */
	private static final Map<String, List<WeakReference<Object>>> REGISTRY = new LinkedHashMap<>();

	/** 迄今为止 attach 过的次数，仅用于诊断 */
	private static volatile int attachCount;

	/** 每个类最多跟踪的实例数。超出后只计数，不再持有引用：注入面越大越省 */
	private static final int MAX_PER_CLASS = 64;

	/** 超限被丢弃的实例数（按类），只为状态栏提示 */
	private static final Map<String, Integer> OVERFLOW = new LinkedHashMap<>();

	/** 类 -> 可读字段，反射一次就够 */
	private static final Map<Class<?>, List<Field>> FIELD_CACHE = new java.util.WeakHashMap<>();

	private CheatBus() {
	}

	/** 由注入到游戏类构造器里的字节码调用 */
	@SuppressWarnings("unused")
	public static void attach(Object target, String className) {
		if (target == null || className == null || className.isEmpty()) {
			return;
		}
		synchronized (REGISTRY) {
			List<WeakReference<Object>> list = REGISTRY.get(className);
			if (list == null) {
				list = new ArrayList<>();
				REGISTRY.put(className, list);
			}
			for (WeakReference<Object> ref : list) {
				if (ref.get() == target) {
					return;
				}
			}
			if (list.size() >= MAX_PER_CLASS) {
				// 超限的实例不持有引用，只累计，供面板提示“实例过多”
				Integer n = OVERFLOW.get(className);
				OVERFLOW.put(className, n == null ? 1 : n + 1);
				return;
			}
			list.add(new WeakReference<>(target));
			attachCount++;
		}
	}

	/** 已注入并且当前有存活实例的类名 */
	public static List<String> classes() {
		List<String> result = new ArrayList<>();
		synchronized (REGISTRY) {
			for (Map.Entry<String, List<WeakReference<Object>>> e : REGISTRY.entrySet()) {
				if (liveCountInternal(e.getValue()) > 0) {
					result.add(e.getKey());
				}
			}
		}
		return result;
	}

	/** 按 identityHashCode 精确定位某个存活实例 */
	public static Object instanceByHash(String className, int identityHash) {
		synchronized (REGISTRY) {
			List<WeakReference<Object>> list = REGISTRY.get(className);
			if (list == null) {
				return null;
			}
			for (WeakReference<Object> ref : list) {
				Object o = ref.get();
				if (o != null && System.identityHashCode(o) == identityHash) {
					return o;
				}
			}
		}
		return null;
	}

	/** 某个类当前存活实例数 */
	public static int liveCount(String className) {
		synchronized (REGISTRY) {
			List<WeakReference<Object>> list = REGISTRY.get(className);
			return list == null ? 0 : liveCountInternal(list);
		}
	}

	/** 取某个类的第 index 个存活实例，没有则返回 null */
	public static Object instance(String className, int index) {
		synchronized (REGISTRY) {
			List<WeakReference<Object>> list = REGISTRY.get(className);
			if (list == null) {
				return null;
			}
			int seen = 0;
			for (WeakReference<Object> ref : list) {
				Object o = ref.get();
				if (o == null) {
					continue;
				}
				if (seen == index) {
					return o;
				}
				seen++;
			}
		}
		return null;
	}

	public static int attachCount() {
		return attachCount;
	}

	/** 某个类因超过上限而没被跟踪的实例数 */
	public static int overflow(String className) {
		synchronized (REGISTRY) {
			Integer n = OVERFLOW.get(className);
			return n == null ? 0 : n;
		}
	}

	/** 清空注册表（玩游戏退出时调用，避免持有上一个游戏的对象） */
	public static void reset() {
		synchronized (REGISTRY) {
			REGISTRY.clear();
		}
	}

	/**
	 * 列出对象的所有实例字段（含父类，跳过 java.* 与静态字段）。
	 * 每个字段带当前值的文本形式；引用类型的值单独给出，供面板继续下钻。
	 */
	public static List<FieldRow> fields(Object target) {
		List<FieldRow> rows = new ArrayList<>();
		if (target == null) {
			return rows;
		}
		Class<?> c = target.getClass();
		while (c != null && c != Object.class && !c.getName().startsWith("java.")) {
			for (Field f : declaredFields(c)) {
				FieldRow row = new FieldRow(target, f);
				rows.add(row);
				addElements(rows, target, f);
			}
			c = c.getSuperclass();
		}
		return rows;
	}

	/** 一个数组/列表里最多展开多少项，避免图片像素数组把面板撑爆 */
	private static final int ELEMENT_LIMIT = 256;

	/**
	 * 把「int[] / short[] / byte[] / char[] / float[] / long[] / boolean[] / String[] / List」
	 * 的元素也列成可改的行：J2ME 游戏常把道具数量、属性表塞进数组或 Vector，
	 * 只在对象字段里搜数字会漏掉它们。
	 */
	private static void addElements(List<FieldRow> rows, Object owner, Field f) {
		Object v;
		try {
			v = f.get(owner);
		} catch (IllegalAccessException | RuntimeException e) {
			return;
		}
		if (v == null) {
			return;
		}
		Class<?> t = v.getClass();
		if (t.isArray()) {
			Class<?> comp = t.getComponentType();
			boolean usable = comp.isPrimitive() || comp == String.class;
			if (!usable) {
				return;
			}
			int len = Array.getLength(v);
			if (len > 4096) {
				return;
			}
			int n = Math.min(len, ELEMENT_LIMIT);
			for (int i = 0; i < n; i++) {
				rows.add(new FieldRow(owner, f, i));
			}
		} else if (v instanceof List) {
			List<?> list = (List<?>) v;
			int n = Math.min(list.size(), ELEMENT_LIMIT);
			for (int i = 0; i < n; i++) {
				Object item = list.get(i);
				if (item == null) {
					continue;
				}
				Class<?> ic = item.getClass();
				if (ic == Integer.class || ic == Long.class || ic == Short.class
						|| ic == Byte.class || ic == Float.class || ic == Double.class
						|| ic == Boolean.class || ic == Character.class
						|| ic == String.class) {
					rows.add(new FieldRow(owner, f, i));
				}
			}
		}
	}

	/** 反射结果按类缓存，避免每次刷新都重扫 */
	private static List<Field> declaredFields(Class<?> c) {
		synchronized (FIELD_CACHE) {
			List<Field> cached = FIELD_CACHE.get(c);
			if (cached != null) {
				return cached;
			}
		}
		List<Field> list = new ArrayList<>();
		for (Field f : c.getDeclaredFields()) {
			if (f.isSynthetic() || Modifier.isStatic(f.getModifiers())) {
				continue;
			}
			try {
				f.setAccessible(true);
			} catch (RuntimeException e) {
				continue;
			}
			list.add(f);
		}
		synchronized (FIELD_CACHE) {
			FIELD_CACHE.put(c, list);
		}
		return list;
	}

	/** 解析面板输入并写入字段，成功返回 true */
	public static boolean assign(FieldRow row, String text) {
		if (row == null || !row.editable) {
			return false;
		}
		String raw = text == null ? "" : text.trim();
		if (row.index >= 0) {
			return assignElement(row, raw);
		}
		Class<?> type = row.field.getType();
		try {
			if (type == int.class) {
				row.field.setInt(row.target, Integer.parseInt(raw));
			} else if (type == long.class) {
				row.field.setLong(row.target, Long.parseLong(raw));
			} else if (type == short.class) {
				row.field.setShort(row.target, Short.parseShort(raw));
			} else if (type == byte.class) {
				row.field.setByte(row.target, Byte.parseByte(raw));
			} else if (type == boolean.class) {
				row.field.setBoolean(row.target, parseBoolean(raw));
			} else if (type == float.class) {
				row.field.setFloat(row.target, Float.parseFloat(raw));
			} else if (type == double.class) {
				row.field.setDouble(row.target, Double.parseDouble(raw));
			} else if (type == char.class) {
				row.field.setChar(row.target, raw.isEmpty() ? ' ' : raw.charAt(0));
			} else if (type == String.class) {
				row.field.set(row.target, raw);
			} else {
				return false;
			}
			return true;
		} catch (IllegalAccessException | IllegalArgumentException e) {
			Log.w(TAG, "assign " + row.name + " failed: " + e);
			return false;
		}
	}

	/** 写数组 / List 的某个元素 */
	private static boolean assignElement(FieldRow row, String raw) {
		try {
			Object container = row.field.get(row.target);
			if (container == null) {
				return false;
			}
			if (container.getClass().isArray()) {
				Class<?> comp = container.getClass().getComponentType();
				if (row.index >= Array.getLength(container)) {
					return false;
				}
				Object parsed = parseValue(comp, raw);
				if (parsed == null) {
					return false;
				}
				Array.set(container, row.index, parsed);
				return true;
			}
			if (container instanceof List) {
				List list = (List) container;
				if (row.index >= list.size()) {
					return false;
				}
				Object old = list.get(row.index);
				Class<?> comp = old == null ? String.class : old.getClass();
				Object parsed = parseValue(comp, raw);
				if (parsed == null) {
					return false;
				}
				list.set(row.index, parsed);
				return true;
			}
		} catch (IllegalAccessException | RuntimeException e) {
			Log.w(TAG, "assign element " + row.name + " failed: " + e);
		}
		return false;
	}

	private static Object parseValue(Class<?> type, String raw) {
		try {
			if (type == int.class || type == Integer.class) {
				return Integer.parseInt(raw);
			}
			if (type == long.class || type == Long.class) {
				return Long.parseLong(raw);
			}
			if (type == short.class || type == Short.class) {
				return Short.parseShort(raw);
			}
			if (type == byte.class || type == Byte.class) {
				return Byte.parseByte(raw);
			}
			if (type == float.class || type == Float.class) {
				return Float.parseFloat(raw);
			}
			if (type == double.class || type == Double.class) {
				return Double.parseDouble(raw);
			}
			if (type == boolean.class || type == Boolean.class) {
				return parseBoolean(raw);
			}
			if (type == char.class || type == Character.class) {
				return raw.isEmpty() ? ' ' : raw.charAt(0);
			}
			if (type == String.class) {
				return raw;
			}
		} catch (IllegalArgumentException e) {
			return null;
		}
		return null;
	}

	private static final float SPEED_MIN = 0.25f;
	private static final float SPEED_MAX = 8f;

	/** 游戏加速倍率，1.0 = 原速 */
	private static volatile float speed = 1f;

	public static void setSpeed(float value) {
		speed = Math.max(SPEED_MIN, Math.min(SPEED_MAX, value));
	}

	public static float speed() {
		return speed;
	}

	/** 注入后的 Thread.sleep 会改调这里，按倍率压缩等待，游戏就快起来了 */
	@SuppressWarnings("unused")
	public static void sleep(long millis) throws InterruptedException {
		Thread.sleep(scaled(millis));
	}

	@SuppressWarnings("unused")
	public static void sleep(long millis, int nanos) throws InterruptedException {
		Thread.sleep(scaled(millis), nanos);
	}

	private static long scaled(long millis) {
		float s = speed;
		if (s <= 1.001f) {
			return Math.max(0L, millis);
		}
		return Math.max(0L, (long) (millis / s));
	}

	/** 读一个字段的当前值，读不到返回 null（多轮筛选靠它采样） */
	public static String read(Object target, Field field) {
		if (target == null || field == null) {
			return null;
		}
		try {
			Object v = field.get(target);
			return v == null ? "null" : String.valueOf(v);
		} catch (IllegalAccessException | RuntimeException e) {
			return null;
		}
	}

	/** 沿类层级按名字找字段，找不到返回 null */
	public static Field findField(Class<?> type, String name) {
		return findField(type, name, null);
	}

	/**
	 * 找字段。owner 非空时只在「声明类 == owner」的层级上取，避免父类/子类同名
	 * 字段（例如 int f 与 Sprite f）被张冠李戴；owner 已不存在则退回按名字找。
	 */
	public static Field findField(Class<?> type, String name, String owner) {
		if (type == null || name == null) {
			return null;
		}
		// 老收藏里 owner 可能是空串：空串当「不知道」，否则会在类层级里一个都对不上，
		// 直接落到按名字找，从而被父类/子类的同名字段顶掉（int 变 Sprite 就是这么来的）
		if (owner != null && owner.trim().isEmpty()) {
			owner = null;
		}
		if (owner != null) {
			Class<?> c = type;
			while (c != null && c != Object.class) {
				if (owner.equals(c.getName())) {
					try {
						Field f = c.getDeclaredField(name);
						f.setAccessible(true);
						return f;
					} catch (NoSuchFieldException | RuntimeException e) {
						break;
					}
				}
				c = c.getSuperclass();
			}
		}
		Class<?> c = type;
		while (c != null && c != Object.class) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f;
			} catch (NoSuchFieldException e) {
				// 往父类继续找
			} catch (RuntimeException e) {
				return null;
			}
			c = c.getSuperclass();
		}
		return null;
	}

	/** 按字段路径逐级取值：path 为空返回 root 本身 */
	public static Object resolve(Object root, List<String> path) {
		return resolve(root, path, null);
	}

	/**
	 * 按字段路径逐级取值，owners 与 path 一一对应（每段字段的声明类）。
	 * 声明类带上才能走准：同名 int / Sprite 字段并存时，光凭名字会走到另一个。
	 */
	public static Object resolve(Object root, List<String> path, List<String> owners) {
		Object cur = root;
		if (path == null) {
			return cur;
		}
		for (int i = 0; i < path.size(); i++) {
			String name = path.get(i);
			if (cur == null) {
				return null;
			}
			String owner = owners != null && i < owners.size() ? owners.get(i) : null;
			FieldRow step = rowOf(cur, name, owner);
			if (step == null) {
				return null;
			}
			if (step.index >= 0) {
				Object container;
				try {
					container = step.field.get(cur);
				} catch (IllegalAccessException | RuntimeException e) {
					return null;
				}
				if (container == null) {
					return null;
				}
				if (container.getClass().isArray()) {
					if (step.index >= Array.getLength(container)) {
						return null;
					}
					cur = Array.get(container, step.index);
				} else if (container instanceof List) {
					List<?> list = (List<?>) container;
					if (step.index >= list.size()) {
						return null;
					}
					cur = list.get(step.index);
				} else {
					return null;
				}
			} else {
				try {
					cur = step.field.get(cur);
				} catch (IllegalAccessException | RuntimeException e) {
					return null;
				}
			}
		}
		return cur;
	}

	/** 把 (对象, 字段名) 包成一行，用于走 assign；对象或字段不存在返回 null */
	public static FieldRow rowOf(Object target, String fieldName) {
		return rowOf(target, fieldName, null);
	}

	public static FieldRow rowOf(Object target, String fieldName, String owner) {
		if (target == null || fieldName == null) {
			return null;
		}
		if (owner != null && !owner.trim().isEmpty()) {
			FieldRow direct = elementRow(target, fieldName, owner);
			if (direct != null) {
				return direct;
			}
			Field f = findField(target.getClass(), fieldName, owner);
			return f == null ? null : new FieldRow(target, f);
		}
		FieldRow elem = elementRow(target, fieldName, null);
		if (elem != null) {
			return elem;
		}
		// 没有声明类信息（老收藏 / 老调用方）：同名多个字段时优先可写的那个，
		// 免得本来想改 int 却被父类/子类的对象字段顶掉。
		Class<?> c = target.getClass();
		Field fallback = null;
		while (c != null && c != Object.class) {
			try {
				Field f = c.getDeclaredField(fieldName);
				f.setAccessible(true);
				Class<?> t = f.getType();
				if (t.isPrimitive() || t == String.class) {
					return new FieldRow(target, f);
				}
				if (fallback == null) {
					fallback = f;
				}
			} catch (NoSuchFieldException e) {
				// 往父类继续找
			} catch (RuntimeException e) {
				break;
			}
			c = c.getSuperclass();
		}
		return fallback == null ? null : new FieldRow(target, fallback);
	}

	/**
	 * 在对象所属类的整条继承链上找「同名且是数值/String」的字段。
	 * 游戏里常见 int f 与 Sprite f 并存，收藏到 Sprite 那条时要能指出另一条。
	 */
	/** 同一对象上所有同名字段（这条游戏里一个 f 能有 4 个不同声明） */
	public static List<FieldRow> sameNameRows(Object target, String name) {
		List<FieldRow> out = new ArrayList<>();
		if (target == null || name == null) {
			return out;
		}
		for (FieldRow row : fields(target)) {
			if (row.name.equals(name)) {
				out.add(row);
			}
		}
		return out;
	}

	/**
	 * 该行在同名候选里的序号（0 起）。不比较 Field 对象身份——同名多个 Class 时
	 * Field 实例未必同一个，序号才是稳定可复现的。
	 */
	public static int slotOf(FieldRow row) {
		if (row == null) {
			return -1;
		}
		List<FieldRow> same = sameNameRows(row.target, row.name);
		int loose = -1;
		for (int i = 0; i < same.size(); i++) {
			FieldRow r = same.get(i);
			if (r.field == row.field && r.index == row.index) {
				return i;
			}
			if (r.type.equals(row.type) && loose < 0) {
				loose = i;
			}
		}
		return loose;
	}

	/** 按「同名候选序号」取回字段；类型不符返回 null，说明结构变了 */
	public static FieldRow rowAt(Object target, String name, int slot, String expectType) {
		List<FieldRow> same = sameNameRows(target, name);
		if (slot < 0 || slot >= same.size()) {
			return null;
		}
		FieldRow row = same.get(slot);
		if (expectType != null && !expectType.equals(row.type)) {
			return null;
		}
		return row;
	}

	/** 在同名候选里按类型挑：优先类型完全一致，其次第一个可写的数值 */
	public static FieldRow pickSameName(List<FieldRow> cands, String expectType, int slot) {
		if (cands == null || cands.isEmpty()) {
			return null;
		}
		if (slot >= 0 && slot < cands.size()) {
			FieldRow at = cands.get(slot);
			if (expectType == null || expectType.equals(at.type)) {
				return at;
			}
		}
		if (expectType != null) {
			for (FieldRow r : cands) {
				if (expectType.equals(r.type)) {
					return r;
				}
			}
		}
		return null;
	}

	public static FieldRow numericSibling(Object target, String name) {
		return numericSibling(target, name, null);
	}

	/**
	 * 找同名且可写的数值字段。同一个名字可能对应好几个不同类型（byte/int/boolean…），
	 * 所以 expectType 精确匹配优先，只在不中时退回第一个数值字段。
	 */
	public static FieldRow numericSibling(Object target, String name, String expectType) {
		if (target == null || name == null) {
			return null;
		}
		int br = name.lastIndexOf('[');
		String bare = br > 0 ? name.substring(0, br) : name;
		int idx = br > 0 ? indexOfName(name) : -1;
		FieldRow loose = null;
		for (FieldRow row : fields(target)) {
			if (!row.name.equals(bare) && !row.name.equals(name)) {
				continue;
			}
			if (!row.editable || !isNumberType(row.type)) {
				continue;
			}
			if (expectType != null && row.type.equals(expectType)) {
				return idx < 0 ? row : new FieldRow(target, row.field, idx);
			}
			if (loose == null) {
				loose = row;
			}
		}
		if (loose != null) {
			return idx < 0 ? loose : new FieldRow(target, loose.field, idx);
		}
		Class<?> c = target.getClass();
		while (c != null && c != Object.class) {
			try {
				Field f = c.getDeclaredField(bare);
				f.setAccessible(true);
				Class<?> t = f.getType();
				if (t.isPrimitive() || t == String.class) {
					return new FieldRow(target, f, idx);
				}
			} catch (NoSuchFieldException e) {
				// 往父类继续找
			} catch (RuntimeException e) {
				return null;
			}
			c = c.getSuperclass();
		}
		return null;
	}

	private static int indexOfName(String name) {
		try {
			return Integer.parseInt(name.substring(name.lastIndexOf('[') + 1, name.length() - 1));
		} catch (RuntimeException e) {
			return -1;
		}
	}

	/**
	 * 名字形如 {@code a[14]} 的行要按下标重定位：数组元素、List 元素存进收藏后
	 * 光按名字找 a[14] 是找不到字段的，会变成「失效」。
	 */
	private static FieldRow elementRow(Object target, String fieldName, String owner) {
		int br = fieldName == null ? -1 : fieldName.lastIndexOf('[');
		if (br <= 0 || !fieldName.endsWith("]")) {
			return null;
		}
		int idx;
		try {
			idx = Integer.parseInt(fieldName.substring(br + 1, fieldName.length() - 1));
		} catch (NumberFormatException e) {
			return null;
		}
		Field f = findField(target.getClass(), fieldName.substring(0, br), owner);
		return f == null ? null : new FieldRow(target, f, idx);
	}

	/** 取第一个能解析到的 (对象, 字段) 行，面板据此判断可写/只读 */
	public static FieldRow rowFirst(String className, List<String> path, String fieldName,
			String owner) {
		return rowFirst(className, path, null, fieldName, owner, null);
	}

	public static FieldRow rowFirst(String className, List<String> path, List<String> pathOwners,
			String fieldName, String owner) {
		return rowFirst(className, path, pathOwners, fieldName, owner, null);
	}

	public static FieldRow rowFirst(String className, List<String> path, List<String> pathOwners,
			String fieldName, String owner, String expectType) {
		return rowFirst(className, path, pathOwners, fieldName, owner, expectType, 0, -1);
	}

	public static FieldRow rowFirst(String className, List<String> path, List<String> pathOwners,
			String fieldName, String owner, String expectType, int instanceId) {
		return rowFirst(className, path, pathOwners, fieldName, owner, expectType, instanceId, -1);
	}

	/**
	 * 定位收藏指向的字段。同一个名字可能对应多个字段（这条游戏里 f 有 byte/int/Sprite/boolean
	 * 四个），因此按「对象身份 → 同名候选序号 → 类型一致 → 声明类 → 名字」逐级放宽。
	 */
	public static FieldRow rowFirst(String className, List<String> path, List<String> pathOwners,
			String fieldName, String owner, String expectType, int instanceId, int slot) {
		if (instanceId != 0) {
			Object exact = instanceByHash(className, instanceId);
			if (exact == null) {
				CheatLog.i("INSTANCE 收藏时那个对象已不在 cls=%s@%s，退回按序号找",
						className, Integer.toHexString(instanceId));
			} else {
				Object target = path == null || path.isEmpty()
						? exact : resolve(exact, path, pathOwners);
				FieldRow row = choose(target, fieldName, owner, expectType, slot);
				if (row != null) {
					return row;
				}
			}
		}
		int count = liveCount(className);
		for (int i = 0; i < count; i++) {
			Object target = resolve(instance(className, i), path, pathOwners);
			FieldRow row = choose(target, fieldName, owner, expectType, slot);
			if (row != null) {
				return row;
			}
		}
		return null;
	}

	/** 在一个对象上按名字挑出要的那一个字段 */
	private static FieldRow choose(Object target, String fieldName, String owner,
			String expectType, int slot) {
		if (target == null || fieldName == null) {
			return null;
		}
		List<FieldRow> cands = sameNameRows(target, fieldName);
		FieldRow picked = pickSameName(cands, expectType, slot);
		if (picked != null) {
			return picked;
		}
		if (!cands.isEmpty() && expectType != null) {
			// 名字对得上但类型全不符：说明存的那个字段此刻结构变了，别硬指一个回去
			CheatLog.i("CHOOSE %s 有 %d 个同名，没一个是 %s", fieldName, cands.size(), expectType);
		}
		return rowOf(target, fieldName, owner);
	}

	/** 读某个路径上的字段值，取第一个能解析到的实例，找不到返回 null */
	public static String readFirst(String className, List<String> path, String fieldName) {
		return readFirst(className, path, fieldName, null);
	}

	public static String readFirst(String className, List<String> path, String fieldName,
			String owner) {
		return readFirst(className, path, null, fieldName, owner);
	}

	public static String readFirst(String className, List<String> path, List<String> pathOwners,
			String fieldName, String owner) {
		return readFirst(className, path, pathOwners, fieldName, owner, null, 0, -1);
	}

	public static String readFirst(String className, List<String> path, List<String> pathOwners,
			String fieldName, String owner, String expectType, int instanceId, int slot) {
		FieldRow row = rowFirst(className, path, pathOwners, fieldName, owner,
				expectType, instanceId, slot);
		return row == null ? null : row.value;
	}

	/** 对该类所有存活实例写入同一路径上的字段，返回成功个数 */
	public static int writeAll(String className, List<String> path, String fieldName, String text) {
		return writeAll(className, path, fieldName, text, null);
	}

	public static int writeAll(String className, List<String> path, String fieldName, String text,
			String owner) {
		return writeAll(className, path, null, fieldName, text, owner);
	}

	public static int writeAll(String className, List<String> path, List<String> pathOwners,
			String fieldName, String text, String owner) {
		return writeAll(className, path, pathOwners, fieldName, text, owner, null, 0, -1);
	}

	/**
	 * 写所有存活实例的同名字段。带 expectType/slot 是为了在「一个 f 有四个字段」时
	 * 只写用户选中的那一个，而不是碰巧排在前面那个 byte。
	 */
	public static int writeAll(String className, List<String> path, List<String> pathOwners,
			String fieldName, String text, String owner, String expectType, int instanceId,
			int slot) {
		int written = 0;
		int count = liveCount(className);
		for (int i = 0; i < count; i++) {
			Object target = resolve(instance(className, i), path, pathOwners);
			FieldRow row = choose(target, fieldName, owner, expectType, slot);
			if (row != null && assign(row, text)) {
				written++;
			}
		}
		return written;
	}

	private static boolean parseBoolean(String raw) {
		String v = raw.toLowerCase();
		if ("true".equals(v) || "1".equals(v) || "y".equals(v) || "yes".equals(v) || "是".equals(v)) {
			return true;
		}
		if ("false".equals(v) || "0".equals(v) || "n".equals(v) || "no".equals(v) || "否".equals(v)) {
			return false;
		}
		throw new IllegalArgumentException("not a boolean: " + raw);
	}

	private static int liveCountInternal(List<WeakReference<Object>> list) {
		int n = 0;
		for (WeakReference<Object> ref : list) {
			if (ref.get() != null) {
				n++;
			}
		}
		return n;
	}

	/** 面板里的一行字段 */
	public static final class FieldRow {
		public final Object target;
		public final Field field;
		/** 元素行时是数组/列表下标，普通字段为 -1 */
		public final int index;
		public final String name;

		public String type;
		public String value = "";
		/** 引用类型字段的当前对象，可继续下钻 */
		public Object ref;
		public boolean editable;

		FieldRow(Object target, Field field) {
			this(target, field, -1);
		}

		FieldRow(Object target, Field field, int index) {
			this.target = target;
			this.field = field;
			this.index = index;
			this.name = index < 0 ? field.getName() : field.getName() + "[" + index + "]";
			compute();
		}

		/** 重新读一次当前值：列表刷新时用它，保证类型和数值都是此刻的真实状态 */
		public void refresh() {
			compute();
		}

		/** 取这个字段/元素当前指向的值（对象或数值都行），用于沿路径下钻 */
		public Object get() {
			Object v;
			try {
				v = field.get(target);
			} catch (IllegalAccessException | RuntimeException e) {
				return null;
			}
			if (index < 0) {
				return v;
			}
			if (v == null) {
				return null;
			}
			if (v.getClass().isArray()) {
				return index < Array.getLength(v) ? Array.get(v, index) : null;
			}
			if (v instanceof List) {
				List<?> list = (List<?>) v;
				return index < list.size() ? list.get(index) : null;
			}
			return null;
		}

		private void compute() {
			Object v = null;
			try {
				v = field.get(target);
			} catch (IllegalAccessException | RuntimeException e) {
				// 忽略：面板只展示能读到的
			}
			if (index >= 0) {
				Class<?> comp = Object.class;
				Object elem = null;
				if (v != null && v.getClass().isArray()) {
					comp = v.getClass().getComponentType();
					if (index < Array.getLength(v)) {
						elem = Array.get(v, index);
					}
				} else if (v instanceof List) {
					List<?> list = (List<?>) v;
					if (index < list.size()) {
						elem = list.get(index);
						comp = elem == null ? Object.class : elem.getClass();
					}
				}
				this.type = simpleName(comp);
				this.ref = null;
				this.editable = comp.isPrimitive() || comp == String.class
						|| elem instanceof Number || elem instanceof Boolean
						|| elem instanceof Character || elem instanceof String;
				this.value = elem == null ? "null" : trim(String.valueOf(elem));
				return;
			}
			Class<?> t = field.getType();
			this.type = simpleName(t);
			if (t.isPrimitive()) {
				this.ref = null;
				this.editable = true;
				this.value = String.valueOf(v);
			} else if (t == String.class) {
				this.ref = null;
				this.editable = true;
				this.value = trim(v == null ? "null" : (String) v);
			} else if (v == null) {
				this.ref = null;
				this.editable = false;
				this.value = "null";
			} else if (isCheatCandidate(t)) {
				this.ref = v;
				this.editable = false;
				this.value = "→ " + simpleName(t);
			} else {
				// 集合、数组、枚举之类：给个类型标签，别把 @hash 甩给用户
				this.ref = null;
				this.editable = false;
				this.value = "[" + simpleName(t) + "]";
			}
		}

		private static String trim(String s) {
			return s.length() > 48 ? s.substring(0, 45) + "…" : s;
		}

		private static boolean isCheatCandidate(Class<?> t) {
			String name = t.getName();
			// javax.microedition.* 是 MIDlet 里最常出现的对象（Sprite/LayerManager/Image…），
			// 必须允许下钻，否则满屏都是改不了的 [Sprite]
			if (name.startsWith("javax.microedition.")) {
				return !t.isArray() && !t.isEnum() && !t.isInterface();
			}
			if (name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("android.")) {
				return false;
			}
			if (t.isArray() || t.isEnum() || t.isInterface()) {
				return false;
			}
			return true;
		}
	}

	/** 类型名是不是数值型（收藏里存的是 "int" 这种短名） */
	public static boolean isNumberType(String type) {
		if (type == null) {
			return false;
		}
		switch (type) {
			case "int":
			case "long":
			case "short":
			case "byte":
			case "float":
			case "double":
			case "char":
				return true;
			default:
				return false;
		}
	}

	/** 继承链上所有叫这个名字的字段都列出来：同名撞车时靠这一行定位 */
	public static String diagnose(Object target, String name) {
		if (target == null) {
			return "同名体检 " + name + "：目标为空";
		}
		StringBuilder sb = new StringBuilder("同名体检 ").append(name).append(" @ ")
				.append(target.getClass().getName())
				.append('@').append(Integer.toHexString(System.identityHashCode(target)));
		Class<?> c = target.getClass();
		while (c != null && c != Object.class) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				FieldRow row = new FieldRow(target, f);
				sb.append(" | ").append(c.getName()).append('.').append(name)
						.append(" : ").append(row.type).append(" = ").append(row.value)
						.append(row.editable ? " 可写" : " 只读");
			} catch (NoSuchFieldException e) {
				// 这一层没有，继续
			} catch (RuntimeException e) {
				sb.append(" | ").append(simpleName(c.getName())).append(" 读失败");
			}
			c = c.getSuperclass();
		}
		for (FieldRow row : fields(target)) {
			if (row.name.equals(name)) {
				sb.append(" || fields() 看到 ").append(row.type).append(" = ").append(row.value)
						.append("（").append(row.field.getDeclaringClass().getName())
						.append("）");
			}
		}
		return sb.toString();
	}

	public static String simpleName(String cls) {
		if (cls == null) {
			return "";
		}
		int dot = cls.lastIndexOf('.');
		return dot < 0 ? cls : cls.substring(dot + 1);
	}

	public static String simpleName(Class<?> t) {
		if (t == null) {
			return "?";
		}
		String name = t.getName();
		int dot = name.lastIndexOf('.');
		return dot < 0 ? name : name.substring(dot + 1);
	}
}
