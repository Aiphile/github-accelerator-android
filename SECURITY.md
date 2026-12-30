# Security Policy / 安全政策

## Supported versions / 支持范围

仅最新发布版本获得安全修复。APK 使用 Android 构建工具自动生成的标准 debug 签名
（`C=US, O=Android, CN=Android Debug`，不含任何个人身份信息），仅通过本仓库的
GitHub Release 直接侧载分发，不面向应用商店。

## Reporting a vulnerability / 漏洞反馈

如发现安全问题，请通过 GitHub 的 **Security → Report a vulnerability** 私密渠道提交，
不要在公开 Issue 中披露细节。

Please report security issues privately via **Security → Report a vulnerability**.
Do not disclose details in public issues.

## Privacy statement / 隐私说明

- 应用仅申请 `INTERNET`、`FOREGROUND_SERVICE`（含 specialUse）、`POST_NOTIFICATIONS`；
  无存储、位置或设备标识读取权限，无统计埋点、无上报、无第三方 SDK 依赖（除 Kotlin 标准库）。
- `VpnService` 只接管 DNS 查询：清单内域名返回优选后的官方 IP，设备随后直连该 IP，
  TLS 由系统与网站端到端建立，正文流量不经本应用、不经第三方服务器。
- 从 v1.1.2 起，页面底部提供「完全卸载 GitHub 加速器」：停止 VPN、清除偏好设置与缓存，再打开系统卸载确认；系统卸载会移除应用及其数据。
- DoH 候选探测使用阿里（dns.alidns.com）与腾讯（doh.pub）公共 DNS 接口；
  清单外域名原样转发上游公共 DNS（`223.5.5.5` / `119.29.29.29`）。

## 审计命中说明 / Audit findings

发布前已执行「发布前脱敏体检」「隐私泄露审核」「上线审计」「二进制/APK 展开审计」
与「DEX 全量字符串专项」，所有命中均已逐条核验，无真实个人信息或凭据：

- 源码与文档中的公网 IP 全部属于公开服务的官方地址（GitHub / Azure、GitHub Pages、
  Cloudflare anycast、USDA 政府云段的公开服务，以及国内公共 DNS 入口），
  仅作为域名解析失败时的种子地址、上游入口与单元测试示例数据，是程序功能必需的
  结构性数据，替换会直接破坏连接，因此保留原文。
- `VpnService` 使用的虚拟网卡与虚拟 DNS 地址属于 Android VPN 内部保留地址，
  只路由 `/32` 的 DNS 查询，不是设备或用户的真实内网拓扑，同为功能必需常量。
- 仓库与 APK 中均无 Token、私钥、硬编码口令、真实家目录路径、真实邮箱或手机号；
  APK 仅含矢量图标资源，无位图；本机构建工具链 `toolchain/`（含签名材料与缓存）
  已完全排除，不入库。
