/*
 * 源脚本：java.iwkk.cn
 * 契约（必须实现）：
 *   source.search(keyword, page, pageSize, category) -> { total, page, pageSize, items: [...] }
 *   source.categories(parent) -> [{ path, name, count, hasChildren }]
 *   items[i] = { id, title, vendor, version, mainClass, icon, jar, rawPath }
 *   icon / jar 必须给绝对地址，且保留站点原始百分号编码（不要 encodeURIComponent）。
 * category 为 null / "" 表示全站；传入的是分类的 path（可能带 "父/子" 层级）。
 * 禁止使用：模板字符串、箭头函数、let/const、async —— 保持 ES5.1 以兼容 Rhino。
 */

var BASE = "https://java.iwkk.cn";

function abs(path) {
	if (!path) return null;
	if (path.indexOf("http://") === 0 || path.indexOf("https://") === 0) return path;
	if (path.charAt(0) !== "/") path = "/" + path;
	return BASE + path;
}

function pick(list) {
	var out = [];
	var seen = {};
	for (var i = 0; i < list.length; i++) {
		var g = list[i];
		if (!g || !g.jarUrl) continue;
		var key = String(g.gameId);
		if (seen[key]) continue;
		seen[key] = true;
		out.push({
			id: key,
			title: g.name || ("未命名 " + key),
			vendor: g.vendor == null ? "" : String(g.vendor),
			version: g.version == null ? "" : String(g.version),
			mainClass: g.midletClassName == null ? "" : String(g.midletClassName),
			icon: abs(g.iconUrl),
			jar: abs(g.jarUrl),
			rawPath: g.fileName || ""
		});
	}
	return out;
}

var source = {
	id: "iwkk",
	name: "java.iwkk.cn",
	base: BASE,
	pageSize: 24,

	categories: function (parent) {
		var url = BASE + "/api/categories?parent=" + encodeURIComponent(parent || "");
		var res = JSON.parse(host.net(url));
		var list = res.categories || [];
		var out = [];
		for (var i = 0; i < list.length; i++) {
			var c = list[i];
			if (!c || !c.path) continue;
			out.push({
				path: String(c.path),
				name: c.name == null ? String(c.path) : String(c.name),
				count: c.count || 0,
				hasChildren: !!c.hasChildren
			});
		}
		return out;
	},

	search: function (keyword, page, pageSize, category) {
		var size = pageSize || source.pageSize;
		var url = BASE + "/api/games?page=" + page + "&pageSize=" + size;
		if (category) {
			url += "&category=" + encodeURIComponent(category);
		}
		if (keyword) {
			url += "&keyword=" + encodeURIComponent(keyword);
		}
		var body = host.net(url);
		var res = JSON.parse(body);
		var items = pick(res.games || []);
		if (host && typeof host.log === "function") {
			host.log("iwkk: page=" + page + " kw=" + keyword + " cat=" + category
					+ " got=" + items.length + "/" + res.total);
		}
		return {
			total: res.total || 0,
			page: res.page || page,
			pageSize: res.pageSize || size,
			items: items
		};
	}
};
