# 液态玻璃实现记录 · 2026-10-26

## 范围与基线

实际开发基线是 `6e1c865`，包含已经提交的设置分类重构。初始文档中的 `f73318f` 不是本次实际 HEAD。开始前保存了 117 个文件以及原 APK；不重置已有工作，不提交或推送。

备份：`../../../backups/20261026-liquid-glass/`。`manifest.json` 记录文件指纹；`baseline.apk` 是开始时 APK，`baseline-rebuilt.apk` 是当前基线源码重新构建的 APK。备份含本机构建配置，保持在本地，不作为公开交付内容。

本轮 MainActivity 只新增玻璃高光和按钮动画挂接；网络、播放器、配置持久化、频道库和扫描实现未修改。设置分类、全部原功能及已有图标均保留。

## 开源适配与许可证

采用 [QmDeve/AndroidLiquidGlassView](https://github.com/QmDeve/AndroidLiquidGlassView) 的 AGSL 光学代码，固定源码提交 `d4238c557e46271f29ec0e3d3ee211bcf58dc2e0`。

开发前下载核验 Maven `com.qmdeve.liquidglass:core:1.1.0`：AAR manifest 的 minSdk 为 24，aar-metadata 的 minCompileSdk 为 37，不能直接用于当前 minSdk21 / compileSdk34 工程。因此只移植 MIT 授权着色器，不引入整个 View 库和依赖，不提高工具链或系统门槛。

- 原始 MIT 头保留在 `app/src/main/res/raw/liquidglass_effect.agsl`。
- 完整许可证随 APK 打包：`app/src/main/assets/licenses/AndroidLiquidGlassView-MIT.txt`。
- 本地补丁：视频边界外返回黑色；五点空间滤波；轻微三通道色散取代七通道以控制开销；相邻帧时间混合；亮背景亮度压缩以保证文字可读。
- 未复制 Kyant Backdrop、Prismal 或 Cloudy 的代码；这些只参与方案调研。

## 实现结构

| 文件 | 职责 |
| --- | --- |
| VideoGlass | 共用一份背景采样、面板坐标映射、方向高光、前后台和可见性调度 |
| GlassLens | API33 隔离类；BitmapShader → RuntimeShader，只有背景经过折射 |
| GlassCaptureGate | 单请求所有权、切台代次、暂停/销毁时丢弃过期回调 |
| GlassMotion | 不消费触摸；190ms 焦点/按压/取消动画，尊重系统关闭动画 |
| GlassLabActivity（debug 源集） | 棋盘格、纯色、照片、SurfaceView/TextureView 测试片；没有桌面入口，不在 release 中 |

视频渲染方式保持原样：SurfaceView 用 PixelCopy，TextureView 用 getBitmap，示意图从 ImageView 取样。前景文字和图标由 Android 正常绘制，不进入 shader。共享采样长边 640px；静态图缓存；每次最多一个在途请求；已经交给 HWUI 的 bitmap 不主动 recycle。

初版在 Android 13 及以上使用 AGSL；旧系统或 shader 初始化/绘制异常使用可读毛玻璃。旧系统光学路径的后续修复见下节。`glass_force_fallback` 是 debug Intent 开关，不进入用户设置。

### Android 12 光学兼容修复（2026-11-03）

旧实现将 API21–32 全部降级为长边 160px、约 900ms 更新一次的模糊背景，并叠加较重的蓝灰渐变。Android 12 设备上因此只剩深色面板，缺少液态玻璃的折射、高光与原色透出。

- `GlassCompat` 在后台线程通过 OpenGL ES 2 渲染，复用 APK 中的 `liquidglass_effect.agsl`，仅转换语言入口、向量类型和纹理取样。圆角距离场、边缘折射、色散、方向光照、Regular 亮部压缩和散射参数与现有光学实现共用；没有另写一套染色材质冒充液态玻璃。
- 只渲染可见面板的背景，打包到有尺寸上限的图集后交给 Android 绘制；文字和图标继续正常绘制。SurfaceView 仍用 PixelCopy，TextureView 仍用 getBitmap，不改变播放内核或视频层。
- 兼容光学路径使用 960px 长边采样、40ms 最小采样间隔和 48ms 帧间过渡；面板隐藏即停止采样，静态背景缓存，焦点光照变化时更新静态材质。后台 GPU 资源随控制器销毁释放。
- 光学渲染失败时记录原因，API31+ 可使用隔离的 `GlassBlur`/RenderEffect 模糊背景；其他系统继续 CPU 模糊。可读材质的采样提高至 320px、80ms 间隔，减轻固定染色；采样失败时保留半透明表面。debug 强制降级开关仍可测试 CPU 路径。
- Android 13+ 的 AGSL 主路径、最低系统版本和依赖不变。OpenGL 版本从现有随包资源读取着色器，其原始署名与 MIT 许可证保持原样。

验证：独立源码快照构建通过，161 项单元测试零失败、零跳过，包含 API21/28/31 材质创建以及颜色保留、圆角裁切、CPU 帧间过渡、采样失败透明度和过期光学帧隔离检查。HBN-AL00 / Android 12 / API31 实机的照片、棋盘、白底、黑底、强制 CPU、SurfaceView、TextureView、隐藏面板场景均已执行；日志确认 OpenGL 光学实现实际初始化，无渲染降级或应用崩溃。SurfaceView 与 TextureView 短视频场景约 6 秒内分别发布 140、139 帧，局部 UI 帧耗时 p95 均为 16ms；这些是短时采样，不是完整性能验收。更旧系统的真实 GPU 和 Android 13+ 视觉对比仍需补充设备验证。

安装包、修改前备份及设备截图、日志保留在仓库外 `../../../deliverables/kankantv-glass-compat-20261103/`，不纳入版本控制。设备未提供 shell screenrecord，未取得动态录屏。本次快照只包含玻璃修复，不包含同时进行的切台画面修改。

### 最低系统兼容优化（2026-11-03）

- 应用与节目源控制器共用 `NetworkSnapshot.observedNetworks()`。API30+ 使用公开的 clearCapabilities；API21–29 用旧接口移除默认的三项能力要求，继续观察无 Internet 的 IPTV 有线网络、受限网络和 VPN，不再在启动或恢复页面时直接调用新版接口。
- API21–23 统一解析为 TextureView，使实时玻璃和时移缩略图能够读取视频帧；设置入口显示旧系统自动启用，避免选回无法采样的 SurfaceView。运行时解析不改写原始配置。API24+ 保留 SurfaceView/TextureView 的选择。
- 节目源抽样去重改用低版本 Map 接口；布局中的横向、纵向间距改写成分别指定四边的兼容属性，避免 Android 5–7 忽略 paddingHorizontal/paddingVertical 等属性。
- 新增真实 IptvApplication 和 MainActivity 的跨版本回归，覆盖首次启动、网络监听注册与释放、已配置安装的播放页和设置页、旧系统 TextureView 与较新系统的渲染切换，另覆盖旧版电视布局。GPU 视觉仍需实体设备验证，自动化启动通过不代表所有旧硬件已完成实播验收。

本轮安装包、源码快照、测试与 API 检查报告保存在仓库外 `../../../deliverables/kankantv-android5-compat-20261103/`。最低安装版本保持 API21。

验证结果：以包含切台优化的本地已提交基线继续构建，184 项测试零失败、零跳过。真实应用入口回归覆盖 API21/23/24/29/30/33，电视入口另覆盖 API21/24。NewApi 检查为零；四项 InlinedApi 告警均为已内联的 E-AC-3 MIME 字符串常量。全量 Lint 仍保留原有的 NotificationPermission、WrongConstant、MissingInflatedId 三项其他错误，详见本机报告，未通过改动检查配置将其隐藏。

HBN-AL00 / Android 12 / API31 已覆盖安装，签名沿用、安装后 APK 指纹一致；照片夹具与真实节目界面均确认 OpenGL 光学实现启用，没有回退或崩溃，16 项原生库载荷与修改前一致。Android 5/6 的实体 GPU 视觉与真实节目长稳尚未验证，不能把自动化入口测试替代为旧设备整机验收。

## 视频闪烁修复

第一轮 67ms 定时采样直接替换背景，用户实机反馈玻璃条闪烁。动态录像可见背景运动呈阶梯更新；日志未见着色器崩溃或反复切换后端。

当前改为 View 的屏幕帧回调调度，采样间隔下限 30ms（60Hz 设备约 30 次/秒），相邻采样帧进行 32ms 混合；发布新帧不清空旧画面。切台/尺寸变化仍显式清除，防止上一频道残留。纯白背景增加亮度压缩，避免白字融入背景。

这不是把整条控件做透明度动画：按钮/文字不参与帧混合。控制条隐藏时停止捕获和帧动画，只每 250ms 检查是否重新显示；Activity 暂停时移除所有调度。

修复前后移动网格录屏的玻璃中央 ROI 帧间像素差 p95 从 7.63 降至 2.20（0–255 色值单位）。录屏帧率不同且包含启动/循环边界，因此该数字只作跳变减小的辅助证据，不能作为直播“完全无闪烁”的证明。

## 执行入口

Windows 从直接启动的 CMD 运行：

```bat
tools\aio.cmd build
tools\aio.cmd install <device-serial>
```

构建入口包含本机 JDK 临时目录修复，执行 `testDebugUnitTest assembleDebug`；安装使用 `--no-streaming -r`，不清数据。

测试场景必须重建 Activity，避免 `am start` 只把新参数投递给旧实例：

```text
adb -s <serial> shell am start -S -n com.kankan.iptv/.ui.GlassLabActivity --es mode checker
adb -s <serial> shell am start -S -n com.kankan.iptv/.ui.GlassLabActivity --es mode white
adb -s <serial> shell am start -S -n com.kankan.iptv/.ui.GlassLabActivity --es mode surface
adb -s <serial> shell am start -S -n com.kankan.iptv/.ui.GlassLabActivity --es mode texture --ez hide_panels true
adb -s <serial> shell am start -S -n com.kankan.iptv/.ui.GlassLabActivity --es mode checker --ez glass_force_fallback true
```

视频读取应用 external-files 下的 `glass-test.mp4`。测试用自生成 MPEG-4 网格和 [Sintel 预告片](https://media.w3.org/2010/05/sintel/trailer.mp4)，均不纳入生产频道和 APK。`tools/glass_video_check.py generate <path>` 生成运动网格，`inspect <recording>` 导出逐帧联系表和 ROI 数据，需要本机 Python/OpenCV/Pillow/NumPy。

## 尚待完成

当前是预览实现。没有完成三轮标准 A/B、30分钟稳定性、三内核全部真实播放、4K/HEVC、旧系统与电视硬件验收。TextureView 日志抽样出现 6ms 捕获，超过初始 4ms 目标，不能声称性能预算全部达标。没有修改网络连通性，不把测试片当作 IPTV 恢复证据。
