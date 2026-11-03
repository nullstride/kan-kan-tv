# 电视等待背景

默认背景使用原创电影感海岸航拍：岩岸、海浪与薄雾形成自然纵深，蓝调海面与少量暖色夕照为玻璃提供明暗和透色参照。中央海面保留低细节区域，等待标识与加载提示由原生布局绘制。

- 默认资源：`app/src/main/res/drawable-nodpi/waiting_coast.webp`，1672 × 941，不含来源图片元数据。
- 生成方式：内置 imagegen，2026-11-03；生成提示词见下方。
- 手机、平板、电视共用背景和等待标识；大屏上移品牌区，为底部控制栏留出空间。
- 未选择节目源时显示“选择节目源，开始观看”；连接时显示“等待播放”和具体频道的连接进度；最终失败后显示“暂时无法播放”，详细原因与恢复操作继续由播放控制栏提供。
- 真实视频首帧到达后背景与品牌标识隐藏。已有视频的切台过程继续保留当前播放层；终止播放失败后才恢复等待背景。
- 加载提示改为紧凑的横向提示条，同时用于首次连接、切台和缓冲；玻璃采样只读取背景图片或视频，不包含等待文字。
- 图片随 APK 离线提供，无额外网络请求。

## 局部微动

`WaitingBackdropView` 的主运动集中在左下方礁石周围的白色浪花，即图宽约 20%–54%、图高约 50%–100% 的近岸区域。通过照片的蓝白色水域遮罩保护礁石，复用局部网格向岸边输送浪纹，并让白色泡沫逐段出现、消散，形成 6 秒循环。远海、天空和岸上植被保持静止。

`CoastalSurf` 首次绘制时从原图准备局部浪花层、水域遮罩和退浪底色；`CoastalMotion` 依据到礁石的距离错开浪头相位，并在岸边减小位移。它属于照片局部动效，浪花的破碎形态仍受原图限制。

- 使用 Android 5.0 起可用的 Canvas 位图网格，最多约 30 帧每秒；不需要视频文件、视频解码器或逐帧位图分配。
- 视频首帧隐藏背景、视图移除或窗口不可见时停止动画；背景恢复显示时继续循环。
- 遵循系统动画开关；关闭动画时显示静态原图。
- 玻璃继续复用背景原图采样，轻微局部位移不触发背景的逐帧捕获。

旧资源 `app/src/main/res/drawable-nodpi/preview_landscape.jpg` 仅保留为 `GlassLabActivity` 的 `photo` 材质验证素材，不再用于默认等待页。原图来源：[Unsplash 图片服务](https://images.unsplash.com/photo-1470770841072-f978cf4d019e?auto=format&fit=crop&w=1920&q=85)，[使用条款](https://unsplash.com/license)。

## 生成提示词

```text
Use case: photorealistic-natural
Asset type: an original full-bleed 16:9 cinematic aerial photograph, for a beautiful television waiting screen.
Primary request: A breathtaking, emotionally warm yet peaceful aerial view gliding above a wild Pacific coast just after sunset. This must feel like a frame from an exquisite nature film, with life, wind, atmosphere and immense natural depth. Photorealistic, not illustration, not an abstract computer wallpaper.
Scene: Looking diagonally along a dramatic emerald coastal headland. A beautifully sculpted dark rocky promontory enters from the lower left and recedes into successive mist-veiled islands toward the upper middle distance. Long delicate white surf curls naturally around the rocks. The right two-thirds opens into a vast silky deep blue ocean, with subtle rippled turquoise water near the shore. Thin sea fog drifts in irregular translucent layers between the cliffs and above the bay. A low late-sunset glow behind broken clouds to the far upper right washes a little pale peach and champagne light into the mist and a slender reflection onto the ocean. There is cool teal blue, muted sage green, soft lavender atmosphere and a touch of gentle warm light, like the final blue hour of an unforgettable day. Keep exposure luminous and rich, never gloomy or washed out.
Composition: wide landscape 16:9, aerial camera at an oblique angle with cinematic foreground/middle-ground/far-distance depth. Elegant asymmetrical sweeping coastline, off-center warm glow, organic imperfect patterns and waves. The CENTER has calm darker ocean and fine mist with very little detail, allowing small white waiting text in code later. Top and bottom edges retain soft changing tones that translucent glass interface controls can refract. A soft sky occupies only the upper quarter. No dominant centered subject, no perfectly symmetrical horizon. A sense that the camera is gently flying forward.
Style: premium large-format cinematic nature photography, believable geology, finely resolved water and cloud texture, subtle natural film grading, restrained saturation, realistic atmospheric perspective, exceptional beauty. The feeling should be immersive and quietly alive, not sterile, rigid or corporate.
Constraints: image only. NO lettering, NO logos, NO watermark, NO UI, NO glass panels, NO border or letterboxing, NO artificial glowing ribbons, NO science-fiction, NO people, NO buildings, NO ships, NO oversaturated tropical postcard colors, NO excessive tiny detail. Do not draw a television. This is a new original landscape, not a known copyrighted photograph.
```
