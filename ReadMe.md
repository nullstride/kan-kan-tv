# KanKan TV（看看电视）— Android IPTV 播放器

看看电视是一款面向 Android 手机、平板和 Android TV 的开源 IPTV 播放器。内置中国大陆 31 个省级地区的节目源目录，也支持导入自定义 M3U 播放列表。可用电视遥控器或触屏操作，支持高清/4K 播放、快速切台、频道收藏、网络检测和组播扫描。

> **本项目仅供学习、交流和技术研究。** 项目不运营电视频道，不提供订阅账号或节目内容授权。请仅使用你有权访问的节目源。

## 看看电视 1.4.0 更新

- **内置节目源扩展到全国**：覆盖中国大陆 31 个省级地区，联通、移动、电信合计提供 83 个「地区 × 运营商」组合的内置列表。北京保留三网聚合；没有内置列表的组合仍可导入自己的 M3U。
- **选源更直观**：首次打开按「地区 → 宽带运营商 → 使用并播放」操作。设置中可以先预览频道数量和检测网络，再决定是否保存。手机和平板用触屏操作，电视可用方向键、确定键和返回键。
- **切台更顺畅**：等待新频道首帧时保留原画面，同时显示目标频道和缓冲状态；连续选台只加载最后选中的频道。UTV 内核检测到画面停滞时会尝试恢复一次。
- **播放失败时更容易找原因**：先尝试当前频道的备用线路；遇到网络问题时可自动抽查当前节目源，并按结果提示检查 Wi-Fi、IPTV 专网或组播转发。检测可以取消，不会擅自切换地区或运营商。
- **界面和开屏**：调整频道侧栏和弹窗的液态玻璃效果，更新海岸等待页与浪花动效；冷启动加入水波折射和字标过渡，修复旧版 Android 的渲染兼容和网络提示遮挡。开屏音效是可选资源，公开源码构建默认静音。
- **直播控制和列表管理**：遥控器双击 OK 暂停或恢复，手机可从「更多」操作。UTV 渐进式 TS 播放支持最长 1 分钟暂停，恢复后以 1.5 倍速追赶直播。可手动浏览公共共享列表，上传自己的列表前会再次确认；开机自动启动默认关闭。

暂停、频道列表分享和开机启动参考了 [上游 uTV v1.4.0 的实现](docs/upstream-integration-20261112.md)。设备和观看上报、上游自动更新仍保持关闭。

## 内置节目源来源

| 范围 | 来源 | 本项目如何使用 |
| --- | --- | --- |
| 北京以外的地区：主要来源 | [xisohi/CHINA-IPTV](https://github.com/xisohi/CHINA-IPTV/tree/4d81a4ae4c0608202d5f53120f3c6e137b4ae573)，固定提交 `4d81a4a` | 从目录中的组播和单播列表提取频道名称、分组和播放地址。 |
| 北京以外的地区：补充来源 | [imDazui/Tvlist-awesome-m3u-m3u8](https://github.com/imDazui/Tvlist-awesome-m3u-m3u8/tree/e2c4e42154a6726e76efad43188a61c6a61f11a8)，固定提交 `e2c4e42` | 从按地区与运营商整理的 M3U 中补充未收录的候选线路。 |
| 北京 | 项目原有五份 M3U；北京联通的时移和电信频道表曾随 [anITer/utv v1.3.1](https://github.com/anITer/utv/tree/89640d06cd65fcbaca7cd9116c3e14a3a97b566f) 更新。历史频道资料参考 [wuwentao/bj-unicom-iptv](https://github.com/wuwentao/bj-unicom-iptv)，联通时移格式参考 [zzzz0317/beijing-unicom-iptv-playlist](https://github.com/zzzz0317/beijing-unicom-iptv-playlist) | 保留联通、移动的精选与完整列表，以及电信列表。北京三网聚合由应用合并北京三家运营商的列表。 |

[节目源目录清单](app/src/main/assets/regional/catalog.json)记录了外省数据的原始文件路径、来源仓库和校验值，以及北京五份 M3U 的文件名和校验值。外省目录随应用打包，生成时会去重并过滤含账号、鉴权参数或占位内容的地址，详见[地区节目源说明](docs/regional-sources-and-network-guidance-20261103.md)。用户导入的 M3U 和手动浏览的公共共享列表不计入内置目录。

## 节目源与网络

- 首次打开时可按地区选择内置节目源，也可导入自己的 M3U 列表。北京列表另有联通、移动、电信及三网聚合选项。
- 内置目录仅供参考。频道能否播放取决于所在地区、运营商网络和节目源状态，可在播放器菜单中使用“网络检测”确认。
- 联通、电信等组播源通常需要对应运营商的 IPTV 网络；家庭 Wi-Fi 可通过自己配置的 udpxy 或正确的组播转发使用。
- 开源版本的移动列表保留频道与基础地址，已移除上游账号及鉴权查询参数。部分频道需要导入你有权使用的 M3U 列表。
- 自定义 M3U 导入、播放及导出默认在本地；只有明确确认“分享至服务器”才会将列表上传至上游公共服务器。

## 1.3.4 历史更新

- 节目源检测最多抽查 4 个不同频道，代理或组播失败后补测另一种连接方式，减少漏判。
- 首次使用默认 UTV（ExoPlayer）内核，已保存的内核选择保持有效。
- 更新北京电信频道表和扫描端口，并支持北京联通时移回看（基于 uTV 1.3.1）。频道和 IPTV 网络支持时，电视全屏长按 OK 2 秒，手机从“更多 → 时移回看”进入；点击直播时间返回直播。
- 设备与频道观看上报继续关闭。

## 功能

- UTV/ExoPlayer、Ijk 与系统播放器；硬件解码、MP2 软件伴音和错误回退。
- RTP/UDP 直连、路由器 udpxy、本地组播代理；频道搜索、分组和收藏。
- 手机/平板触控与 Android TV 遥控器，深色玻璃界面及横屏适配。
- 组播扫描、自定义播放列表导入导出、独立 POSIX 巡检脚本。
- 设备上报及上游自动更新关闭；许可在设置的“频道管理 → 开源许可”中离线查看。

## 构建

需要 JDK 17、Android SDK 34。Debug 使用 Android 默认调试签名，Release 保持未签名；请自行在本地签名，勿提交密钥。

```text
# Windows 原生 CMD
tools\aio.cmd build --isolated-network

# Linux/macOS
chmod +x gradlew
./gradlew testDebugUnitTest assembleDebug
```

APK 位于常规的 app/build/outputs/apk/；Windows 隔离验证构建位于 build/network-validation/app/outputs/apk/。

应用包名为 `com.kankan.iptv`。包名变更后会作为独立应用安装，原应用的设置与收藏不会自动迁移。

```text
node --test tools/privacy-check.test.js
node tools/privacy-check.js history HEAD
node tools/public-release-check.js
node tools/native-libraries.js verify
```

巡检脚本示例：`sh check_iptv_m3u.sh -f own-playlist.m3u --no-screenshot`。完整参数用 `--help` 查看；请只检测自己有权访问的网络。

## 开源与第三方代码

应用基于 [anITer/utv](https://github.com/anITer/utv) 开发，根 [MIT 许可证](LICENSE) 保留上游署名。FFmpeg/ijkplayer 与 MP2 衍生部分采用 LGPL-2.1-or-later；部分渲染示例采用 Apache-2.0。组件范围和版权见 [第三方声明](THIRD_PARTY_NOTICES.md)，不要把第三方部分一概视为 MIT。

本仓库同时提供原生库对应的完整源码归档、源码补丁、精确二进制校验与构建入口，见 [原生库说明](native/README.md)。发布 APK 时请同时提供这些源码和许可材料。

感谢 bilibili/ijkplayer、FFmpeg、ExoPlayer、anITer/utv、zzzz0317/beijing-unicom-iptv-playlist、AndroidLiquidGlassView，以及 wuwentao/bj-unicom-iptv 对 IPTV 频道事实与网络知识的整理。频道事实参考不构成对节目内容的授权；巡检脚本采用本项目独立实现。

[贡献说明](CONTRIBUTING.md) · [使用隐私](PRIVACY.md) · [安全反馈](SECURITY.md) · [播放器架构](docs/player-architecture.md)
