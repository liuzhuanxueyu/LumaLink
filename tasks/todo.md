# 任务清单（V1.0）

- [x] T1 传输核心：Json/Util/StoredFile/FileStore（文件名清洗、重名、MD5 ID）
- [x] T2 传输核心：HttpRequest/HttpResponse/HttpServerCore（Chunked、Content-Length、Range）
- [x] T3 传输核心：TransferApi（/ /qr.js /api/info /api/files /api/upload /api/download /api/delete，连接码鉴权）
- [x] T4 JVM 测试入口 + Python 接口测试，Java 核心全绿（CoreSelfTest 24/24，接口测试 72/72）
- [x] T5 Node 端 server.js（协议镜像）+ send.js + 启动脚本，同一套接口测试全绿（dist 成品 72/72）
- [x] T6 网页端 index.html（ES5，上传队列/进度/列表/下载/删除/连接码/扫码弹窗），浏览器 E2E 25/25
- [x] T7 qr.js 纯 JS 二维码编码器 + ZXing 解码校验（9/9）
- [x] T8 Android 壳层：AppServer/NetUtil/QrView/MainActivity/LocalFileProvider/FileOpener + 布局资源 + 图标
- [x] T9 build.ps1 构建签名 → dist\LumaLink-TV-v1.0.0.apk，apksigner/aapt2 校验
- [x] T10 （可选）模拟器安装冒烟测试：Android 15 模拟器实测安装/启动/上传/列表/遥控器按键/打开图片/调起安装器/持久化，接口测试对 APK 内置服务 71/71
- [x] T11 README 使用说明 + 打包 PC 端 zip（dist\LumaLink-PC\ 与 dist\LumaLink-PC-v1.0.0.zip）

- [x] T12 更名 LumaLink：应用名/包名（com.lumalink.transfer）/网页/PC 端/文档/图标横幅统一更名；顺带修复冷启动网络晚就绪时界面卡在「未连接局域网」（MainActivity 前台每 2 秒复查 IP）；重新构建并复测（Java 72/72、Node 72/72、浏览器 E2E 25/25、二维码 9/9、模拟器实测）

## 构建过程中发现并修复的问题
- 模拟器冷启动后偶发 `NetUtil.pickIp()` 在网卡就绪前返回 null，界面停在「未连接局域网」不会自己恢复：已在 MainActivity 前台加 2 秒轮询 `refreshNetwork()`，IP 变化时自动刷新出二维码。
- 更名重建时重新生成了签名密钥（证书 CN 改为 LumaLink），包名变更后与旧版互不覆盖。
- aapt2（Windows）用 `-A` 打包 assets 时，本地文件头里的条目名是反斜杠（`assets/web\index.html`），模拟器实测 `AssetManager.open("web/index.html")` 报 FileNotFoundException。
  修复：aapt2 link 不再带 `-A`，改由 `tv-app/pack_apk.py` 重新打包时以正斜杠统一写入 assets 与 classes.dex，并与 zipalign/apksigner 兼容（已复测通过）。