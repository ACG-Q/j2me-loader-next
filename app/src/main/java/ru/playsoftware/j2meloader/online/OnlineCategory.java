package ru.playsoftware.j2meloader.online;

/** 分类节点：path 可能是 "父/子"，parent 为空表示一级分类。 */
public class OnlineCategory {
	public String path = "";
	public String name = "";
	public int count;
	public boolean hasChildren;

	/** 一级分类的简要名称（path 里可能没有斜杠，直接用 name） */
	public String shortName() {
		if (name != null && !name.isEmpty()) {
			return name;
		}
		int slash = path.lastIndexOf('/');
		return slash >= 0 ? path.substring(slash + 1) : path;
	}
}
