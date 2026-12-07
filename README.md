<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="J2ME Loader Next" />

# J2ME Loader Next

**在 Android 上重温 Java ME / J2ME 游戏**

支持 2D、3D、Mascot Capsule 3D，内置虚拟键盘、按键映射、画面缩放与在线游戏库。

[![Android](https://img.shields.io/badge/Android-5.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Gradle](https://img.shields.io/badge/Gradle-9.6-02303A?logo=gradle&logoColor=white)](https://gradle.org)
[![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white)](https://openjdk.org)

</div>

---

## 简介

J2ME Loader Next 是一个面向 Android 的 J2ME 模拟器，基于
[J2ME-Loader](https://github.com/nikita36078/J2ME-Loader) 开发，并针对中文用户做了增强：

- 内置在线游戏库，可直接搜索、分类浏览、下载并安装 J2ME 游戏；
- 支持自定义在线源脚本，把更多游戏站点接入 App；
- 完整中文界面与 40+ 语言资源；
- 保留原版全部能力：虚拟键盘、按键映射、独立配置、缩放、滤镜、作弊等。

> 本项目仅用于运行你合法拥有的 J2ME 游戏。请勿分发受版权保护的游戏文件。

## 功能特性

| 能力 | 说明 |
| --- | --- |
| **广泛的兼容性** | 支持多数 2D / 3D J2ME 游戏，包括 Mascot Capsule 3D、M3G、Micro3D |
| **在线游戏库** | 搜索、分类、下载、断点续传、安装一条龙 |
| **可扩展的源** | 用 ES5.1 脚本接入任意游戏站点，见[开发文档](docs/online-source-development.md) |
| **虚拟键盘** | 数字键、方向键、软键、自定义布局与按键映射 |
| **画面调节** | 缩放模式、画面比例、滤镜、着色器、帧率显示 |
| **独立配置** | 每个游戏单独保存分辨率、按键、音频、作弊等设置 |
| **数据管理** | 存档备份与恢复、应用列表排序、图标缓存 |
| **中文优先** | 完整中文翻译，兼容简体 / 繁体 |

## 截图

<div align="center">

<img src="screenshots/01-home.png" width="240" alt="已安装游戏列表" />
<img src="screenshots/02-library.png" width="240" alt="在线游戏库" />
<img src="screenshots/03-source.png" width="240" alt="源脚本管理" />

<img src="screenshots/04-game-settings.png" width="240" alt="每个游戏的屏幕与画面选项" />
<img src="screenshots/05-game.png" width="240" alt="游戏运行与虚拟键盘" />

</div>

## 下载与安装

1. 从本仓库的 **Releases** 下载最新 APK；
2. 在 Android 设备上允许「安装未知来源应用」；
3. 安装后打开 App，点击右下角 `+` 导入 `.jar` 或 `.jad` 文件；
4. 首次运行按提示授予存储权限。

系统要求：**Android 5.0（API 21）及以上**。

## 在线游戏库

App 内置了可直接使用的在线源。打开底部「游戏库」标签即可搜索和下载游戏。

想接入新的站点？源是一份 JSON 配置加一份 ES5.1 脚本，脚本只能通过
`host.net(url)` 访问白名单域名，并在 Rhino 沙箱中运行：

```js
var source = {
  id: "example",
  name: "Example Games",
  base: "https://example.com",
  search: function (keyword, page, pageSize, category) {
    var res = JSON.parse(host.net(
      source.base + "/api/games?page=" + page + "&q=" + encodeURIComponent(keyword)
    ));
    return {
      total: res.total,
      page: page,
      pageSize: pageSize,
      items: res.items
    };
  }
};
```

完整契约、`host` API、分类、分页、沙箱限制与调试方法见
**[在线游戏源开发指南](docs/online-source-development.md)**。

## 从源码构建

### 环境要求

| 工具 | 版本 |
| --- | --- |
| JDK | 21 |
| Android SDK | Platform 37 |
| Android NDK | 29.0.14206865 |
| Gradle | 9.6（使用 Wrapper） |

初始化子模块并构建：

```bash
git submodule update --init --recursive
./gradlew :app:assembleOpenDebug
```

Windows PowerShell：

```powershell
git submodule update --init --recursive
.\gradlew.bat :app:assembleOpenDebug
```

> NDK 不支持含空格的工程路径。Windows 上如果项目位于 `Desktop\J2ME Loader Next`，
> 可先建立目录联接再用 `-p` 构建：`mklink /J C:\j2me "<项目路径>"`。

其他变体：

```bash
./gradlew :app:assembleOpenRelease    # 开源渠道
./gradlew :app:assembleFdroidRelease  # F-Droid
./gradlew :app:assemblePlayRelease    # Google Play
```

## 签名与发布

1. 在仓库根目录生成 `release.jks`；
2. 创建 `keystore.properties`（参考 `keystore.properties.example`）；
3. 运行 `./gradlew :app:assembleOpenRelease`；
4. 推送到 `v*` tag 后，GitHub Actions 会自动构建并发布 APK。

发版可以直接用脚本，它会改好版本号、提交、打 tag 并推送：

```bash
python scripts/release.py --bump patch
```

`*.jks`、`*.keystore`、`keystore.properties` 等敏感文件已在 `.gitignore` 中忽略。
完整步骤、GitHub Secrets 配置与故障排查见
**[构建、签名与发布](docs/building-and-releasing.md)**。

## 项目结构

```text
.
├── app/                         Android 应用（Java + C++）
│   ├── src/main/java/           模拟器、UI、在线游戏库
│   ├── src/main/cpp/            M3G、Micro3D、音频等原生实现
│   ├── src/main/assets/sources/ 内置在线源
│   └── src/main/res/            多语言资源
├── dexlib/                      DEX 转换工具
├── metadata/                    F-Droid / 商店元数据
├── screenshots/                 README 截图
├── scripts/                     发版与维护脚本
├── docs/                        开发与发布文档
└── .github/workflows/           自动构建与发布
```

## 贡献

- 提交前请确保 `./gradlew :app:assembleOpenDebug` 可以正常通过；
- 新增在线源请先阅读[开发指南](docs/online-source-development.md)，并在真机 / 模拟器上试跑；
- 翻译通过 [Crowdin](https://crowdin.com/project/j2me-loader) 提交；
- 请不要在仓库中提交游戏 ROM、签名文件或任何密钥。

## 致谢

- [nikita36078/J2ME-Loader](https://github.com/nikita36078/J2ME-Loader)：本项目的基础；
- [NaikSoftware/J2meLoader](https://github.com/NaikSoftware/J2meLoader)：最初的 J2ME Loader；
- [woesss](https://github.com/woesss) 与 [JL-Mod](https://github.com/woesss/JL-Mod)：Mascot Capsule 开源实现、音色库等大量改进；
- 所有参与测试、翻译和反馈的贡献者。

## 许可

本项目基于 [Apache License 2.0](LICENSE) 发布。

J2ME、Java 是 Oracle 的商标。本项目与 Oracle、Sun Microsystems 无隶属关系。
