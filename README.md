# 网络加速器 · Android 版

Windows 桌面版的移动端移植：用 Android 的 `VpnService` **只接管域名解析（DNS）**，为 GitHub 全站、16 个学术文献站、USDA 报告站挑选证书有效、后端正确、延迟最低的官方 IP。其余流量不经本应用、不经第三方服务器，不装证书、不需要 root。

## 与桌面版的异同

| | 桌面版（Windows） | Android 版 |
|---|---|---|
| 接管方式 | 临时设置系统代理 + Git 代理，本地 HTTP CONNECT 转发 | 系统 VPN 只路由一个虚拟 DNS 地址（`10.111.0.2/32`），只接管 DNS 查询 |
| 生效范围 | 遵守系统代理的浏览器 / git / 命令行 / 编辑器 | 全系统 App（GitHub App、浏览器、git 客户端等） |
| 优选逻辑 | 候选 IP → TLS 证书校验 + 后端正确性校验 → 取延迟最低 → 缓存 10 分钟 | 相同（见 `Config.kt` / `Resolver.kt`，与桌面版 `src/config.js`、`src/resolver.js` 同源） |
| 流量路径 | 本机直连官方 IP，TLS 端到端 | 相同：只把“域名 → 优选 IP”的答案给系统，连接仍然直连官方 IP |
| 关闭 / 异常退出 | 关窗还原；异常残留用「网络急救」 | 系统管理 VPN，关闭或进程被杀时 VPN 自动断开，网络天然恢复，无需急救 |
| 启动自检 | 打开软件检测一次，之后手动 | 打开 App 检测一次，之后手动点「重新检测」 |
| 引导 / 风格 | 首次自动一次，之后点「? 引导」；顶栏「风格」切原版 / 仿终末地风格（v1.6.1） | 相同，右上角「◐ 原版 / ◐ 仿终末地」风格切换（v1.1.2） |
| 限制 | 仅 Windows | 仅 IPv4（AAAA 查询返回空）；同一时间只能启用一个 VPN；需要系统内置 Chrome/Edge 的桌面版无此限制 |

## 工作原理（一句话）

1. 开启后系统把 DNS 查询发给 VPN 内的 `10.111.0.2`；
2. 碰到清单内域名，App 并发探测候选 IP（上游 DNS + 种子 IP + 阿里/腾讯 DoH + 同证书族/CDN 池），逐个做 TLS 握手（校验证书与主机名）并做后端正确性检查（如 `codeload.github.com` 必须是 2xx/405，其它站点排除 400/421），取延迟最低者写进 DNS 应答；
3. 设备随后直接连这个 IP，TLS 还是系统和网站之间端到端，本 App 不经手正文流量；
4. 清单外的域名、以及所有候选都失败时，原样转发上游 DNS（`223.5.5.5` / `119.29.29.29`）；
5. 结果缓存 10 分钟（失败缓存 30 秒），启动时会预热 6 个 GitHub 核心域名。

## 安装

- 已构建的 APK：`dist/github-accelerator-android-v1.1.2.apk`（约 0.6 MB，release 构建、V2 签名，minSdk 26 / Android 8.0+，targetSdk 34）。
- 传到手机后点击安装，按提示允许「安装未知应用」；首次点「开启加速」会弹出系统 VPN 授权，点确定。
- 用的是 Android 自动生成的调试签名，仅供侧载使用；如需上架应用商店，请换成正式发布密钥。
- 提示：如果手机开了「私人 DNS」或浏览器开了「安全 DNS（DoH）」，它们会绕过本 App 的 DNS 优选，请先关闭。部分国产 ROM 需要在系统设置里允许本应用后台运行，否则 VPN 可能被清理。

## 使用

1. 打开 App：自动做一次「启动自检」（直连 GitHub 的耗时与结论），之后不反复检测，需要时点「重新检测」。
2. 点「开启加速」→ 允许 VPN 授权。状态变为「已开启 · DNS 优选运行中」，通知栏出现常驻通知。
3. 访问 GitHub / 学术站，稍等片刻在「当前优选节点」查看结果；三格指标显示已优选域名数、平均延迟、DNS 查询次数。
4. 点「关闭加速」或在系统设置里断开 VPN，立即恢复。
5. 右上角「? 引导」可随时重看 5 步教程（首次启动会自动弹一次）。
6. **双界面风格（v1.1.0 起，v1.1.1 定名「仿终末地风格」）**：右上角「◐ 原版 / ◐ 仿终末地」一键换肤——原版是浅蓝白圆角卡片；仿终末地风格是纸白 `#F4F4F2` / 墨黑 `#161616` / 信号黄 `#FFFA00`、直角描边与硬阴影。选择存在 `SharedPreferences: accel_prefs → skin`（`classic` / `ef`），重启后保留，原版界面完整保留，随时可切回。

## 完全卸载（v1.1.2 起）

页面最底部有红色「完全卸载 GitHub 加速器」按钮：确认后会先关闭内置加速（停止 VPN 服务）、清除偏好设置与缓存，然后打开 Android 系统卸载确认界面；确认卸载后，系统会彻底移除应用、应用数据与专属目录。也可以在系统「设置 → 应用 → 网络加速器 → 卸载」中直接卸载（Android 会同时清除应用数据）。本应用不安装证书、不写系统级 VPN 配置，卸载后不会残留网络设置。
## 从源码构建

构建只需要两样东西（统称“构建工具链”）：**JDK 17**（编译 Kotlin）和 **Android SDK**（platform 34、build-tools 34.0.0）；再用 **Gradle 8.7** 把源码打包成 APK。三种方式任选其一：

1. **内置工具链一键构建**：直接运行本目录的 `build.cmd`（默认 `assembleRelease`；`build.cmd testDebugUnitTest` 跑单元测试，中文路径下按下面提示映射盘符）。它使用 `toolchain/` 里的 JDK 17、Gradle 8.7、Android SDK 和离线缓存，不依赖系统里装过什么，也不需要联网；构建过程用 `--no-daemon` 且 Kotlin 进程内编译，结束不留后台进程，签名用的 `debug.keystore` 与 JVM 用户目录也都指向 `toolchain/` 内，不会往系统用户目录写文件。
2. **Gradle wrapper**：`gradlew.bat assembleRelease`（首次会从官方 `services.gradle.org` 下载 Gradle 8.7，国内可能较慢）。
3. **Android Studio**：直接打开本目录，按提示使用本机已装的 JDK / SDK。

> `toolchain/` 是仅供本机使用的构建环境（约 2 GB，含 Gradle 缓存），已在 `.gitignore` 中排除，**不需要也不应该上传 GitHub**。上传仓库只需源码、文档、wrapper 脚本和可选的 `dist/` APK。

- 输出：`app/build/outputs/apk/release/app-release.apk`。
- 项目路径含中文，`gradle.properties` 里已加 `android.overridePathCheck=true`；若在本机跑单元测试遇到中文路径的类加载问题（`Gradle Test Executor ... exit value 1`），可把上级目录映射成盘符（如 `subst X: "<项目上级目录>"`）后用 `X:\android\build.cmd testDebugUnitTest` 运行，或把仓库放到纯英文路径下。
- 单元测试：`testDebugUnitTest`，对 DNS 报文、IPv4/UDP 封装与校验和、域名匹配共 7 项。

## 目录

```
android/
├─ app/src/main/java/com/aiphile/accelerator/
│  ├─ Config.kt          域名清单、种子 IP、探测参数（与桌面版同源）
│  ├─ Resolver.kt        候选收集 + TLS 握手测速 + 证书/后端校验 + 缓存
│  ├─ DnsVpnService.kt   仅接管 DNS 的 VpnService + 前台通知
│  ├─ DnsPacket.kt       DNS 查询解析 / A 记录应答 / 空应答
│  ├─ IpUdp.kt           IPv4 + UDP 报文解析与构造（含校验和）
│  ├─ UdpDns.kt          上游 UDP DNS 客户端
│  ├─ Engine.kt          UI 与服务共享的状态
│  └─ MainActivity.kt    原生界面：状态、自检、开关、指标、节点、引导
├─ app/src/test/...      报文与配置的单元测试
├─ app/src/main/res/     主题、图标、字符串
├─ build.cmd             本机一键构建脚本（调用 toolchain/）
├─ gradlew / gradlew.bat / gradle/   Gradle wrapper
├─ toolchain/            本机构建工具链（JDK 17 + Gradle 8.7 + SDK + 缓存 + 签名），不随仓库上传
└─ dist/                 已签名 APK
```

## 隐私

- 仅申请 `INTERNET`、`FOREGROUND_SERVICE`（含 specialUse）、`POST_NOTIFICATIONS`；无存储、无位置、无设备标识读取。
- 无任何统计 / 埋点 / 上报；没有第三方 SDK 依赖（除 Kotlin 标准库）。
- DoH 查询会经过阿里（dns.alidns.com）与腾讯（doh.pub）的公共 DNS 接口，与桌面版一致；域名之外的流量不经过它们。