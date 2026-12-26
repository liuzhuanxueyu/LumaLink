# LumaLink v1.0.0 — 局域网互传（手机 / 电脑 ⇄ 电视）

> 原名「大屏快传」，v1.0.0 起启用英文名 **LumaLink**（Luma 光 + Link 连接）：应用名、二维码页面、PC 端与命令行工具、包名（`com.lumalink.transfer`）、收件目录（`Download/LumaLink/`）全部统一更名。
>
> GitHub 仓库：[liuzhuanxueyu/LumaLink](https://github.com/liuzhuanxueyu/LumaLink) · 成品下载：[Releases](https://github.com/liuzhuanxueyu/LumaLink/releases/latest)（`LumaLink-TV-v1.0.0.apk` + `LumaLink-PC-v1.0.0.zip`）

局域网互传工具：**手机 / 电脑 ⇄ 电视** 三端互通，无广告、无外网服务器、可离线使用，专门照顾老安卓电视（最低 Android 5.1.1，API 22，遥控器操作）。

- **电视端**：装一个 APK，打开即自动开服务，屏幕左边显示 **二维码 + 网址 + 4 位连接码**，右边是收到的文件列表；方向键选择、确定键打开/安装 APK、菜单键（或长按）删除。
- **手机端**：**零安装**。相机/微信扫电视上的二维码，或浏览器打开网址输入连接码，即可上传、下载、删除；装同一个 APK 也能当接收端（手机 ↔ 手机 / 手机当电视用）。
- **电脑端**：浏览器打开电视地址就能把文件传到电视（零安装）；想让电脑当接收端（手机 → 电脑）时，运行 `pc\server.js`（零依赖 Node.js）；还可以用 `pc\send.js` 从命令行把文件/整个文件夹推到电视或另一台电脑。

| 电视端（横屏 960×540dp 布局） | 手机端界面 | 删除确认（菜单键/长按） |
| --- | --- | --- |
| ![TV](docs/screenshots/tv-home.png) | ![phone](docs/screenshots/phone-home.png) | ![delete](docs/screenshots/delete-confirm.png) |

| 网页端（电脑浏览器） | 网页端（手机浏览器） | 扫码打开弹窗（纯 JS 二维码） |
| --- | --- | --- |
| ![web desktop](docs/screenshots/web-desktop.png) | ![web mobile](docs/screenshots/web-mobile.png) | ![qr popup](docs/screenshots/web-mobile-qr.png) |

> 截图由模拟器（Android 15，960×540 + 160dpi）和 Edge 桌面/手机视口实测截取，存于 `docs/screenshots/`。

---

## 一、三端怎么用

### 1. 电视端（Android 5.1.1 及以上）

1. 把 `dist\LumaLink-TV-v1.0.0.apk` 拷到 U 盘插电视安装；或在电脑上 `adb connect 电视IP:5555` 后 `adb install -r dist\LumaLink-TV-v1.0.0.apk`。
   - Android 5.1.1 安装路径：设置 → 安全 → 勾选「未知来源」→ 用电视自带的文件管理器/ES 文件浏览器打开 APK 安装。
2. 打开「LumaLink」：
   - 左侧白卡里是二维码，下方是 `http://电视IP:8989` 和 **连接码 XXXX**（每次启动随机 4 位，字母表去掉了容易看混的 0/O/1/I/L）。
   - 若显示「未连接局域网」，把电视连上 Wi-Fi 或网线即可，连上后二维码会自动出现（不用重启 App）。
3. 遥控器操作：
   - **方向键**：在右侧文件列表移动；
   - **确定键**：APK → 调系统安装器；视频 / 图片 / 音频 / 文档 → 交给对应播放器/查看器打开；
   - **菜单键 / 长按确定键**：删除当前选中的文件（弹确认框）。
4. 文件保存位置：优先 `/sdcard/Download/LumaLink/`（即系统「下载」目录下的「LumaLink」文件夹，文件管理器里也能直接看到）；
   - 首次启动会申请存储权限（Android 5.1.1 是安装时授权，不弹窗）；在 Android 6+ 上如果拒绝授权，会自动回退到 `/sdcard/Android/data/com.lumalink.transfer/files/received`，网页互传不受影响。屏幕底部「保存到：」实时显示当前目录。
5. Android 8.0+ 首次装 APK：确定键会先跳到系统「允许安装未知应用」页面，打开开关返回，再按一次确定即进入系统安装器（实测截图 `docs/screenshots/install-apk.png`）。

### 2. 手机 / 电脑 → 电视（零安装网页端）

1. 手机相机、微信「扫一扫」或浏览器扫电视上的二维码 → 打开 `http://电视IP:8989/?k=连接码`；也可以手动输入 `http://电视IP:8989`，页面会弹窗让你填连接码。
2. 「选择文件」或把文件拖进虚线框：支持多选、拖拽、串行队列，显示百分比与速度，可取消 / 重试 / 移除；上传完成自动出现在下方「设备上的文件」列表，电视端列表同时刷新。
3. 列表里点「下载」→ 浏览器直接下载（支持断点续传的单段 Range）；点「删除」→ 二次确认后删除。
4. 网页右上角「扫码打开」会生成当前地址的二维码（纯 JS 编码器 `qr.js`，不联网），方便另一台手机扫码接力。

### 3. 电脑端（两种用法）

**用法 A：电脑当接收端（手机 → 电脑，不需要电视）**

```powershell
# 方式 1：双击  dist\LumaLink-PC\LumaLink-PC.cmd
# 方式 2：命令行（零依赖，Node.js 16+）
node pc\server.js                       # 默认保存到 pc\收到的文件
node pc\server.js --dir "D:\传输文件" --name 书房电脑 --port 8989
```

窗口会打印：

```
  设备名称 : 书房电脑
  保存目录 : D:\传输文件
  访问地址 : http://192.168.1.101:8989/?k=K7M2   (WLAN)
  连接码   : K7M2
```

自动弹出浏览器（`--no-open` 可关闭）。手机/电视在浏览器打开该地址即可上传、下载、删除。参数：`--dir --port --name --code --no-open --help`。

**用法 B：从命令行把文件推到电视 / 电脑（电脑 → 电视）**

```powershell
# 地址就是电视屏幕上显示的完整地址（带 ?k=）
node pc\send.js "http://192.168.1.50:8989/?k=K7M2" "D:\电影\测试.mp4"
node pc\send.js "http://192.168.1.50:8989/?k=K7M2" "D:\安装包\某应用.apk" "D:\照片"
node pc\send.js http://192.168.1.50:8989 --code K7M2 "D:\电影\测试.mp4"
```

- 可一次传多个文件或整个文件夹（递归）；显示每个文件的进度与速度；重名自动改名为 `xxx (1).mp4`，不会覆盖。
- 先 `GET /api/info` 校验连接码，错误会立即提示，不会白传。

---

## 二、协议与 API（Java 核心与 Node 实现完全一致）

短连接 HTTP/1.1，每个请求 `Connection: close`；端口默认 `8989`，被占用自动 +1 顺延（最多尝试 12 个）。

| 方法 | 路径 | 鉴权 | 说明 |
| --- | --- | --- | --- |
| GET | `/` | 免 | 单文件网页端 `index.html`（内联 CSS/JS，无外链） |
| GET | `/qr.js` | 免 | 网页端「扫码打开」用的纯 JS 二维码编码器 |
| GET | `/favicon.ico` | 免 | 204 |
| GET | `/api/info` | 要 | `{ok, name, platform, version}` |
| GET | `/api/files` | 要 | `{ok, files:[{id, name, size, mtime, kind}]}`，`id = md5(文件名)`，`kind ∈ apk/video/image/audio/archive/doc/file` |
| POST | `/api/upload?name=xxx` | 要 | 请求体为原始字节（`Content-Length` 或 `chunked`，上限 64 GB）；先写隐藏的 `.upload-*.part` 再原子改名；重名自动加 ` (1)`/` (2)`；中途断开/长度不符自动删半成品；返回 `{ok, file}` |
| GET | `/api/download?id=xxx` | 要 | 文件下载；支持单段 Range（`bytes=a-b` / `a-` / `-n`），越界 416 + `Content-Range: bytes */size`；响应头含 `Content-Disposition: attachment; filename="ASCII 兜底"; filename*=UTF-8''…`、`Accept-Ranges: bytes`、`X-Content-Type-Options: nosniff`、`Cache-Control: no-store` |
| POST | `/api/delete?id=xxx` | 要 | 删除文件 `{ok:true}` |

- **鉴权**：`/api/*` 全部需要 4 位连接码，三选一：query `?k=XXXX`、Header `X-Code: XXXX`、Cookie `kc=XXXX`。
- **错误**：JSON `{ok:false, error:"auth_required|missing_name|missing_id|not_found|method_not_allowed|range_not_satisfiable|file_too_large|upload_failed"}`，HTTP 状态码对应 401/400/404/405/416/413/500。
- **文件名清洗 `sanitizeName`**（Java 与 Node 逐字节一致）：剥掉目录（`/`、`\`）；`<>:"/\|?*` 及控制符替换为 `_`；去首尾空格和点；空名或纯点回退为 `file`；Windows 保留名（CON/PRN/AUX/NUL/COM1-9/LPT1-9）前加 `_`；UTF-8 字节数 > 180 时截断并保留扩展名。
- **二维码**：TV 端用 ZXing core 3.5.3（`tv-app/libs/zxing-core-3.5.3.jar`，Apache-2.0）把 `http://IP:PORT/?k=CODE` 画到自定义 `QrView`；网页端二维码用自写的 `shared/web/qr.js`（Byte 模式、纠错 M、版本 1–10、8 种掩码按惩罚分择优），已用 ZXing 解码校验 9/9。

---

## 三、和成熟项目的关系（为什么不用现成的）

| 方案 | 优点 | 对「老 Android 5.1.1 电视 + 遥控器」的短板 | LumaLink 的做法 |
| --- | --- | --- | --- |
| **LocalSend** | 跨平台、开源、体验成熟 | 双端都要装 App；界面为触屏设计，电视遥控器很难操作；v1.17.0 是最后支持 Android 5/6 的版本（新版本已放弃老系统） | 电视端原生 APK 专为方向键/确定键/菜单键设计；手机电脑零安装 |
| **SFTTV（Send Files to TV）** | Android TV 生态里较成熟，1.3.4 支持到 Android 5.0 | 电视和手机两端都要装 App，且发送时要在手机上反复点选；收完文件后打开/安装路径依赖系统文件管理器 | 电视端一个 APK 即可收；手机用浏览器就发；收到的列表可直接遥控器打开/安装/删除 |
| **SMB 共享** | 电脑/电视系统级支持，传大文件稳 | 要开共享、配账号，老电视常无自带 SMB 客户端，跨网段/防火墙麻烦 | 纯 HTTP，浏览器和 APK 都能当客户端，零配置 |
| **网页接收类** | 对遥控器最友好 | 通常只有单向上传（手机 → 电视），电脑端能力弱 | 同一套协议双向：上传 + 列表 + 下载（含 Range）+ 删除；电脑还能当接收站 |

---

## 四、关于 `addyosmani/agent-skills`：适合这个项目吗？

**结论：适合作为「开发流程」借鉴，不是传输协议/组件库。**

- 该仓库是面向 AI 编码 Agent 的工程方法论技能包（26 个 skill：`spec-driven-development`、`planning-and-task-breakdown`、`incremental-implementation`、`test-driven-development`、`security-and-hardening` 等），不含任何现成的文件传输代码。
- 本项目的实际用法：
  1. 按 `spec-driven-development` 先写 `SPEC.md`（目标 / 技术栈 / 命令 / 目录结构 / 代码风格 / 测试 / 边界 / 成功标准 / Out of Scope），把 64 GB 上限、文件名清洗规则、连接码鉴权、Android 5.1.1 约束、安全边界先定死，再动手；
  2. 按 `incremental-implementation` 做垂直切片：传输核心（Java）→ JVM 入口 + 接口测试 → Node 镜像实现 → 网页端 → 浏览器 E2E → Android 壳层 → 模拟器冒烟，每一片都「实现 → 测试 → 验证」再进下一片；
  3. 测试先行：同一套 `tests/test_server.py` 同时打 Java 核心（PC 上跑的 JVM 版）、Node 服务、模拟器里 APK 的内置服务，保证两份实现协议逐条一致。
- 不适合的部分：它不是传输框架，不能替代自己写 HTTP 核心、二维码、UI；`security-and-hardening` 这份原文抓取失败未读，安全实践（鉴权、路径清洗、防目录穿越、`nosniff`、`no-store`）是按通用 Web 安全常识做的。

---

## 五、目录结构

```
tv-app/                  Android 电视端（无 Gradle，纯 Java 7 + android.* Framework）
  AndroidManifest.xml
  src/com/lumalink/transfer/
    core/                纯 Java 传输核心（不依赖 android.*，JVM 可直接跑测试）
      BuildInfo Json Util StoredFile ApiException FileStore
      HttpRequest HttpResponse HttpServerCore TransferApi
    AppServer NetUtil QrView FileListAdapter MainActivity FileOpener LocalFileProvider
  res/                   values / drawable(矢量) / layout(TV 横屏) / layout-port(手机竖屏) / mipmap-*(PNG 图标)
  assets/web/            构建时从 shared/web 复制（index.html、qr.js）
  libs/zxing-core-3.5.3.jar
  build.ps1              一键构建：aapt2 → javac → d8 → pack_apk.py → zipalign → apksigner
  pack_apk.py            重新打包 APK（标准化条目名、注入 classes.dex 与 assets）
  gen_icons.ps1          生成图标与 TV 横幅 PNG（System.Drawing）
  keystore/tv-transfer.jks  自动生成的本地签名密钥（口令 android，仅本地测试用）
shared/web/              网页端源文件（index.html + qr.js），三端共用同一份
pc/                      Node 端：server.js（电脑接收站）、send.js（命令行推送）、web/（副本）
tests/                   测试套件（接口测试 / 二维码校验 / 浏览器 E2E，运行产物输出到 tests/out）
docs/screenshots/        界面截图
dist/                    成品
  LumaLink-TV-v1.0.0.apk
  LumaLink-PC/           server.js send.js web/ LumaLink-PC.cmd 使用说明.txt
  LumaLink-PC-v1.0.0.zip
SPEC.md                  规格说明        tasks/todo.md  任务清单
```

---

## 六、重新构建与测试

环境：Windows + PowerShell 7 + JDK 21（`D:\rea\jdk21\jdk-21.0.13.1+2`）+ Android SDK（`D:\AndroidStudioSDK`，build-tools 36.0.0、platforms/android-35）+ Node.js 24（`D:\nodejs\node.exe`）+ Python 3。

```powershell
# 构建 TV APK（产物 dist\LumaLink-TV-v1.0.0.apk，含 v1+v2+v3 签名与 apksigner/aapt2 自动校验）
pwsh -File tv-app\build.ps1

# 重新生成图标/横幅（改了 gen_icons.ps1 才需要）
pwsh -File tv-app\gen_icons.ps1

# 1) Java 核心：javac 编译 + CoreSelfTest(24 项) + 启动 JVM 服务器跑接口测试(72 项)
pwsh -File tests\run-core-tests.ps1

# 2) Node 端：起服务后跑同一套接口测试
D:\nodejs\node.exe pc\server.js --dir tests\out\node-recv --port 18991 --code AB12 --name 书房电脑 --no-open
python tests\test_server.py --port 18991 --code AB12 --root tests\out\node-recv

# 3) 二维码编码器校验（qr.js 生成矩阵 → ZXing 解码比对，9/9）
& "D:\rea\jdk21\jdk-21.0.13.1+2\bin\javac.exe" -encoding UTF-8 -cp tv-app\libs\zxing-core-3.5.3.jar -d tests\qr_check\out tests\qr_check\QrCheck.java
D:\nodejs\node.exe tests\qr_dump.js | & "D:\rea\jdk21\jdk-21.0.13.1+2\bin\java.exe" -cp "tv-app\libs\zxing-core-3.5.3.jar;tests\qr_check\out" QrCheck

# 4) 网页端浏览器 E2E（Edge headless + CDP，手机 390×844 与桌面 1180×860 视口，25 项）
D:\nodejs\node.exe tests\browser_test.js
```

> 改了 `shared/web/*` 后需要同步到 `pc/web/` 与 `tv-app/assets/web/`（`build.ps1` 会自动复制到 assets）。

### 已验证清单（本机实测）

| 项目 | 结果 |
| --- | --- |
| Java 核心自测 `CoreSelfTest` | 24 / 24 通过 |
| 接口集成测试 `tests/test_server.py` 打 JVM 版 Java 核心 | 72 / 72 通过 |
| 同一套接口测试打 Node `server.js`（含 `dist\LumaLink-PC` 成品） | 72 / 72 通过 |
| 同一套接口测试打**模拟器里 APK 的内置服务**（adb forward） | 71 / 71 通过（未传 `--root`，少一条磁盘级断言） |
| 网页端二维码 `qr.js` ZXing 解码校验 | 9 / 9 通过 |
| 浏览器 E2E（上传/进度/取消/重试/下载/删除/连接码/扫码弹窗/响应式） | 25 / 25 通过 |
| APK 签名校验（`apksigner verify`） | v1 / v2 / v3 均通过；`aapt2 dump badging`：minSdk 22、targetSdk 29、label LumaLink、LAUNCHER + LEANBACK_LAUNCHER、banner、provider |
| **模拟器冒烟（Android 15 x86_64，`-no-window`，APK 包名 `com.lumalink.transfer`）** | 安装成功（label LumaLink）；启动后自动开 8989 端口，二维码 / 地址 / 连接码 / 空列表渲染正常（`phone-home.png` 竖屏、`tv-home.png` 960×540 横屏 TV 布局）；`send.js` 推送 4 个文件（png / mp4 / apk / txt）全部到达、列表实时刷新；方向键下移选中、菜单键弹出删除确认（`delete-confirm.png`）、确认后删除；确定键打开 PNG → 系统相册正常显示（新 authority 的 content:// 授权成功）；确定键打开 APK → 调起系统安装器「是否更新此应用」（`install-apk.png`，首次未授权时会先跳「允许安装未知来源应用」）；杀掉进程重启后列表仍在；**冷启动时若网络尚未就绪，界面每 2 秒复查一次地址，连上后自动出现二维码**（Web API 删除文件后界面自动刷新计数） |
| **真机实测（乐视电视，Android 5.1.1）** | APK 安装成功，已实际完成手机/电脑 ⇄ 电视的局域网互传 |

### 尚未验证 / 已知限制

- **真机覆盖范围**：已在乐视电视（Android 5.1.1）上安装并成功互传；另一台长虹电视因系统锁定、禁止安装第三方 APK，无法安装（厂商限制，无法绕过）。模拟器（API 35）覆盖了其余交互分支；Android 5.1.1 上打开各类文件依赖电视自带的相册/播放器，未逐类真机验证：建议传一张图片和一个小 APK，确认列表出现且能打开/安装。
- 电视端判断 `UI_MODE_TYPE_TELEVISION` 才加全屏沉浸标志；部分国产老电视盒子的系统 `uiMode` 仍上报为普通模式，此时状态栏可能仍然显示（不影响功能，横屏布局照常使用）。
- 电视端列表打开文件依赖系统里有对应播放器/查看器；系统里没有任何能处理该类型的应用时会提示「没有能打开该应用」。
- 网页端按 ES5 + XHR2 编写，覆盖主流手机浏览器与微信/QQ 内置浏览器；不支持 IE9 及以下。
- `dist\LumaLink-TV-v1.0.0.apk` 使用仓库内自动生成的本地密钥签名（`tv-app/keystore/tv-transfer.jks`，口令 `android`，证书 CN=LumaLink）；自己长期使用可替换成自己的签名，升级安装需同一签名。更名时包名从旧的 `com.daping.kuaichuan` 改为 `com.lumalink.transfer` 并重新生成了密钥：如果测试装过更名前的旧 APK，请先卸载它再装新版（两者包名不同，会并存）。
- 仅监听局域网，没有 HTTPS / 传输加密（内网自用场景，连接码仅做简单访问隔离）。

---

## 七、常见问题（FAQ）

- **手机打不开电视给的地址？**
  1. 确认电视和手机连的是同一个路由器（电视插网线、手机连同一路由器的 Wi-Fi 也可以）；
  2. 路由器关了「AP 隔离 / 访客网络」——隔离状态下设备之间不能互访；
  3. 电视屏幕 `http://` 后面若是 `169.254.x.x` 或显示「未连接局域网」，说明电视没拿到正确 IP；
  4. 如果 PC 端 `server.js` 打不开，检查 Windows 防火墙弹窗是否点了「允许（专用网络）」，或手动放行：`netsh advfirewall firewall add rule name="LumaLink" dir=in action=allow protocol=TCP localport=8989`。
- **端口被占用？** 电视端和电脑端都会自动从 8989 起 +1 顺延（最多 12 次），以屏幕/窗口里实际显示的端口为准。
- **想知道会占多少流量 / 能不能传大文件？** 走局域网，不经过外网；单文件上限 64 GB；上传是边收边写盘（`.part` 临时文件），不会整包读进内存，中途取消/断线不留垃圾。
- **连接码会变吗？** 每次启动电视端/PC 端随机生成新连接码；同一进程运行期间不变。`server.js` 可用 `--code` 固定。
- **同一台电脑多个网卡（比如同时插网线 + 开热点）用哪个 IP？** 电视端优先 `wlan*`，其次 `eth*/en*/usb*/rndis*`，忽略回环与 `169.254.*`；PC 端启动横幅会在地址后标注所用网卡名称。

---

## 八、致谢与许可

- 二维码编码/解码：[ZXing](https://github.com/zxing/zxing) core 3.5.3（Apache-2.0），仅作为 `tv-app/libs/zxing-core-3.5.3.jar` 打包进 TV 端，未修改。
- 开发方法论参考：[addyosmani/agent-skills](https://github.com/addyosmani/agent-skills)（spec-driven-development、incremental-implementation 等流程思路，未拷贝其代码）。
- 本项目自身代码由本次任务生成，可自由使用和修改。