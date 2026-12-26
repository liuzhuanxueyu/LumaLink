# LumaLink — 局域网互传（手机 / 电脑 ⇄ 电视）

LumaLink 是一款局域网文件互传工具：**手机、电脑、电视三端互通**，无广告、不依赖外网服务器，可离线使用，专门照顾老安卓电视（最低 Android 5.1.1，全程遥控器操作）。

> GitHub 仓库：[liuzhuanxueyu/LumaLink](https://github.com/liuzhuanxueyu/LumaLink) · 成品下载：[Releases](https://github.com/liuzhuanxueyu/LumaLink/releases/latest)（`LumaLink-TV-v1.0.0.apk` + `LumaLink-PC-v1.0.0.zip`）

| 电视端 | 手机端 | 删除确认 |
| --- | --- | --- |
| ![TV](docs/screenshots/tv-home.png) | ![phone](docs/screenshots/phone-home.png) | ![delete](docs/screenshots/delete-confirm.png) |

| 网页端（电脑） | 网页端（手机） | 扫码打开 |
| --- | --- | --- |
| ![web desktop](docs/screenshots/web-desktop.png) | ![web mobile](docs/screenshots/web-mobile.png) | ![qr popup](docs/screenshots/web-mobile-qr.png) |

## 能做什么

- **电视端**：装一个 APK，打开即自动开服务，屏幕显示二维码、网址和 4 位连接码，右侧是收到的文件列表；方向键选择、确定键打开文件/安装 APK、菜单键（或长按）删除。
- **手机端**：零安装。相机或微信扫电视上的二维码，或在浏览器打开网址输入连接码，即可上传、下载、删除。
- **电脑端**：浏览器打开电视地址就能把文件传到电视（零安装）；也可以运行 `pc\server.js` 让电脑当接收端，或用 `pc\send.js` 从命令行把文件/整个文件夹推到电视或电脑。
- **双向互传**：上传、列表、下载（支持断点续传）、删除；单文件上限 64 GB，重名自动改名为 `xxx (1).mp4`，不会覆盖。
- **局域网直连**：不经过外网，无广告；每次启动随机生成 4 位连接码。

## 三端怎么用

### 1. 电视端（Android 5.1.1 及以上）

1. 把 `LumaLink-TV-v1.0.0.apk` 拷到 U 盘插电视安装（或电脑上 `adb install -r`）；Android 5.1.1 需先在 设置 → 安全 里勾选「未知来源」。
2. 打开「LumaLink」：左侧白卡是二维码，下方是 `http://电视IP:8989` 和 **连接码 XXXX**。连上 Wi-Fi 或网线后二维码会自动出现。
3. 遥控器操作：**方向键**选择列表；**确定键**打开文件（APK 进系统安装器）；**菜单键 / 长按确定键**删除。
4. 收到的文件保存在 `/sdcard/Download/LumaLink/`。

### 2. 手机 / 电脑 → 电视（零安装网页端）

1. 手机扫电视上的二维码（或浏览器打开 `http://电视IP:8989` 输入连接码）。
2. 选择文件或拖进虚线框，支持多选、查看进度；传完自动出现在「设备上的文件」列表里。
3. 列表里可以「下载」或「删除」；网页右上角「扫码打开」会生成当前地址的二维码，方便另一台手机扫码接力。

### 3. 电脑端

**电脑当接收端（手机 → 电脑）**：解压 `LumaLink-PC-v1.0.0.zip`，双击 `LumaLink-PC\LumaLink-PC.cmd`；或命令行（零依赖，Node.js 16+）：

```powershell
node pc\server.js                       # 默认保存到 pc\收到的文件
node pc\server.js --dir "D:\传输文件" --name 书房电脑 --port 8989
```

窗口会打印访问地址（带连接码）并自动打开浏览器，手机/电视浏览器打开该地址即可互传。参数：`--dir --port --name --code --no-open --help`。

**命令行推到电视 / 电脑（电脑 → 电视）**：

```powershell
node pc\send.js "http://192.168.1.50:8989/?k=K7M2" "D:\电影\测试.mp4"
node pc\send.js "http://192.168.1.50:8989/?k=K7M2" "D:\安装包\某应用.apk" "D:\照片"
```

## 常见问题

- **手机打不开电视给的地址？** 确认手机和电视连的是同一个路由器，且路由器没有开启「AP 隔离 / 访客网络」；电视显示「未连接局域网」或 `169.254.x.x` 说明电视没拿到正确 IP，连上 Wi-Fi 或网线后会自动刷新。
- **端口被占用？** 电视端和电脑端会从 8989 起自动 +1 顺延（最多 12 次），以界面实际显示的端口为准。
- **连接码会变吗？** 每次启动随机生成，运行期间不变；`server.js` 可用 `--code` 固定。
- **电脑端打不开？** 检查 Windows 防火墙是否允许 Node.js 通过专用网络，或手动放行端口：`netsh advfirewall firewall add rule name="LumaLink" dir=in action=allow protocol=TCP localport=8989`。

## 说明

- 电视端为原生 Java Android 应用（无 Gradle、无第三方 UI 库）；电脑端为零依赖的 Node.js 脚本；网页端按 ES5 + XHR 编写，兼容主流手机浏览器与微信/QQ 内置浏览器。
- 二维码编码/解码使用 [ZXing](https://github.com/zxing/zxing) core 3.5.3（Apache-2.0，仅打包进 TV 端，未修改）。
- TV APK 使用仓库内自动生成的本地测试密钥签名（`tv-app/keystore/tv-transfer.jks`，口令 `android`，证书 CN=LumaLink）；长期自用可替换成自己的签名，升级安装需同一签名。