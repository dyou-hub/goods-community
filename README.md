# 谷子掌柜

谷子掌柜是一个面向大学生的动漫周边收藏社区。用户可以发布谷子、布置个人收藏主页、和同好私聊，也可以发布在售信息。

当前提供 Android 局域网试用版。安卓客户端和后端独立构建，通过 HTTPS API 通信。可以在 Mac 上启动后端，用接入同一可互通 Wi-Fi 的安卓手机试用。

## 主要功能

| 页面 | 功能 |
| --- | --- |
| 首页 | 每件谷子独立展示，可按标签筛选、搜索名称和标签。支持最新动态和热度排序，热度按点赞数从高到低，同赞时较新发布的在前。 |
| 谷子详情 | 一件谷子最多 5 张照片。点图可全屏查看和双指放大，支持点赞和独立评论。点击发布者头像或名称可进入对方主页。 |
| 谷子 | 查看自己的收藏主页，点击封面上传图片。未指定封面时使用最近发布的一件谷子的首图。可编辑或删除自己发布的谷子。 |
| 交易 | 发布带最多 5 张照片的在售信息，可填固定价或选择私聊议价。支持同校筛选、收藏、联系卖家和下架。 |
| 消息 | 集中显示私聊、自己发布的谷子的评论和收到的好友申请，并显示未读数。底部好友栏可打开好友主页，搜索入口可查找站内用户并发送好友申请。 |
| 我的 | 从右上角头像进入，可发布谷子或出售商品、编辑收藏主页、查看收藏和个人交易。再次点击头像进入账号设置，修改头像、显示名称、密码和学校。 |

## 项目结构

```text
android/
  app/           应用入口、主题和 APK 构建
  core/          数据模型、HTTPS API、会话与更新检查
  features/      注册登录、首页、谷子、交易和消息
server/
  src/goods_api/
    api/         FastAPI 路由和接口参数
    services/    认证和业务规则
    repositories/ 数据访问
    db/          SQLite 初始化与表结构
  scripts/       HTTPS 证书、示例数据和 APK 更新发布工具
  tests/         后端接口测试
  demo_assets/   可公开的合成示例素材与数据定义
```

客户端使用 Kotlin、Jetpack Compose 和 Retrofit。后端使用 Python、FastAPI 和 SQLite。

## 本地运行

### 1. 在 Mac 上启动后端

需要 Python 3.11 或以上，以及支持 `-addext` 的 OpenSSL。以下命令从项目根目录执行。

```bash
cd server
python3 -m venv .venv
.venv/bin/python -m pip install -e .
./run-lan.sh
```

脚本会检测 Mac 当前局域网 IPv4，并在默认端口 `8443` 提供 HTTPS 服务。请保持这个终端开着。按 `Ctrl+C` 停止服务，SQLite 数据和 TLS 文件保留在 `server/data/`。

如需可浏览的样例，在另一个终端进入 `server/` 执行：

```bash
PYTHONPATH=src .venv/bin/python scripts/seed_demo.py
```

这会添加样例账号、收藏和在售商品。首次运行生成的登录密码保存在本机 `server/data/goods-demo-accounts.json`。如需更多首页数据，可加 `--gallery` 加载 50 个样例收藏主页。

### 2. 构建并安装 Android APK

需要 JDK 17、Gradle 8.14.3、Android SDK 平台 35 和 Build Tools 35.0.0。确认 Gradle 在 `PATH` 中，并通过 `ANDROID_HOME` 或 `android/local.properties` 指定 Android SDK 路径。

从项目根目录执行：

```bash
cd android
./build-lan.sh
```

构建结果为 `android/dist/goods-lan.apk`。安装到 Android 10 或以上的手机，手机和 Mac 连接同一可互通的局域网。App 打开会自动连接打包时预置的地址。连接失败时，可以点「修改服务器 IP」，输入 Mac 终端显示的新地址。注册用户名使用英文字母、数字或下划线。

## 测试与应用内更新

从 `server/` 执行后端测试：

```bash
.venv/bin/python -m pip install -e '.[test]'
.venv/bin/python -m unittest discover -s tests -v
```

发布新版时，先增加 Android 的 `versionCode` 并使用同一个签名构建。然后在 `server/` 运行 `./publish-update.sh`。客户端会在打开 App、回到前台时立即检查更新，留在前台时每 60 秒检查一次。发现新版会下载，安装由 Android 系统确认。只发布新版 APK 时，可以让服务器继续运行。改过后端代码时，在原终端按 `Ctrl+C`，然后重新执行 `./run-lan.sh`。构建和发布的完整参数见 [安卓说明](android/README.md) 和 [服务端说明](server/README.md)。

## 仓库内容

源码、测试和生成的示例素材可以随仓库分发。真实 SQLite 数据、私聊、用户上传图片、账号密码文件、局域网 TLS 证书和私钥、签名密钥以及本机 APK 由 `.gitignore` 排除。

当前启动和打包脚本用于可信局域网试用。准备公网部署前，请使用正式域名与 HTTPS 证书，限制认证接口请求频率，并清理共享密码的测试账号。
