# 在线游戏源开发指南

本文说明如何为 J2ME Loader Next 编写「在线游戏源」。一个源由两部分组成：

- 一份 JSON 配置：源名称、站点地址、可访问域名、脚本文件名；
- 一份 ES5.1 JavaScript 脚本：把站点的搜索、分类、详情接口转换成 App 认识的统一结构。

脚本运行在 App 内置的 Rhino 沙箱里，不能访问文件系统、Java 类或 Android API；联网只能调用 `host.net(url)`。

---

## 1. 它是怎么工作的

```text
App 启动
  └─ SourceStore.ensureBundled()
       └─ 把 assets/sources/*.json + *.js 复制到 filesDir/sources/
            └─ 读取当前启用的源（同一时间只有一个）
                 └─ SourceEngine.open(script, allowedHosts, timeout)
                      ├─ 载入脚本，取出全局 source 对象
                      ├─ 校验 source.search 是否存在
                      ├─ 封存全局作用域
                      └─ 搜索 / 分类时在单线程 Rhino 中调用脚本函数
                           └─ host.net() 只能访问配置声明的域名
```

几个关键事实：

| 项目 | 行为 |
| --- | --- |
| 脚本语言 | ES5.1（Rhino），不支持 `let`、`const`、箭头函数、模板字符串、`class`、`async/await`、可选链、展开运算符 |
| 全局入口 | 必须定义 `var source = { ... }` |
| 必选函数 | `source.search(keyword, page, pageSize, category)` |
| 可选函数 | `source.categories(parent)`、`source.pageSize` |
| 网络 | 只有 `host.net(url)`，同步 GET，返回响应体字符串 |
| 日志 | `host.log(value)`，写入 App 的「源日志」页面 |
| 并发 | 每个源独占一条 JS 线程，调用串行执行 |
| 超时 | 编辑器试跑 25 秒；实际调用由宿主传入超时（约 25 秒），单次请求 15 秒 |
| 网络次数 | 每次 `search` / `categories` 调用最多 16 次 `host.net` |
| 域名白名单 | 只允许配置里的 `hosts` 及其子域名，例如 `java.iwkk.cn` 允许 `cdn.java.iwkk.cn` |
| 请求头 | 固定 UA，不能自定义 `Referer`、`Cookie`、`Authorization`；会自动跟随重定向 |
| 字符集 | 优先使用响应头 `charset`，否则按 UTF-8 解码 |

---

## 2. 快速开始

### 2.1 在 App 里新建源

1. 打开底部「游戏库」标签；
2. 进入「源脚本」→ 右下角「+」；
3. 把脚本粘贴进编辑器；
4. 点右上角「试跑」，确认能返回条目；
5. 点「保存」。App 会读取脚本里的 `source.id`、`source.name`、`source.base`，并自动生成配置。

保存时会做这些校验：

- `source.base` 不能为空；
- `source.id` 不能为空，且只能包含字母、数字、下划线、短横线，长度 1–32；
- 脚本必须能编译，并且实现 `source.search`；
- 白名单域名取 `source.base` 的 host。

新建源保存后会自动设为当前启用源。

### 2.2 最小脚本

```js
var BASE = "https://example.com";

var source = {
  id: "example",
  name: "Example Games",
  base: BASE,
  pageSize: 24,

  categories: function (parent) {
    return [];
  },

  search: function (keyword, page, pageSize, category) {
    var size = pageSize || source.pageSize;
    var url = BASE + "/api/games?page=" + page + "&size=" + size;
    if (keyword) url += "&q=" + encodeURIComponent(keyword);
    if (category) url += "&cat=" + encodeURIComponent(category);

    var res = JSON.parse(host.net(url));
    var raw = res.items || [];
    var items = [];
    for (var i = 0; i < raw.length; i++) {
      var g = raw[i];
      items.push({
        id: String(g.id),
        title: g.name || "",
        vendor: g.vendor || "",
        version: g.version || "",
        mainClass: g.mainClass || "",
        icon: abs(g.icon),
        jar: abs(g.jar),
        rawPath: g.fileName || ""
      });
    }
    return {
      total: res.total || items.length,
      page: page,
      pageSize: size,
      items: items
    };
  }
};

function abs(path) {
  if (!path) return "";
  if (path.indexOf("http://") === 0 || path.indexOf("https://") === 0) return path;
  return BASE + (path.charAt(0) === "/" ? path : "/" + path);
}
```

---

## 3. `source` 对象契约

```js
var source = {
  id: "站点唯一标识",
  name: "显示名称",
  base: "https://example.com",
  pageSize: 24,

  categories: function (parent) { /* 可选 */ },

  search: function (keyword, page, pageSize, category) { /* 必须 */ }
};
```

| 字段 / 方法 | 必选 | 说明 |
| --- | --- | --- |
| `id` | 是 | 源的稳定标识，用于文件名、日志和已安装状态匹配。发布后不要随意修改 |
| `name` | 是 | 显示在源脚本里的名称 |
| `base` | 是 | 站点根地址，也是默认白名单域名来源，末尾斜杠会被去掉 |
| `pageSize` | 否 | 默认每页数量，建议 20–40 |
| `categories(parent)` | 否 | 返回分类数组；不实现时分类列表为空 |
| `search(...)` | 是 | 搜索 / 浏览列表 |

### 3.1 `search` 参数

| 参数 | 类型 | 说明 |
| --- | --- | --- |
| `keyword` | string | 搜索词；空字符串表示浏览 |
| `page` | number | 从 1 开始 |
| `pageSize` | number | 宿主传入的每页数量；可能为 0，此时用 `source.pageSize` |
| `category` | string | 分类 path，例如 `动作/闯关`；空字符串表示全站 |

### 3.2 `search` 返回值

```js
{
  total: 1234,          // 站点返回的总数；拿不到时用 items.length
  page: 1,              // 当前页
  pageSize: 24,         // 每页数量
  items: [
    {
      id: "10086",       // 稳定唯一，优先用站点 id
      title: "游戏名",
      vendor: "厂商",
      version: "1.0.0",
      mainClass: "",     // 可空
      icon: "https://.../icon.png",
      jar: "https://.../game.jar",
      rawPath: "原始路径" // 仅调试/去重，不要当文件名
    }
  ]
}
```

字段规则：

- `items` 里所有字段都应是字符串；缺失时用 `""` 兜底，避免 `null` 和数字类型；
- `icon`、`jar` 必须是绝对地址；
- **保留站点原始百分号编码**，不要再调用一次 `encodeURIComponent`，否则 `%E2%99%A8` 会变成 `%25E2%25...` 并 404；
- `id` 必须在同一游戏反复请求时保持稳定。没有站点 id 时，用 jar 路径或标题 + 主类的稳定哈希；
- 下载由 App 的下载队列负责，脚本里不要自己下载文件。

### 3.3 `categories` 返回值

```js
[
  {
    path: "动作/闯关",  // 传给 search 的 category
    name: "闯关",       // 显示名
    count: 128,         // 可选
    hasChildren: false  // 是否还有下一级
  }
]
```

`parent` 为空字符串表示一级分类。App 会把 `path` 原样传给 `search`，脚本负责拼进请求。

---

## 4. `host` API

### 4.1 `host.net(url)`

同步发起 GET 请求，返回响应体字符串。非 2xx、域名不在白名单、超过次数或超时都会抛出 JS 异常，可以用 `try/catch` 接住。

```js
var body = host.net("https://example.com/api/games?page=1");
var data = JSON.parse(body);
```

限制：

- 只支持 GET；
- 只能访问配置中的 `hosts` 及其子域名；
- 单次运行最多 16 次请求；
- 单次请求 15 秒超时；
- 不能自定义请求头、Cookie、Referer；
- 会跟随 HTTP 重定向；
- 响应按 `Content-Type` 的 charset 解码，缺省 UTF-8。

如果站点需要登录、验证码、动态签名或特定 Cookie，通常无法接入。签名如果能在纯 JS 里算出来（例如简单的 `md5(timestamp + key)`），可以尝试；复杂加密不要硬写。

### 4.2 `host.log(value)`

```js
host.log("page=" + page + " got=" + items.length);
```

日志会显示在 App 的「源日志」页面，适合排查字段解析和分页问题。不要在循环里打印大段 HTML。

---

## 5. 沙箱与安全边界

脚本运行在受限的 Rhino 环境中：

- `ClassShutter` 屏蔽所有 Java 类，脚本看不到 `java.*`、`Packages`、`getClass` 等反射入口；
- 解释模式 + 指令计数观察器，死循环会被超时打断；
- 全局作用域在初始化后被封存；
- 网络能力只存在于 `host` 对象，且受域名白名单和次数限制；
- 脚本不能读写文件、不能安装应用、不能调用 Android API。

因此脚本应只做三件事：发请求、解析响应、返回统一结构。

---

## 6. 解析 HTML 的可行方式

Rhino 里没有 DOM、jQuery、cheerio、CommonJS，也没有 `fetch`、`XMLHttpRequest`、`Promise`、`setTimeout`。如果站点没有 JSON API，只能用字符串和正则解析：

```js
var html = host.net(url);

// 1. 先按列表项切块
var blocks = html.split('<li class="game-item"');

// 2. 再逐块取字段
for (var i = 1; i < blocks.length; i++) {
  var block = blocks[i];
  var href = /href="([^"]+)"/.exec(block);
  var title = /<h3[^>]*>([\s\S]*?)<\/h3>/.exec(block);
  if (!href || !title) continue;
  items.push({
    id: stableId(href[1]),
    title: stripTags(title[1]),
    vendor: "",
    version: "",
    mainClass: "",
    icon: "",
    jar: abs(href[1]),
    rawPath: href[1]
  });
}
```

建议：

- 能用 JSON 接口就不要爬 HTML；
- 先在浏览器开发者工具里找 `fetch('/api/...')`、`axios.get`、`window.__INITIAL_STATE__`；
- 压缩成一行的 HTML 先按标签切块，再在块内取字段；
- 单个条目解析失败要 `continue`，不要让整页变白；
- 站点结构变化时用 `host.log` 输出实际片段，不要猜字段。

---

## 7. 一个完整的 API 源示例

假设站点提供：

```text
GET https://games.example.com/api/list?page=1&size=24&q=&cat=
→ { "total": 320, "page": 1, "pageSize": 24, "list": [ ... ] }

GET https://games.example.com/api/categories?parent=
→ { "categories": [ { "path": "action", "name": "动作", "count": 80, "hasChildren": false } ] }
```

脚本：

```js
var BASE = "https://games.example.com";

function abs(p) {
  if (!p) return "";
  if (p.indexOf("http://") === 0 || p.indexOf("https://") === 0) return p;
  return BASE + (p.charAt(0) === "/" ? p : "/" + p);
}

function text(v) {
  return v === null || v === undefined ? "" : String(v);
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
    host.log("search page=" + page + " kw=" + keyword + " got=" + items.length + "/" + res.total);
    return {
      total: res.total || items.length,
      page: page,
      pageSize: size,
      items: items
    };
  }
};
```

对应的内置源配置（只有随 APK 内置时才需要手写）：

```json
{
  "id": "games-example",
  "name": "Games Example",
  "base": "https://games.example.com",
  "hosts": ["games.example.com", "cdn.games.example.com"],
  "script": "games-example.js"
}
```

---

## 8. 调试

### 8.1 试跑

编辑器右上角「试跑」会执行：

```js
source.search("", 1, 24, null)
```

并弹出 `total`、前 5 条标题和 jar 地址，失败时显示异常信息。

### 8.2 日志

「源脚本 → 某个源 → 日志」可以看到：

- `[open]` 脚本载入、`source.id`、`base`；
- `[search]` 参数和返回条数；
- `[categories]` 参数和返回数量；
- `[net]` 每次请求的 URL、状态、字符数和耗时；
- `[error]` 异常原因。

先看日志里的真实 URL，再把 URL 贴到浏览器验证，是定位问题最快的方式。

### 8.3 常见问题

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `脚本必须定义 source 对象` | 没有全局 `var source = {...}` | 检查顶层变量名 |
| `source 必须实现 search(...)` | `search` 不是函数或拼写错误 | 检查 `search` 是否为 function |
| `域名不在白名单` | 请求了 `base` 之外的域名 | 内置源在 JSON 的 `hosts` 里补全；App 内新建源只能使用 `base` 的 host |
| `单次运行网络请求次数超过 16` | 循环里逐条请求详情 | 合并请求，或只在列表页拿必要字段 |
| 图片 / jar 404 | 二次编码、相对路径拼接错误 | 保留原始百分号编码，用 `abs()` 拼绝对地址 |
| 列表空白但日志有 200 | 字段名或层级不对 | 打印响应前 500 字符，核对真实结构 |
| 中文乱码 | 站点不是 UTF-8 且未返回 charset | 目前只按响应头 charset / UTF-8 解码，需站点支持 |
| 需要 Referer / Cookie | 宿主的 `host.net` 不支持自定义头 | 寻找免登录接口，或说明该站点无法接入 |

---

## 9. 发布为内置源

如果希望源随 APK 一起分发：

1. 把 `xxx.json` 和 `xxx.js` 放进 `app/src/main/assets/sources/`；
2. `xxx.json` 的 `script` 写脚本文件名；
3. `hosts` 写全所有需要访问的域名（可以多个）；
4. 重新构建 APK。

`SourceStore.ensureBundled()` 只复制**不存在**的文件，所以已经安装过的用户不会在升级时丢失自己改过的脚本。「源脚本」里的「重置」会从 assets 恢复内置版本。

内置源默认 id 是 `iwkk`，见 `Sources.DEFAULT_ID`。如果要更换默认源，需要同时修改这个常量和当前启用源的回退逻辑。

---

## 10. 上线检查清单

- [ ] 脚本只用 ES5.1 语法，没有箭头函数、模板字符串、`let/const`、`async`
- [ ] 顶层定义了 `var source`，并实现 `search`
- [ ] `source.id` 只含字母、数字、下划线、短横线，长度 ≤ 32
- [ ] `search` 对 `page`、`pageSize`、空 `keyword`、空 `category` 都有合理处理
- [ ] 返回值里 `total/page/pageSize/items` 齐全，字段都是字符串
- [ ] `icon`、`jar` 是绝对地址，且没有二次编码
- [ ] 单个条目解析失败不会抛异常
- [ ] 分页能把 `total` 正确传回，滚动到底能继续加载
- [ ] 分类 `path` 能原样传给 `search`
- [ ] 试跑和日志都验证过，真实请求 URL 可复现
- [ ] 没有依赖登录态、验证码、动态 Cookie 或自定义请求头
