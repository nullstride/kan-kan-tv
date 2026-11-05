# 开屏音效

开屏支持可选的 `raw/startup_sting` 音效资源。音效随开屏素材提前加载，随动画首帧原速播放一次，跟随媒体音量；媒体静音或媒体音量为零时保持安静，铃声的静音、振动模式不额外拦截媒体声音，也不修改系统铃声设置。提前跳过、进入后台、销毁或动画结束时停止并释放音效。
加载失败或首帧开始时尚未加载完成，动画照常开始，声音不再延迟补播，也不增加启动等待。

## 示例原声与本机测试

参考项目 `apple-music-effect` 的 `media/sting-reel.wav` 长约 4.016 秒，来源版本为 `e31a67602ea03659d60de5290f85b657d11ab27d`。
上游 README 将声音归于 Apple Music 品牌影片中的 Fred again.. 与 NEST Acoustics，并明确将 MIT 许可描述为代码许可，没有单独说明音频的再分发授权。

因此示例音频保留在仓库外，由本机 Gradle init 配置注入测试包；仓库不包含这份音频。来源说明同时随本机测试包的 assets 保存。普通构建没有该资源时仍可正常启动并保持静音。
公开发行需要使用已获授权或自有的音效资源；添加 `raw/startup_sting` 后自动启用相同的同步与生命周期逻辑。

来源：[项目说明与许可](https://github.com/transitive-bullshit/apple-music-effect/tree/e31a67602ea03659d60de5290f85b657d11ab27d)。
