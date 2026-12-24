<h1 align="center">Saplingagent 手机版</h1>

<p align="center">
  <img src="assets/brand/saplingagent-growth-logo.png" alt="Saplingagent — 从科技幼苗到参天大树" width="280">
</p>

<h3 align="center">完整运行在安卓手机上的 AI 工作台。</h3>

<p align="center">
  和 AI 对话、构建并修改自己的应用，还能让 Agent 操作手机上的其他应用。<br>
  项目、代码和对话都保存在手机本地。
</p>

<p align="center">
  <a href="README.md">English</a> · <strong>简体中文</strong>
</p>

<p align="center">
  <a href="https://github.com/extendmachine/saplingagent-phone/releases/latest"><strong>下载 APK</strong></a> &nbsp;·&nbsp;
  <a href="https://clawtask.xin/"><strong>种子商店</strong></a> &nbsp;·&nbsp;
  <a href="#install">安装</a> &nbsp;·&nbsp;
  <a href="docs/android-install.html#zh">安卓指南</a> &nbsp;·&nbsp;
  <a href="kernel/android-app/README.md">从源码构建</a>
</p>

<p align="center"><sub>内核 1.0.4 · ARM64 Android 8.0+ · MIT 开源 · 允许商业使用</sub></p>

## 这是什么

Saplingagent 手机版是 [Saplingagent](https://github.com/extendmachine/Saplingagent) 的安卓版本。一个应用 **Saplingagent（本机）** 里自带精简的 Debian 系统、Node.js 和完整的 Saplingagent 项目。打开后，网页界面、后端服务和 AI Agent 都直接在手机上运行，不需要电脑或服务器。

- **对话即开发。** 从一个聊天页面开始，让 AI 修改界面、增加功能、编写代码；项目保存在手机上这个应用的私有存储里。
- **手机控制（可选）。** 开启无障碍服务后，Agent 可以读取屏幕、点击、输入、滚动、按键，并打开应用或链接。例如打开 Chrome 搜索内容并总结结果。
- **装好即可离线启动。** 依赖和 Grok Build CLI 已预装在 APK 里，全新安装启动时不需要再下载；调用模型时需要联网。
- **默认私密。** 只有本应用自己的页面能访问项目的本地服务，手机上的其他应用会被拒绝。APK 不含任何账号或历史记录。

## 种子商店

在 **[种子商店](https://clawtask.xin/)** 找到用 Saplingagent 做出来的现成应用和灵感：好应用，自己开发。

<a id="install"></a>

## 安装

**要求：** ARM64 安卓手机，Android 8.0 及以上，约 1.5 GB 可用空间。APK 约 430 MB。

1. 从[最新发布页面](https://github.com/extendmachine/saplingagent-phone/releases/latest)下载 `Saplingagent-Android-Standalone-<版本>-<提交>.apk`。每个文件都附有 `.sha256` 校验文件。
2. 在手机上打开 APK。应用使用本地签名，安卓会要求确认安装（“继续安装”）。
3. 打开 **Saplingagent（本机）**。首次启动会解压系统和项目，请保持亮屏，直到出现聊天页面。
4. 按提示允许应用**后台运行**（电池优化豁免）。部分手机（例如 ColorOS）在应用设置里还有单独的“允许后台活动”开关。
5. 打开**设置 → 配置 AI** 连接账号。Grok Build 已在手机上验证：登录，或导入它的账号文件。完成 AI 设置后会回到聊天页面。
6. 可选：在安卓“设置 → 无障碍”中开启 **“Saplingagent 手机控制”**，让 Agent 可以操作其他应用。

更新时直接安装新版 APK 覆盖旧版，项目和对话会保留。卸载应用会删除它的存储，包括项目。

## 安全使用手机控制

开启手机控制后，Agent 能做的事和你的手指在屏幕上能做的一样。只在需要时开启，并留意它的操作。

- 网页和其他应用里的文字会传给模型，页面中可能藏有误导它的指令；在付款、发消息或账号页面不要让 Agent 无人看管地运行。
- 安卓系统自己的提示（打开其他应用、授权等）请由你本人处理。
- 项目与无障碍服务之间的桥接只监听手机本机回环地址，并且只接受本应用的密钥。

## 保持运行

应用通过安卓前台服务运行项目。AI 任务进行时会保持手机唤醒，并提示保持亮屏。厂商的省电管理仍可能停止后台应用；如果锁屏后回复中断，请检查第 4 步里的后台运行设置。

## 其他运行方式

- **Termux：** 使用发布页面里的 `Saplingagent-Android-<版本>-<提交>.zip`，在已有的 Termux 环境里运行同一个项目。参见[安卓指南](docs/android-install.html#zh)。
- **电脑：** 每次发布也包含 macOS、GNU/Linux 和 Windows 源码包。电脑端的安装和使用说明见 [Saplingagent](https://github.com/extendmachine/Saplingagent) 和[使用文档](docs/index.html)。

## 自行构建 APK

从已提交的版本构建本地签名的 APK，需要 Docker（ARM64 Linux 运行环境）、`bsdtar`、Node、JDK 17+、Android SDK 35 和 Build-Tools 36.0.0：

```bash
bash kernel/android-app/build-standalone.sh HEAD
adb install -r dist/Saplingagent-Android-Standalone.apk
```

构建时会按手机内的实际路径预装全部依赖，因此生成的 APK 可以离线启动。覆盖升级已安装的应用必须使用同一把签名密钥。详见 [Android 应用构建与设置](kernel/android-app/README.md)。

## 项目结构

| 路径 | 内容 |
| --- | --- |
| `front/` | 聊天页面，以及从它成长出来的应用 |
| `backend/` | Agent 运行时、工作区、应用构建器和 MCP 工具（包括 `phone_*` 工具） |
| `kernel/` | 安装、重启、AI 配置和引擎；`kernel/android-app/` 是安卓应用，`kernel/ios-app/` 是原生 [iOS 版](kernel/ios-app/README.md)（用 Xcode 从源码构建） |
| `docs/` | 面向使用者的说明文档 |

每次发布都包含四个源码包（macOS、GNU/Linux、Windows、安卓 Termux）和独立版 APK，各附 SHA-256 文件，均由发布提交构建。参见 [CHANGELOG](CHANGELOG.md) 和[发布规则](contracts/release.md)。

<a id="license"></a>

## 许可证

Saplingagent 以 [MIT 许可证](LICENSE) 开源，允许商业使用：无需另行授权或支付费用，即可使用、修改、再分发和销售。再分发副本或主要部分时，请保留 [LICENSE](LICENSE) 中的版权和许可声明，包括上游仓库地址 **https://github.com/extendmachine/Saplingagent**。

第三方组件、AI 账号和服务商服务适用各自的条款和费用；参见 [NOTICE](NOTICE) 和 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。本软件按 LICENSE 所述“按原样”提供，不附带任何担保。
