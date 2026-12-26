# Spec: LumaLink（TV Transfer）— V1.0

> 按 addyosmani/agent-skills 的 `spec-driven-development` 模板编写：先写清目标、边界与可验证的验收标准，再进入实现。

## Objective

给「老安卓电视（Android 5.1.1）＋ 手机 ＋ 电脑」三端提供一套**局域网互传文件**的软件：

- **电视端**：原生 Android APK（minSdk 22，遥控器方向键可操作），启动即内置 HTTP 服务，屏幕展示二维码与访问地址，接收手机/电脑上传的 APK、视频、照片、文档；对收到的文件支持遥控器直接打开/安装/删除；同时允许手机/电脑从电视下载这些文件（电视 → 手机/电脑）。
- **手机端**：零安装，扫电视上的二维码（或浏览器输入地址＋连接码）即可上传、下载、删除；也可直接当接收端（装同一个 APK）。
- **电脑端**：零安装浏览器页面（同上）；另附零依赖的 Node.js 小工具 `server.js`，让电脑自己当接收站（电脑 ↔ 手机，无需电视），以及 `send.js` 一条命令把文件推到电视/电脑。

成功标准：电视安装 APK 后，同一 Wi-Fi 下手机/电脑扫码即可在浏览器里把文件传进电视并出现在电视列表里；电视上按确定键能直接安装 APK 或播放视频；全程无广告、无外网依赖、源码可读可改。

## Tech Stack

- 电视 App：纯 Java 7 语法 + Android Framework（无 AndroidX / 无 Gradle），`minSdk 22 / targetSdk 29`，QR 生成用 ZXing core 3.5.3（已放 `tv-app/libs/`）。构建脚本 `tv-app/build.ps1` 直接调用 aapt2 → javac → d8 → zipalign → apksigner。
- 核心传输层：`com.lumalink.transfer.core`（纯 JDK/Android 通用代码，不依赖 Android API），可被 JVM 测试直接驱动，也可打进 APK。
- 网页端：单文件 ES5 + 原生 XHR，无外部资源、无 CDN、无框架，老 WebView 也能跑。
- 电脑端：Node.js ≥ 16 标准库（`http/fs/path/os/crypto`），零 npm 依赖。
- 测试：Python 3 标准库 HTTP 测试套件（同一套用例分别打到 Node 服务器与 Java 核心服务器）＋ ZXing 解码校验 JS 二维码。

## Commands

```
# 构建 TV APK（产物到 dist\LumaLink-TV-v1.0.0.apk）
pwsh -File D:\Downloads\tv-transfer\tv-app\build.ps1

# 编译并运行 Java 核心的 HTTP 服务器（供 JVM 集成测试）
<见 tv-app\test\run-core-tests.ps1>

# 跑接口测试（Node 端 / Java 核心端）
python tests\test_server.py --base http://127.0.0.1:8989 --code TEST

# 启动 PC 端
D:\nodejs\node.exe pc\server.js --dir "D:\Downloads\tv-transfer\pc\收到的文件"

# 电脑命令行推文件到电视
node pc\send.js "http://192.168.1.101:8989/?k=AB12" D:\some\video.mp4
```

## Project Structure

```
SPEC.md / README.md          规格与使用说明
shared/web/index.html        网页端（手机/电脑共用，构建时复制进 APK assets 与 PC 包）
shared/web/qr.js             纯 JS 二维码编码器（网页里“手机扫码打开”用）
tv-app/                      Android 电视端工程
  AndroidManifest.xml
  build.ps1                  一键构建 APK 的脚本（不依赖 Gradle）
  libs/zxing-core-3.5.3.jar  QR 编码
  src/com/lumalink/transfer/core/   纯 Java 传输核心（HTTP 服务、文件库、路由、工具）
  src/com/lumalink/transfer/        Android 界面层（MainActivity、QrView、AppServer…）
  res/  assets/  keystore/
  test/                      核心层 JVM 测试入口
pc/server.js / send.js       电脑端服务与命令行发送工具
tests/                       接口测试 & 二维码解码校验
dist/                        最终产物（APK、PC 端压缩包）
```

## Code Style

- 核心层只用 Java 7 语法与 API（无 lambda、无 `java.nio.file`、无 `java.util.Base64`、无 `String.join`），保证 Android 5.1.1 与 JDK 21 都能编译运行。
- 所有跨端协议字段以小写下划线命名；JSON 手写序列化并统一走 `Json.escape`。
- 每个网络入口都先校验连接码 `k`，文件名一律经 `FileStore.sanitizeName`，文件 ID 一律是「文件名的 MD5」，**从不把客户端传来的路径拼进文件系统路径**。

```java
// 例：安全取文件 —— 客户端只传 id，服务端在当前目录列表里按 md5(name) 反查
StoredFile f = store.find(req.param("id"));
if (f == null) return json(404, err("not_found"));
```

## Testing Strategy

- 接口级集成测试（`tests/test_server.py`）：上传（中文名、重名、非法字符、路径穿越、空文件、分块传输、二进制校验）、下载（完整/断点 Range/非法 Range/中文文件名头）、删除、鉴权（缺码/错码/Header/查询参数）、方法不允许、404。
- Java 核心与 Node 服务跑同一套用例，保证两端协议完全一致。
- `qr.js` 生成的矩阵交给 ZXing 解码，校验文本一致。
- Android 壳层（Activity/QrView/Provider）通过 `build.ps1` 编译、签名、`apksigner verify`、`aapt2 dump badging` 校验；条件允许时用本机模拟器安装实测。

## Boundaries

- **Always**：改完核心层跑接口测试；新增/修改文件名处理同时补测试；对外回复给出真实可复现的命令。
- **Ask first**：引入任何第三方依赖；改动公网/路由器/防火墙；把 APK 安装到真机。
- **Never**：上传内容出局域网；在代码里写死密钥；静默吞掉上传中途失败的文件（必须删 `.part`）；记录用户文件内容。

## Success Criteria

1. `dist\LumaLink-TV-v1.0.0.apk` 存在、签名校验通过、`minSdkVersion=22`、含 LAUNCHER 与 LEANBACK_LAUNCHER。
2. `tests/test_server.py` 对 Node 端与 Java 核心端全部通过。
3. 网页端在 360px 手机宽度与桌面宽度下均可用：选文件/拖拽 → 进度 → 列表刷新；可下载、删除；连接码流程可用。
4. 电视端 UI 所有交互仅用方向键＋确定键＋菜单键即可完成；文件行有清晰焦点态。
5. 断网/无 Wi-Fi 时 App 不崩溃并给出明确提示；端口被占用自动顺延。

## Out of Scope (Deferred — V2 候选)

- mDNS/UDP 自动发现（V1 靠扫码/输网址，最稳）
- 断点续传、文件夹整目录上传、剪贴板/文字互传
- DLNA 投屏（继续用 LeanCast）/ 屏幕镜像
- iOS 原生 App、Windows 原生 GUI（V1 用浏览器与 Node CLI 覆盖）
- 传输加密与配对确认弹窗（V1 依赖家庭局域网 + 4 位连接码）

## Open Questions

- 电视真机的实际分辨率/遥控器按键差异 → 布局用 dp + 标准 ListView 焦点机制，待真机验证后微调。
- 老电视存储空间较小时是否需要自动清理策略 → V1 只提供手动删除。