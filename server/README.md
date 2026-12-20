# MacBook Air 服务端

## 首次启动

在终端进到本目录，安装服务端依赖并运行。

```bash
cd server
python3 -m venv .venv
.venv/bin/pip install -e .
./run-lan.sh
```

脚本会检测当前网络接口的 IPv4，换网后直接运行 `./run-lan.sh` 即可。也可以用 `./run-lan.sh <Mac 局域网 IPv4>` 指定地址，或用 `./run-lan.sh --address` 只查询自动检测的地址。端口已经有服务时，脚本会提示占用情况。如果要使用其他端口，在命令前设置 `GOODS_PORT`。服务进程随终端运行，按 Ctrl+C 停止。再次启动只需运行脚本，SQLite 与 TLS 文件会保留在 `data/`。

将两台手机接入同一可互通的 Wi-Fi，并确认 Mac 保持唤醒。APK 已写入打包时的服务器地址。若 Wi-Fi 为客户端隔离网络，使用允许设备互访的网络。Mac 换 IP 后，在新网络上重新运行脚本。服务端用同一局域网 CA 为新 IP 签发 HTTPS 证书。新版 App 出现连接失败时可修改服务器 IP，无需为新 IP 重新打包。更新了服务端源码后，请在原终端停止旧进程再启动。保留 `data/tls` 中的 CA 文件，便于换网时继续使用已安装的 APK。

## 开发验证

```bash
.venv/bin/pip install -e '.[test]'
.venv/bin/python -m unittest discover -s tests -v
```

测试使用临时数据库，覆盖账号注册和登录、谷子多图、排序与点赞、交易和评论、好友申请与搜索、消息未读计数，以及 APK 更新发布。

## 发布应用内更新

安卓端首次装入支持更新的版本后，打开和返回 App 时会查询同一个 Mac API，停留在前台期间每 60 秒查询一次。没有新版或服务暂时离线时，可以继续使用 App。

1. 在安卓工程增加 `versionCode`，并按需更新 `versionName`。用原来的签名重新构建 APK。
2. 在 `server/` 使用 Android SDK Build Tools 验证并发布安装包。

   ```bash
   ./publish-update.sh
   ```

   默认使用 `../android/dist/goods-lan.apk`。也可传 APK 的绝对路径。如果 SDK 不在默认位置，设置 `ANDROID_HOME` 或 `GOODS_ANDROID_BUILD_TOOLS`。

发布脚本从 APK 读取包名、版本和签名，计算文件校验值，然后原子切换 `data/updates/latest.json`。服务器每次收到版本查询都会读取这份清单。运行发布命令时，让原服务终端继续运行即可。如果更新包含服务端代码变更，请在原服务终端按 Ctrl+C，再执行 `./run-lan.sh`。旧进程仍会使用它启动时加载的接口。

## 加载演示内容

在 `server/` 执行 `PYTHONPATH=src python3 scripts/seed_demo.py`，会为当前数据库加入四个演示掌柜、十二件收藏和八条在售记录。若使用了虚拟环境，请用 `.venv/bin/python`。重复运行保留已有记录。演示账号密码只写入数据库旁的私有 JSON 文件，图片与示例定义位于 `demo_assets/`。

如需更多首页内容，运行 `PYTHONPATH=src .venv/bin/python scripts/seed_demo.py --gallery`。该命令为本地数据库增加 50 个公开掌柜，每个包含头像、藏品封面、简介和标签。重复运行不会重复创建账号或覆盖头像。素材位于 `demo_assets/gallery/`，这些图片由 imagegen 生成，主题包括星空、森林、海洋、茶会、节庆与旅行。
