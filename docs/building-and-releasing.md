# 构建、签名与发布

本文覆盖本地打包和 GitHub Actions 自动发布。项目要求：

| 项目 | 版本 |
| --- | --- |
| JDK | 21 |
| Gradle | 9.6（Wrapper） |
| Android Gradle Plugin | 9.4.1 |
| compileSdk / targetSdk / minSdk | 37 / 36 / 21 |
| NDK | 29.0.14206865 |

`local.properties` 里需要指向本机 Android SDK：

```properties
sdk.dir=D:/dev/Android/Sdk
```

该文件已被 `.gitignore` 忽略。

---

## 1. 本地生成签名密钥

签名文件放在仓库根目录，文件名可以自定。下面以 `release.jks` 为例。

### Windows PowerShell

```powershell
$pass = -join ((48..57) + (65..90) + (97..122) | Get-Random -Count 32 | ForEach-Object { [char]$_ })
& "C:\path\to\jdk-21\bin\keytool.exe" -genkeypair -v `
  -keystore release.jks -alias j2meloader `
  -keyalg RSA -keysize 4096 -validity 10000 -storetype PKCS12 `
  -storepass $pass -keypass $pass `
  -dname "CN=J2ME Loader Next, OU=Android, O=J2ME Loader Next, C=CN"
$pass
```

### Linux / macOS

```bash
PASS="$(openssl rand -base64 24 | tr -dc 'A-Za-z0-9' | head -c 32)"
keytool -genkeypair -v \
  -keystore release.jks -alias j2meloader \
  -keyalg RSA -keysize 4096 -validity 10000 -storetype PKCS12 \
  -storepass "$PASS" -keypass "$PASS" \
  -dname "CN=J2ME Loader Next, OU=Android, O=J2ME Loader Next, C=CN"
printf '%s\n' "$PASS"
```

把密码保存好。丢失密钥后，已安装用户无法覆盖升级。

### 写入 `keystore.properties`

在仓库根目录创建 `keystore.properties`（已被忽略，不要提交）：

```properties
storeFile=release.jks
storePassword=你的密码
keyAlias=j2meloader
keyPassword=你的密码
```

`app/build.gradle` 里已经按**仓库根目录**解析 `storeFile`，所以写相对路径即可。仓库同时提供了 `keystore.properties.example` 作为模板。

需要忽略的文件：

```gitignore
*.jks
*.keystore
*.p12
*.pfx
*.pem
*.key
release.jks
keystore/
keystore.properties
```

这些规则已经写进 `.gitignore`。

---

## 2. 本地打包

```bash
./gradlew :app:assembleOpenRelease
```

产物：

```text
app/build/outputs/apk/open/release/J2ME_Loader_Next-<versionName>-open-release.apk
```

release 变体开启了 `minifyEnabled`、`shrinkResources` 与 R8 full mode（AGP 9 默认行为，
不再设置已废弃的 `android.enableR8.fullMode`）。Rhino、在线源、Acra 等依赖反射的类
在 `app/proguard-rules.pro` 中有对应的 keep 规则；新增反射驱动的库时要同步补充。

其他常用变体：

| 任务 | 产物 |
| --- | --- |
| `:app:assembleOpenRelease` | 开源渠道包 |
| `:app:assembleFdroidRelease` | F-Droid 渠道包 |
| `:app:assemblePlayRelease` | Play 渠道包 |
| `:app:assembleOpenDebug` | 调试包（applicationId 带 `.debug`） |

Windows PowerShell 同样直接运行：

```powershell
.\gradlew.bat :app:assembleOpenRelease
```

如果 `keystore.properties` 不存在，release 变体不会使用签名配置，产物不可直接分发。正式发布前务必确认签名文件存在。

---

## 3. GitHub Actions 自动打包

工作流文件：`.github/workflows/release.yml`

触发方式：

- 推送形如 `v*` 的 tag，例如 `v1.9.2`；
- 在 Actions 页面手动 `Run workflow`（只构建并上传 artifact，不创建 Release）。

流程：

1. `actions/checkout@v7`，`fetch-depth: 0`（dev 变体需要 `git rev-list` 计数）；
2. `actions/setup-java@v6` 安装 Temurin JDK 21；
3. `gradle/actions/setup-gradle@v6` 配置 Gradle 缓存并校验 Wrapper；
4. 安装 `platforms;android-37.0`、`build-tools;37.0.0` 与 `ndk;29.0.14206865`；
5. 从 Secrets 还原 `release.jks`，写出 `keystore.properties`；
6. 矩阵构建 `open`、`fdroid` 两个 release 变体；
7. `actions/upload-artifact@v7` 上传 APK；
8. tag 触发时 `actions/download-artifact@v8` 汇总，生成 `SHA256SUMS.txt`，由 `softprops/action-gh-release@v3` 创建 GitHub Release。

### 需要配置的 Secrets

在仓库 `Settings → Secrets and variables → Actions` 添加：

| Secret | 内容 |
| --- | --- |
| `KEYSTORE_BASE64` | `release.jks` 的 Base64（单行，不要换行） |
| `KEYSTORE_PASSWORD` | keystore 密码 |
| `KEY_ALIAS` | `j2meloader` |
| `KEY_PASSWORD` | key 密码（PKCS12 通常与 store 密码相同） |

生成 Base64：

```powershell
# Windows PowerShell：写入文件，方便复制
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) |
  Set-Content -NoNewline release.jks.b64
```

```bash
# Linux
base64 -w0 release.jks > release.jks.b64

# macOS
base64 -i release.jks -o release.jks.b64
```

复制 `release.jks.b64` 的全部内容填入 `KEYSTORE_BASE64`，然后删除本地 `.b64` 文件。

### 发布一个版本

先改 `app/build.gradle` 里的 `versionCode` / `versionName`，再提交并打 tag：

```bash
git tag v1.9.2
git push origin v1.9.2
```

工作流构建完成后会自动创建 GitHub Release，并附上：

- `open` / `fdroid` 两个 APK；
- `SHA256SUMS.txt`。

也可以先在 Actions 页面手动运行一次，确认 APK 能正常构建，再打 tag。

### 一键发版脚本

`scripts/release.py` 把“改版本号 → 提交 → 打 tag → 推送”合并成一步，
需要 Python 3.8+，只依赖标准库。

```bash
# 在当前版本上自增并发布
python scripts/release.py --bump patch    # 1.9.1 -> 1.9.2
python scripts/release.py --bump minor    # 1.9.1 -> 1.10.0
python scripts/release.py --bump major    # 1.9.1 -> 2.0.0

# 指定版本号
python scripts/release.py 1.9.3
```

可选参数：

| 参数 | 说明 |
| --- | --- |
| `--dry-run` | 只打印将要发生的变更 |
| `--version-code N` | 手动指定 versionCode（默认当前值 +1） |
| `-y, --yes` | 跳过确认提示 |

脚本会先校验：当前分支为 `master`、工作区干净、`origin` 存在、tag 未占用、
新版本号大于旧版本。任何一项不满足都会中止，不会产生提交。

推送 `v*` tag 后，GitHub Actions 自动构建 `open` 与 `fdroid` 两个 release 包并发布。

---

## 4. 版本号

- `versionCode` / `versionName` 在 `app/build.gradle` 的 `defaultConfig` 中；
- `open` 变体带 `-open` 后缀，`play` 带 `-play` 后缀，`dev` 带 `-dev-<git提交数>` 后缀；
- `dev` 变体通过 `git rev-list HEAD --count` 生成版本号。没有 git 历史时会回退为 1，保证源码压缩包也能配置构建；
- CI 使用 `fetch-depth: 0`，确保拿到完整提交数。

发布新版本时，至少修改：

```groovy
versionCode 104
versionName "1.9.2"
```

---

## 5. 常见问题

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `Keystore was tampered with, or password was incorrect` | Base64 被换行截断，或密码错误 | 重新生成单行 Base64，核对密码 |
| `Cannot recover key` | key 密码与 store 密码不一致 | PKCS12 下把两者设为相同 |
| 安装时 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | 新旧包签名不同 | 卸载旧包，或始终使用同一 keystore |
| `SDK location not found` | 没有 `local.properties` / `ANDROID_HOME` | 写入 `sdk.dir`，或在 CI 设置 SDK |
| NDK 下载失败 | 版本未安装或 license 未接受 | `sdkmanager --install "ndk;29.0.14206865"` 并接受 license |
| `git rev-list` 报错 | 浅克隆或没有 git 历史 | CI 使用 `fetch-depth: 0`；本地脚本已回退为 1 |
| `Android NDK: Your Android application project path contains spaces` | 项目路径含空格，NDK 拒绝构建 | 把仓库移到无空格路径；Windows 可用目录联接：`mklink /J C:\j2me "D:\path with space\J2ME Loader Next"`，再用 `gradle -p C:\j2me` 构建 |
