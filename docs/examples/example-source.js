/*
 * 示例源：把下面这套假想的站点 API 接入 App。
 * 复制到「在线游戏 → 源管理 → +」后，先改 BASE 和各字段名，再点「试跑」。
 *
 * API:
 *   GET /api/list?page=1&size=24&q=&cat=
 *   GET /api/categories?parent=
 *
 * 注意：只使用 ES5.1，不要写 let/const、箭头函数、模板字符串、async。
 */

var BASE = "https://games.example.com";

function abs(path) {
  if (!path) return "";
  if (path.indexOf("http://") === 0 || path.indexOf("https://") === 0) return path;
  return BASE + (path.charAt(0) === "/" ? path : "/" + path);
}

function text(value) {
  return value === null || value === undefined ? "" : String(value);
}

var source = {
  id: "games-example",
  name: "Games Example",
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
        path: text(c.path),
        name: text(c.name) || text(c.path),
        count: c.count || 0,
        hasChildren: !!c.hasChildren
      });
    }
    return out;
  },

  search: function (keyword, page, pageSize, category) {
    var size = pageSize || source.pageSize;
    var url = BASE + "/api/list?page=" + page + "&size=" + size;
    if (keyword) url += "&q=" + encodeURIComponent(keyword);
    if (category) url += "&cat=" + encodeURIComponent(category);

    var res = JSON.parse(host.net(url));
    var raw = res.list || [];
    var items = [];
    for (var i = 0; i < raw.length; i++) {
      var g = raw[i];
      if (!g || !g.jar) continue;
      items.push({
        id: text(g.id) || text(g.jar),
        title: text(g.name) || "未命名",
        vendor: text(g.vendor),
        version: text(g.version),
        mainClass: text(g.mainClass),
        icon: abs(g.icon),
        jar: abs(g.jar),
        rawPath: text(g.fileName)
      });
    }

    if (host && typeof host.log === "function") {
      host.log("search page=" + page + " kw=" + keyword + " cat=" + category
        + " got=" + items.length + "/" + res.total);
    }

    return {
      total: res.total || items.length,
      page: page,
      pageSize: size,
      items: items
    };
  }
};
