package ru.playsoftware.j2meloader.cheat;

import android.util.Log;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 一条收藏下来的作弊项：指向某个类某个实例（可带若干层字段路径）上的一个字段。
 * <p>
 * 「检索」板块长按字段即生成一条；「使用」板块只读这一条，直接改值。
 */
public final class CheatBookmark {

	/** 显示名，例如「金币」 */
	public String label;

	/** 根对象所属类名，如 a.b */
	public String className;

	/** 从根对象往下的字段路径（下钻过的层），空表示就是根对象本身 */
	public List<String> path = new ArrayList<>();

	/** 最终要改的字段名 */
	public String field;

	/** 字段类型显示用 */
	public String type;

	/** 字段声明所在的类（全名）。同名 int / 对象字段同时存在时靠它精确定位 */
	public String owner;

	/** path 每一段字段的声明类，与 path 一一对应；用来在解析路径时也不认错同名段 */
	public List<String> pathOwners = new ArrayList<>();

	/** 收藏时那个根对象的 identityHashCode；同名类多个对象时靠它认准 */
	public int instanceId;

	/** 该字段在 fields(对象) 枚举里的位置：同名 4 个 f 时只有它不歧义 */
	public int fieldSlot = -1;

	public long savedAt;

	public CheatBookmark() {
	}

	public CheatBookmark(String label, String className, List<String> path, String field,
			String type, String owner) {
		this.label = label;
		this.className = className;
		this.path = path == null ? new ArrayList<>() : new ArrayList<>(path);
		this.field = field;
		this.type = type;
		this.owner = owner;
		this.savedAt = System.currentTimeMillis();
	}

	/** 同一条（类 + 路径 + 字段）才算重复 */
	public boolean sameTarget(String className, List<String> path, String field) {
		return sameTarget(className, path, field, null);
	}

	/** 带上声明类一起比：同名不同类型的字段是两条不同的作弊项 */
	public boolean sameTarget(String className, List<String> path, String field, String owner) {
		return eq(this.className, className)
				&& eq(this.field, field)
				&& eq(this.owner, owner)
				&& (this.path == null ? path == null : this.path.equals(path));
	}

	public List<String> pathOwners() {
		if (pathOwners == null) {
			pathOwners = new ArrayList<>();
		}
		return pathOwners;
	}

	public String pathText() {
		StringBuilder sb = new StringBuilder();
		if (path != null) {
			for (String p : path) {
				if (sb.length() > 0) {
					sb.append(" › ");
				}
				sb.append(p);
			}
		}
		return sb.toString();
	}

	private static boolean eq(String a, String b) {
		return a == null ? b == null : a.equals(b);
	}

	/** 条目列表与磁盘文件 */
	public static final class Store {

		private static final String TAG = "CheatBookmark";
		private static final Gson GSON = new Gson();
		public static final String FILE = "/bookmarks.json";

		private Store() {
		}

		public static List<CheatBookmark> load(String appDir) {
			List<CheatBookmark> list = new ArrayList<>();
			File file = file(appDir);
			if (!file.isFile()) {
				return list;
			}
			try (FileReader reader = new FileReader(file)) {
				List<CheatBookmark> loaded = GSON.fromJson(reader,
						com.google.gson.reflect.TypeToken
								.getParameterized(List.class, CheatBookmark.class).getType());
				if (loaded != null) {
					for (CheatBookmark b : loaded) {
						if (b != null && b.className != null && b.field != null) {
							if (b.path == null) {
								b.path = new ArrayList<>();
							}
							// Gson 反序列化不走构造器，这里补齐默认名
							if (b.label == null || b.label.isEmpty()) {
								b.label = b.field;
							}
							list.add(b);
						}
					}
				}
			} catch (IOException | RuntimeException e) {
				Log.w(TAG, "load bookmarks failed", e);
			}
			return list;
		}

		public static void save(String appDir, List<CheatBookmark> list) {
			File dir = new File(appDir + CheatConfig.DIR_NAME);
			if (!dir.exists() && !dir.mkdirs()) {
				Log.w(TAG, "can't create " + dir);
				return;
			}
			try (FileWriter writer = new FileWriter(file(appDir))) {
				GSON.toJson(list, writer);
			} catch (IOException e) {
				Log.w(TAG, "save bookmarks failed", e);
			}
		}

		private static File file(String appDir) {
			return new File(appDir + CheatConfig.DIR_NAME, FILE);
		}
	}
}
