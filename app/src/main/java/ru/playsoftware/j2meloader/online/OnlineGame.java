package ru.playsoftware.j2meloader.online;

import com.google.gson.annotations.SerializedName;

/**
 * 脚本返回的归一化条目。字段名是脚本契约，不跟着某个站点变。
 */
public class OnlineGame {

	@SerializedName("id")
	public String id;

	@SerializedName("title")
	public String title;

	@SerializedName("vendor")
	public String vendor;

	@SerializedName("version")
	public String version;

	@SerializedName("mainClass")
	public String mainClass;

	/** 已是绝对地址，且保持原始百分号编码 */
	@SerializedName("icon")
	public String iconUrl;

	/** 已是绝对地址，且保持原始百分号编码 */
	@SerializedName("jar")
	public String jarUrl;

	/** 站点侧的原始路径，仅用于调试与去重，禁止直接当文件名 */
	@SerializedName("rawPath")
	public String rawPath;

	public long stableId() {
		if (id != null) {
			try {
				return Long.parseLong(id);
			} catch (NumberFormatException ignored) {
			}
		}
		return (title + '|' + mainClass).hashCode();
	}

	@Override
	public String toString() {
		return "OnlineGame{" + id + ", " + title + '}';
	}
}
