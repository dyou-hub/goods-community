# 谷子掌柜

谷子掌柜是一个面向大学生的动漫周边收藏社区。用户可以布置公开掌柜、展示自己的 Goods、在单件藏品下发表评论，也可以发布出售意向并通过私聊联系卖家。

当前提供 Android 局域网试用版。安卓客户端和后端各自构建，通过 HTTPS API 通信。课堂展示时，可以在 Mac 上运行后端，用同一可互通 Wi-Fi 下的安卓手机试用。

## 主要功能

| 页面 | 功能 |
| --- | --- |
| 首页 | 刷新和浏览公开掌柜，按热门标签筛选，搜索掌柜和标签 |
| 交易 | 发布出售意向、填参考价或选择私聊议价、收藏和下架商品 |
| 消息 | 按联系人收发私聊，从商品详情直接联系卖家 |
| 掌柜 | 上传藏品照片和评语，编辑封面、主题、标签、置顶和展品顺序 |
| 账号中心 | 注册登录、修改学校、上传或更换头像、查看个人交易、管理拉黑账号及切换账号 |

## 项目结构

```text
android/
  app/           应用入口、主题和 APK 构建
  core/          数据模型、HTTPS API、会话与更新检查
  features/      注册登录、首页、掌柜、交易和消息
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

这会添加样例帐户、收藏和在售商品。首次运行生成的登录密码保存在本机 `server/data/goods-demo-accounts.json`。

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

发布新版时，先增加 Android 的 `versionCode` 并使用同一个签名构建。然后在 `server/` 运行 `./publish-update.sh`。已支持应用内更新的客户端会在启动时查询并下载新版，安装由 Android 系统确认。构建和发布的完整参数见 [安卓说明](android/README.md) 和 [服务端说明](server/README.md)。

## 仓库内容

源码、测试和生成的示例素材可以随仓库分发。真实 SQLite 数据、私聊、用户上传图片、账号密码文件、局域网 TLS 证书和私钥、签名密钥以及本机 APK 由 `.gitignore` 排除。课堂要求截图也留在本机。

当前启动和打包脚本用于可信局域网试用。准备公网部署前，请使用正式域名与 HTTPS 证书，限制认证接口请求频率，并清理共享密码的测试账号。
