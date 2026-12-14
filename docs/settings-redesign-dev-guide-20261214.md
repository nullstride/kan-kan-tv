# 设置页重构 Android 原生开发实施文档（高还原度规格）

日期：2026-12-14。面向 Android TV / 电视盒子、Android Pad（宽屏与分屏）及 Android 手机横屏。

本文是设置页第二阶段重构的**工程开发说明书**，严格以已定稿的离线原型和设计思考为唯一视觉与交互基准，将 HTML 原型中的每一处材质光影、开关造型、字阶留白、焦点链路、人话文案与物理微动效精确映射为 Android 原生 Java / XML 实现规格。

- 视觉与交互黄金参照：[settings-liquid-glass-20261214.html](settings-acceptance/baseline/settings-liquid-glass-20261214.html)
- 设计思考与取舍记录：[settings-redesign-20261214.md](settings-redesign-20261214.md)
- 配套测试与还原度验收：[settings-redesign-test-plan-20261214.md](settings-redesign-test-plan-20261214.md)
- 上游需求与契约基线：[settings-acceptance/README.md](settings-acceptance/README.md)（R01～R14、ST-001～ST-057）

---

## 1. 还原度硬性红线（实现时不得妥协）

为避免“HTML 看着很精致，落到 Android 原生变了味”，以下 8 条为本次开发的强制还原红线：

1. **彻底去除绿色开关**：二值开关一律使用「液态玻璃亮灰态」（暗凹关闭轨 + 半透亮银磨砂开启轨 + 顶部高光线 + 左侧竖向开启刻度 `|` + 纯白浮起滑块），严禁沿用 `#30D158` 绿色 `trackTint`。绿色仅留给连通成功、设置已生效及「推荐」轻标签。
2. **TV 焦点必须是透光液态玻璃，绝不回退纯白块或灰白金属渐变**：聚焦行采用半透烟晶玻璃 + 顶部光洗 + 锐利 1dp 玻璃描边 + 轻抬升投影，**主/副文字保持白色与浅灰不反色**，语义控件不发灰失真。
3. **选中态四端绝对统一，且 TV 聚焦时不出现双边框重影**：TV、Pad 宽屏、Pad 分屏目录页、手机横屏统一使用克制暗玻璃选中态 + `#80B8FF` 蓝色图标/勾选；TV 焦点落在当前已选侧栏项上时，底层暗玻璃选中胶囊必须同步隐退（`alpha = 0f`），移开后再平滑显现。
4. **TV 焦点抬升绝不被父容器裁切**：分组卡片及其父容器在 TV 端必须设置 `clipChildren="false"` 与 `clipToPadding="false"`，且左右预留足够内边距，确保 `1.022x` 缩放与外发光完整可见；聚焦行上下相邻细分隔线自动隐藏。
5. **手机横屏侧栏绝不允许孤字折行**：左侧在避让摄像头挖孔后，侧栏有效宽度必须稳稳单行容纳「画面与播放」（5 字 + 黄色修改圆点）及底部「关于与开源许可」（7 字 + 箭头），强制 `maxLines="1"` 且不被截断。
6. **默认未修改态零视觉噪音**：进入设置页且无草稿改动时，严禁保留顶栏/底栏/正文三处重复的“全部已保存 / 修改后统一应用 / 更改仅暂存”；仅在产生修改后，TV/Pad 柔和浮出底部浮动应用条（全局壳层，Pad 分屏列表页亦可达），手机端收纳在顶栏右侧并恢复可见 `‹ 返回` 按钮。
7. **平台专属项与语境严格隔离**：「开机自动打开看看电视」仅在 `DeviceUi.isTelevision(context)` 时可见，平板与手机端 `View.GONE`；TV 端文案禁用“点击”等触屏词，改用“按 OK 更换”“按左右键切换省份”。
8. **既有业务契约零回退**：保持草稿事务（修改仅暂存、改回原值自动恢复 clean、返回三分支、导出仅导出已生效列表、首次跳过不自动选源）与 R01～R14 全部能力可达，不对每行设置开启 `PixelCopy`，全机型保持 60fps 流畅度与 API 21–35 降级安全。

---

## 2. 视觉 Token 与三端尺寸精确映射

### 2.1 色彩与光学材质 Token（`app/src/main/res/values/settings_colors.xml`）

保留现有核心中性底色与语义色 token（确保 `SettingsDesignContractTest` 基础语义色兼容），新增液态玻璃与暗玻璃专用 token：

| 语义角色 | HTML 原型基准 | Android Token 名称 | Android ARGB 值 | 用途说明 |
| --- | --- | --- | --- | --- |
| 设置底层画布 | `#111113` | `settings_canvas` | `#FF111113` | 右侧正文底层与壳体背景 |
| 左侧分类栏底 | `#1B1B1E` | `settings_sidebar` | `#FF1B1B1E` | 侧栏基底（叠加轻微顶部高光渐变） |
| 顶栏 / TV 底栏 | `#1F1F22` | `settings_bar` | `#FF1F1F22` | 顶栏、TV 键位图例栏、二级浮层顶栏 |
| 分组卡片底 | `#1C1C1E` | `settings_group` | `#FF1C1C1E` | 分组卡片与 Hero 概览卡基底 |
| 次级抬升面 | `#2C2C2E` | `settings_raised` | `#FF2C2C2E` | 次级按钮、图标徽章底、未选省份胶囊 |
| 输入框底 / 框 | `#141416` / `#48484E` | `settings_input_surface` / `settings_input_border` | `#FF141416` / `#FF48484E` | 代理地址等文本输入容器 |
| 卡片外框 / 细分隔 | `rgba(255,255,255,0.065)` / `0.085` | `settings_group_stroke` / `settings_hairline` | `#11FFFFFF` / `#16FFFFFF` | 替代旧版偏重的 `#3B3B40` 实体灰线 |
| 主文字 / 副文字 / 弱文字 | `#F5F5F7` / `#A1A1AA` / `#7C7C85` | `settings_label` / `settings_secondary_label` / `settings_tertiary_label` | `#FFF5F5F7` / `#FFB8B8C0`（说明保高对比） / `#FF888892` | 正文与说明合成对比度 ≥ 4.5:1 |
| 强调蓝 / 软蓝底 | `#80B8FF` / `rgba(128,184,255,0.14)` | `settings_link` / `settings_blue_soft` | `#FF80B8FF` / `#2480B8FF` | 选中图标、勾选、抽查按钮、已改值高亮 |
| 语义绿（仅状态） | `#30D158` / `rgba(48,209,88,0.15)` / `#8CE9A3` | `settings_positive` / `settings_positive_soft` / `settings_positive_fg` | `#FF30D158` / `#2630D158` / `#FF8CE9A3` | 仅用于测试成功、已生效与「推荐」轻标签 |
| 待应用琥珀 / 软底 | `#FFD60A` / `rgba(255,214,10,0.13)` | `settings_warning` / `settings_warning_soft` | `#FFFFD60A` / `#21FFD60A` | 修改圆点、待应用提示、旧测试过期 |
| 错误红 / 软底 | `#FF6961` / `rgba(255,105,97,0.14)` | `settings_error` / `settings_error_soft` | `#FFFF6961` / `#24FF6961` | 地址校验失败、测试失败、放弃修改警告 |
| 暗玻璃选中起/止/边 | `rgba(255,255,255,0.105)` → `0.045` / 边 `0.12` | `settings_glass_selected_top` / `bottom` / `stroke` | `#1BFFFFFF` / `#0BFFFFFF` / `#1FFFFFFF` | 四端统一选中态胶囊与选源卡片选中态 |
| TV 液态玻璃焦点基底 | `rgba(46,50,58,0.72)` + 顶光洗 `0.22` | `settings_tv_focus_base` / `top` / `mid` / `bottom` | `#D82E323A` / `#38FFFFFF` / `#0EFFFFFF` / `#1CFFFFFF` | 合成后顶部约 `#585A5F`、中部 `#35373D`、底部 `#404349` |
| TV 液态玻璃焦点边/高光 | 边 `rgba(255,255,255,0.44)` / 顶线 `0.62` | `settings_tv_focus_stroke` / `specular` | `#70FFFFFF` / `#9EFFFFFF` | 清晰镜面边缘，3 米客厅一眼锁定 |
| 开关关闭轨 / 滑块 | `rgba(255,255,255,0.055)` / `#B4B6C0→#8C8E98` | `settings_switch_off_track` / `thumb_top` / `thumb_bottom` | `#0FFFFFFF` / `#FFB4B6C0` / `#FF8C8E98` | 内凹深烟灰质感 |
| 开关开启亮银玻璃轨 | `rgba(142,150,166,0.44)` + 顶光洗 `0.36` / 边 `0.50` | `settings_switch_on_base` / `stroke` / `tick` | `#708E96A6` / `#80FFFFFF` / `#B8FFFFFF` | 亮银磨砂轨道 + 左侧 `|` 刻度 + `#FFFFFF` 纯白滑块 |

### 2.2 四形态几何与字阶对照表（`values/settings_dimens.xml`、`values-television/settings_dimens.xml` 及运行时 Pad 分屏/手机横屏适配）

> 注意：`app/src/main/res/values-television/settings_dimens.xml` 当前与默认 `values/settings_dimens.xml` 完全一致，本轮必须正式拉开电视端远距数值，并在 `DeviceUi.isTelevision(context)` 判定下兼容未触发 `-television` 限定符的 Android 盒子（通过运行时资源读取或样式覆盖双保险）。

| 尺寸项 | 电视 TV（`values-television`） | 平板 Pad（宽屏 ≥720dp） | Pad 分屏（宽 <720dp 或内容 <440dp） | 手机横屏（`dialog_player_settings_phone.xml`） |
| --- | --- | --- | --- | --- |
| 弹窗尺寸与圆角 | 宽 `min(960dp, 88%屏宽)`、高 `min(620dp, 88%屏高)`，圆角 `24dp` | 宽 `min(840dp, 90%屏宽)`、高 `min(600dp, 88%屏高)`，圆角 `24dp` | 宽 `min(448dp, 94%屏宽)`，高 `88%屏高`，圆角 `22dp` | 横屏全屏铺满（遵循 `PhonePages.fill`），圆角按窗口 |
| 顶栏高度 | `62dp`（左右内边距 `28dp`） | `64dp`（左右内边距 `24dp`） | `56dp`（左右内边距 `16dp`） | `52dp`（左避让挖孔后 `16dp`，右 `16dp`） |
| 侧栏宽度 | `232dp`（左右内边距 `14dp`） | `212dp`（左右内边距 `12dp`） | 列表页 `match_parent`（单栏卡片） | **内容区 `152dp`（挖孔安全区另由 `paddingStart` 叠加）**，确保 5 字分类与 7 字许可永不折行 |
| 正文列最大宽度 | `680dp` 居中 | `660dp` 居中 | `match_parent` | `match_parent`（最大 `660dp`） |
| 页面大标题 / 副标题 | `26sp` Bold / `15sp` | `22sp` Bold / `13.5sp` | `20sp` Bold / `13sp` | `18sp` Bold / `12.5sp` |
| 分组眉标（Eyebrow） | `14sp`（上距 `18dp`、首个 `0dp`） | `12sp`（上距 `20dp`、首个 `0dp`） | `12sp` | `11.5sp`（上距 `14dp`、首个 `0dp`） |
| 侧栏分类项高 / 字号 | `54dp` / `18sp` | `46dp` / `15sp` | `66dp` 卡片（含 2 行副标题）/ `15.5sp` | `40dp` / `13.5sp`（图标 `16dp`，`maxLines=1`） |
| 设置行最小高 / 左右内边距 | `64dp` / `20dp` | `60dp` / `18dp` | `58dp` / `16dp` | `52dp` / `16dp`（触控热区 ≥48dp） |
| 行主标题 / 行说明 / 右侧值 | `18sp` / `14.5sp` / `17sp` | `15.5sp` / `13sp` / `14.5sp` | `15sp` / `12.5sp` / `14sp` | `15sp` / `12.5sp` / `13.5sp` |
| 开关轨道 / 滑块尺寸 | `56×32dp` / `24dp` | `48×28dp` / `20dp` | `48×28dp` / `20dp` | `48×28dp` / `20dp` |
| 卡片圆角 / 焦点行圆角 | `20dp` / `18dp` | `18dp` / — | `18dp` / — | `16dp` / — |

---

## 3. 核心视觉组件高还原度实现方案

为保证 API 21–35 全机型 60fps 且不增加 `PixelCopy` 帧耗，所有玻璃质感均采用**原生矢量多层 Drawable / 轻量自定义 Drawable** 实现，严禁对列表行启用实时视频模糊采样。

### 3.1 Apple Liquid Glass TV 焦点 Drawable（替代旧纯白焦点）

修改并新增以下资源：
- 新增 `app/src/main/res/drawable/bg_settings_tv_focus_glass.xml`（多层 `layer-list`）：
  1. **底层烟晶半透基底**：`GradientDrawable` 圆角 `18dp`（分类项 `15dp`），实心 `#D82E323A`；
  2. **光学折射渐变层**：垂直 3 色渐变（`startColor="#38FFFFFF"`、`centerColor="#0EFFFFFF"`、`centerY="0.54"`、`endColor="#1CFFFFFF"`），精准还原原型中的顶部镜面光洗与底部玻璃反光；
  3. **玻璃锐利外描边层**：`stroke android:width="1dp" android:color="#70FFFFFF"`；
  4. **顶部 1dp 镜面高光细线**：通过 `inset`（`top=1dp, left=14dp, right=14dp`）在顶部叠加高光渐隐边（`#9EFFFFFF`），呈现立体玻璃切角感。
- 新增专用状态资源：
  - `bg_settings_tv_probe_focus.xml`：蓝染液态玻璃（基底 `#B8263E60` + 蓝白光洗 `#60BADAFF → #2E80B8FF → #4280B8FF` + 描边 `1dp #B8B8DAFF`），用于「测试连通」按钮获焦。
  - `bg_settings_save_focus.xml`：高对比纯白 `#FFFFFF` 主胶囊 + 外圈 `2.5dp #47FFFFFF` 柔白光环，用于「保存并应用」获焦。
  - `bg_settings_input.xml`：`state_focused="true"` 保持深底 `#FF1A1A1E` + `1.5dp #FF80B8FF` 蓝色边框 + 外层柔蓝光晕，不套用白底或烟晶遮挡文字。
- **同步修改文字 ColorStateList（关键！）**：
  - 修改 `app/src/main/res/color/settings_category_text.xml` 与 `settings_control_text.xml`：将原 `state_focused="true"` 的深色 `#1D1D1F` 改为纯白 `#FFFFFF`！
  - 聚焦行内动态提亮副标题（`#D2D5DE`）与右侧值（`#ECEDF2`，有修改项保持 `#9ECAFF`），图标保持纯白或已选态亮蓝 `#9AC7FF`。
- **聚焦物理抬升与防裁切**：
  - 创建工具类 `app/src/main/java/com/kankan/iptv/ui/SettingsFocusAnimator.java`：
    - 仅在 `DeviceUi.isTelevision(context)` 生效（平板/手机触控端严禁触发 TV 放大）；
    - 获焦时 `scaleX/scaleY = 1.022f`（按钮 `1.035f`），`translationZ = 8dp`（API 21+），时长 `170ms`，插值器 `PathInterpolator(0.22f, 1f, 0.36f, 1f)`；
    - 失焦时还原 `1.0f` / `0dp`；新焦点到达立即 `animate().cancel()` 中断旧动画，绝不排队；
    - 同步将当前聚焦行上方和下方的相邻 `hairline` 分隔线设为 `alpha = 0f`（失焦恢复 `1f`）。

### 3.2 四端统一暗玻璃选中态 & 侧栏平滑滑块（防双边框重影）

- 新增 `app/src/main/res/drawable/bg_settings_selected_glass.xml`：
  - 圆角 `13dp`（TV `15dp`、Pad 分屏卡片 `18dp`），垂直渐变 `#1BFFFFFF → #0BFFFFFF`，`1dp #1FFFFFFF` 外描边 + 顶部 1dp `#29FFFFFF` 内高光线。
- **侧栏物理滑块**：
  - 在侧栏导航容器（改为 `FrameLayout` 包裹底层 `View id=@+id/settings_nav_pill` + 上层 `LinearLayout` 分类按钮列表）中，切换分类时以 `240ms`、`PathInterpolator(0.22f, 1f, 0.36f, 1f)` 平滑动画移动 `settings_nav_pill` 的 `translationY` 和高度到当前选中按钮位置；
  - **防双边框重影规则**：在 TV 端监听侧栏项焦点变化——当 `focusedTab == activeTab` 时，将 `settings_nav_pill` 平滑隐藏（`alpha = 0f`, `140ms`）；当焦点移向其他分类或移入右侧正文区时，恢复 `settings_nav_pill`（`alpha = 1f`）。
  - Pad 分屏单栏列表模式下隐藏 `settings_nav_pill`，直接给当前激活分类卡片应用 `bg_settings_selected_glass`。
- **分类修改指示圆点**：每个分类项右侧预留 `7dp` 琥珀色圆点（`#FFD60A`），仅当该分类存在未应用草稿修改时缩放显现（`scale 0.4 → 1.0`, `alpha 0 → 1`）。

### 3.3 液态玻璃亮灰态自定义开关（`LiquidGlassSwitchDrawable` / `SettingsSwitchView`）

原生 `SwitchCompat` 仅靠 `trackTint`/`thumbTint` 无法还原渐变玻璃轨道、顶部 1dp 镜面高光线、关闭内凹阴影和左侧竖向开启刻度 `|`。

**推荐实现方式（零三方依赖、兼容既有 `CompoundButton` / `SwitchCompat` 类型断言）**：
- 保留 XML 控件类型为 `androidx.appcompat.widget.SwitchCompat`（兼容 `SettingsDesignContractTest` 的 `instanceof SwitchCompat` 与 TalkBack 原生开关角色），清空 `trackTint` 与 `thumbTint`（设为 `@null`），通过 `app:track` 与 `app:thumb` 绑定自定义矢量/代码 Drawable：
  1. **自定义轨道 `LiquidGlassSwitchTrackDrawable`（继承 `Drawable`，响应 `onStateChange`）**：
     - 根据 `state_checked`、`state_enabled` 与父行 TV 聚焦标志（由行焦点监听同步 `setRowFocused(boolean)`）实时绘制：
       - **关闭态（OFF）**：绘制圆角胶囊内凹深烟灰底 `#0FFFFFFF`（TV 焦点行内加深为 `#750A0C10`），顶部内投影阴影 + `1dp #24FFFFFF`（焦点行 `#3DFFFFFF`）描边；
       - **开启态（ON）**：绘制半透亮银基色 `#708E96A6`（焦点行 `#7AB0BACA`）+ 顶部径向/垂直镜面光洗（`#5CFFFFFF → #24FFFFFF → #38FFFFFF`）+ 顶部 1dp 镜面高光弧线 `#A8FFFFFF` + `1dp #80FFFFFF`（焦点行 `#ADFFFFFF`）外描边 + 轨道左侧居中的**竖向开启刻度 `|`**（常规 `1.5dp × 9dp`，TV `2dp × 11dp`，颜色 `#B8FFFFFF`，随 `checked` 过渡显现）。
  2. **自定义滑块 `LiquidGlassSwitchThumbDrawable`（继承 `Drawable`，响应 `state_checked` / `state_pressed`）**：
     - **关闭态**：直径 `22dp`（TV `26dp`），柔和银灰垂直渐变 `#FFB4B6C0 → #FF8C8E98` + 顶部 1dp `#5CFFFFFF` 高光 + 轻微底部投影；
     - **开启态**：纯白 `#FFFFFF` + `0.5dp #EBFFFFFF` 外沿 + 清晰浮起投影（`shadowColor #6B000000`）；
     - **按压微拉伸**：`state_pressed="true"` 时水平拉伸 `+4dp`（常规 `26dp`、TV `30dp`，并向轨道内侧微收保持边界不溢出），松开弹性回位。
  3. **整行单次激活防双触**：设置行容器可聚焦/可点击，内部 `SwitchCompat` 设置 `focusable="false"` 与 `clickable="false"`（同时保留无障碍状态委托至整行，或点击行时调用 `switch.toggle()`），避免行与开关双重触发，并确保 TV 整行只产生一个焦点。

---

## 4. 页面结构、文案重写与控件 ID 兼容清单

### 4.1 顶栏、静默式底部浮动应用条（Dock Bar）与明细浮卡

- **顶栏（`settings_header`）**：
  - **TV / Pad 宽屏**：左侧「看看电视」弱标 +「设置」标题；右侧在未修改时彻底留白（不显示“全部已保存”），有修改时显示琥珀色胶囊 `● 有 N 项待应用`（点击展开改动明细浮卡），刚保存完短暂显示绿色 `✓ 设置已生效`（1.5s 后恢复静默）；Pad 宽屏最右侧提供 `36dp` 圆形关闭按钮 `×`（TV 端不显示关闭按钮，由返回键退出）。
  - **Pad 分屏详情页**：左侧显示 `‹ 设置` 返回胶囊，标题切换为当前分类名（如「网络连接」）。
  - **手机横屏**：恢复 `btn_phone_settings_back` 为可见按钮（`34dp` 高圆角胶囊，含左箭头 +「返回」文字，避让左侧挖孔），标题「设置」，右侧有改动时显示 `● 已改 N 项` 胶囊 + `保存并应用` 主按钮（无修改时禁用态保持克制，取消冗余的独立「取消」按钮——统一由左上「返回」与系统返回触发离开/三分支确认；如需兼容既有测试中查找 `btn_settings_cancel`，可保留隐藏代理或同步更新测试，详见 §4.5）。
- **底部浮动应用条（`settings_dock_bar`，TV / Pad / Pad 分屏全局壳层）**：
  - 挂在设置窗体根 `FrameLayout` 底层（位于 `settings_body` 之上、TV 底部图例之上），确保 **Pad 分屏返回目录页时也始终可见可点**。
  - 无修改且非保存中时 `visibility = GONE` / 下沉隐退；产生修改时弹簧上浮（`translationY 24dp → 0`, `scale 0.96 → 1.0`, `260ms`）。
  - 内部元素：左侧「● 已暂存 N 项修改 · 查看明细」按钮 +「还原」次级按钮 +「保存并应用」主按钮（支持 `常态 → 正在应用…（含微转圈与圆角微收 14dp）→ ✓ 已生效` 同容器连续变形）。
- **改动明细浮卡（`settings_diff_card`）**：点击待应用胶囊时就近弹出，逐条列出「设置项名：旧值 → 新值（亮蓝箭头）」。

### 4.2 Tab 1：网络连接（`settings_panel_network`）

1. **页头**：主标题「网络连接」；副标题「配置 IPTV 节目流的接入方式，应用前可随时抽查是否能正常收到画面。」
2. **顶部当前连接概览 Hero 卡（`network_probe_hero`）**：
   - 左侧：`42dp` 圆角图标块（信号矢量图标 `#80B8FF`）+ 当前草稿节目源名称（如「北京联通 IPTV」）+ 摘要行（`路由器转发 · 192.168.2.1:8012 · 抽查不会修改已保存配置`）。
   - 右侧：`btn_check_network_sources`（「测试连通」蓝色玻璃胶囊，同容器支持 `抽查中 → 再次测试 / 重试测试 / 重新测试` 连续变形）。
   - **内嵌动态状态区**（卡片内分隔线下方，不再强弹阻塞式进度弹窗，避免遮挡上下文；同时保留底层 `SourceNetworkController` 取消/代次校验能力）：
     - 抽查中：展示当前真实步骤文案 + 固定「取消」按钮（TV 端焦点自动落到取消按钮，防止丢焦点）；
     - 抽查结果：绿/红结论标题 + 一句话建议 + 右侧「详情 ⌄」折叠展开单倍行距原始诊断日志；
     - **草稿变更自动过期**：当用户修改节目源、接入方式、转发地址或频道范围导致草稿快照与上次抽查快照不一致时，Hero 卡边框转琥珀色，提示「配置已更新，上次测试结果已过期」，按钮文案变为「重新测试」。
3. **分组「接入与地址」**：
   - 行 1（可点击整行 `row_network_source`）：主标题「当前节目源」，说明「约 N 个频道 · 按 OK 更换地区或运营商」（非 TV 端为「点击可更换地区或运营商」），右侧显示当前源名 + `›`（点击直接调起单层选源面板，替代旧版不可点纯文本）。
   - 行 2（可点击整行 `row_access_mode`）：主标题「组播接入方式」+ 轻芯片（`udpxy` / `本机代理` / `RTP / IGMP`），说明随当前方式动态展示人话解释，右侧显示当前方式名（`路由器转发` / `应用内直收` / `组播直连`）+ `›`。
   - **移除冗余的折叠内 `rg_stream_mode` 可见单选组**：改为点击行 2 弹出同材质二级选择浮层；仅当当前接入方式为 `STREAM_MODE_UDPXY` 时，在卡片底部通过平滑高度过渡展开内嵌区域 `proxy_address_group`：
     - 持久标签「路由器转发地址」+ 右侧格式提示「格式：IP:端口」；
     - 内嵌输入框 `et_settings_udpxy` + 行尾「填入示例」快捷按钮；
     - 下方实时校验提示 `tv_udpxy_hint`：空值或不符合 `主机:端口` 格式时输入框边框转红并就近报人话错误，合法时说明「仅转发组播（RTP / UDP）频道；HTTP 与 HLS 频道自动按原地址播放。」

### 4.3 Tab 2：画面与播放（`settings_panel_playback`，侧栏名升级为「画面与播放」）

1. **页头**：主标题「画面与播放」；副标题「日常保持默认即可；如遇黑屏、花屏、4K 卡顿或有画无声，可在此逐项排查。」
2. **分组「播放引擎与硬件加速」**：
   - 行 1（`row_player_core`）：主标题「播放引擎」+ 推荐绿轻标（Ijk 时），说明动态展示当前引擎人话介绍，右侧值显示角色化名称：
     - `IjkMediaPlayer` → **默认兼容引擎**（芯片 `IjkMediaPlayer`，推荐）
     - `UTVPlayer` → **流畅播控引擎**（芯片 `UTVPlayer · Exo`）
     - `AndroidMediaPlayer` → **系统原生引擎**（芯片 `AndroidMediaPlayer`）
   - 行 2（`row_h264` + `cb_settings_mediacodec`）：主标题「高清硬件解码」+ 芯片 `H.264`，说明「常规 1080p 直播更省电流畅；若出现花屏或绿屏可关闭改用软解。」+ 液态玻璃亮灰态开关。
   - 行 3（`row_hevc` + `cb_settings_hevc`）：主标题「4K 超清硬件解码」+ 芯片 `H.265 / HEVC`，说明「观看 4K 频道建议开启；若老旧设备播 4K 黑屏可关闭。」+ 液态玻璃亮灰态开关。
   - **卡片下方常驻可见说明（`tv_decoder_options_hint`，移除旧 `visibility="gone"`！）**：带信息图标，随所选引擎动态说明支持范围；切到系统原生引擎时，硬解两行置灰 `alpha=0.44f`、不可聚焦/不可点击，说明切为强调蓝并明确告知“以上开关已锁定并为你保留原偏好”。
3. **分组「进阶排障」（可平滑展开折叠）**：
   - 折叠触发行（`row_playback_advanced`）：主标题「画面渲染与音频通道」，说明实时摘要「当前：性能优先（SurfaceView）· 低延迟音频已关」，右侧蓝字「展开 / 收起」+ 180° 旋转箭头。
   - 展开内容（恢复旧布局里 `gone` 的两个设置）：
     - 行 A（`row_render_view`）：主标题「画面渲染方式」+ 芯片 `SurfaceView` / `TextureView`，点击弹出二级单选（`性能优先 SurfaceView` / `画面兼容 TextureView`；API < 24 时锁定 TextureView 并说明原因）。
     - 行 B（`row_opensles` + `cb_settings_opensles`）：主标题「低延迟音频输出」+ 芯片 `OpenSL ES`，非 Ijk 内核时置灰不可操作并直接在行描述中说明「仅适用于默认兼容引擎（IjkMediaPlayer）」。
4. **分组「电视启动」（仅 TV 端显示！）**：
   - 整组容器（`group_tv_autostart`）在 `!DeviceUi.isTelevision(context)` 时 `View.GONE`；
   - 内部单行（`row_auto_start` + `cb_settings_auto_start`）：主标题「开机自动打开看看电视」，说明「电视或盒子通电开机后自动进入直播；Android 10 及以上系统需授权悬浮窗权限。」+ 液态玻璃亮灰态开关。

### 4.4 Tab 3：频道管理（`settings_panel_channels`）& 侧栏底部入口

1. **页头**：主标题「频道管理」；副标题「选择家中宽带对应的地区节目源，或导入、共享与备份频道列表。」
2. **分组「节目源与范围」**：
   - 行 1（`row_channels_source` / `btn_settings_source`）：主标题「地区与运营商节目源」，说明「预览包含 N 个频道 · 保存并应用后刷新主频道表」，右侧显示当前源名 + `›`。
   - 行 2（`row_all_channels` + `cb_settings_all_channels`）：主标题「显示标清及历史频道」，说明绑定动态文案 `tv_settings_channel_range_hint`（**移除旧 `visibility="gone"`！**按地区、运营商和自定义/共享源精准解释为何可用或不可用）。
   - 卡片下方常驻信息条：「频道数量不代表全部可播；更换节目源后，可在「网络连接」一键测试连通性。」
3. **分组「自定义与备份」**：
   - 行 1（`btn_settings_import_m3u`）：主标题「导入自定义 M3U 列表」，说明按端分化——TV 端「优先扫描 U 盘与本机 M3U 文件，免去遥控器输入」，非 TV 端「选择本地文件或粘贴文本，格式校验通过后暂存」。
   - 行 2（`btn_settings_shared_sources` / `btn_settings_share`）：主标题「共享频道列表」，说明「浏览同城共享源，或将当前已验证可用的列表分享给他人」（进入后保留浏览与分享双入口，不丢 R14 功能）。
   - 行 3（`btn_settings_export`）：主标题「导出当前已生效列表」，说明「导出正在使用的「当前已生效源名」（不含未保存修改）」。
   - 行 4（可选或收纳于自定义排障）：保留 `btn_settings_scan`（「扫描频道」）可达入口，确保 ST-043 扫描未保存分支完整可用。
4. **侧栏底部轻量入口**：
   - 将原频道页底部游离按钮 `btn_settings_licenses` 移入左侧导航栏底部 `settings_sidebar_footer`（上方 1dp `#0EFFFFFF` 极淡分隔线），文案「关于与开源许可」+ 右箭头，点击弹出同材质开源许可浮层。

### 4.5 单层同材质选择浮层（选源、接入方式、播放引擎、渲染方式、退出确认）

- 统一使用 `dialog_settings_sheet.xml`（深色圆角 `22dp`、`#1A1A1D` 底、`1dp #24FFFFFF` 外框 + 顶部高光 + 背景适度压暗），替代风格割裂的系统原生 `AlertDialog` 列表：
  - **选源浮层升级**：顶部嵌入横向可滚动「省份胶囊条」（当前省份为蓝染暗玻璃 `#3D80B8FF → #1F80B8FF` + 描边 `#7380B8FF`），下方直接展示该省运营商卡片（联通/移动/电信/北京三网聚合/自定义 M3U），无内置源的运营商置灰不可选并说明原因；TV 端在浮层内按 `← / →` 直接切换省份、按 `↑ / ↓` 切换运营商卡片，无需再跳第二层省份弹窗。
  - **选中态与焦点态**：浮层内已选项使用统一的暗玻璃选中底 + `#80B8FF` 蓝色对勾；TV 焦点使用液态玻璃抬升，不反色、不遮挡蓝色对勾。

### 4.6 既有控件 ID 兼容性与迁移对照

- 保留核心 ID：`settings_header`、`settings_categories`、`settings_tab_network`、`settings_tab_playback`、`settings_tab_channels`、`settings_panel_network`、`settings_panel_playback`、`settings_panel_channels`、`tv_network_source_value`、`btn_check_network_sources`、`et_settings_udpxy`、`cb_settings_mediacodec`、`cb_settings_hevc`、`cb_settings_opensles`、`cb_settings_textureview`、`cb_settings_auto_start`、`cb_settings_all_channels`、`btn_settings_source`、`btn_settings_import_m3u`、`btn_settings_shared_sources`、`btn_settings_share`、`btn_settings_export`、`btn_settings_scan`、`btn_settings_licenses`、`btn_phone_settings_back`、`btn_settings_save`、`btn_settings_cancel`、`tv_phone_settings_status`。
- 拆分草稿数据模型：新增 `app/src/main/java/com/kankan/iptv/ui/SettingsDraft.java` 统一持有全部 10 项草稿状态与 `computeDiffs()`（生成给明细浮卡和分类黄点使用的前→后差异列表），替代原来分散在隐藏 `RadioGroup` 与 `MainActivity` 匿名 lambda 中的状态读取，彻底解耦 UI 与草稿事务。

---

## 5. 三端输入、窗口自适应与焦点状态机

### 5.1 TV 遥控器完整焦点图

1. **打开初始焦点**：打开设置页时聚焦当前分类（或在用户点击进入右侧后聚焦当前面板首项），按 `↑ / ↓` 在左侧「网络连接 / 画面与播放 / 频道管理 / 关于与开源许可」间移动焦点，**只移动液态玻璃焦点，绝不自动切换右侧内容或改动草稿**；按 `OK` 或 `→` 激活分类并进入右侧内容首项。
2. **全量 `nextFocusLeft` 修复**：右侧每一个可见可聚焦行（包括 `btn_check_network_sources`、所有设置行、进阶排障展开后的子行、电视启动开关、自定义与备份分组的所有行）全部绑定 `nextFocusLeft` 返回当前所属分类项；禁用项设置 `focusable="false"`，自动跳过不阻断方向链路。
3. **`et_settings_udpxy` 光标编辑安全**：
   - 严禁给 `et_settings_udpxy` 直接硬设 `setNextFocusLeftId(R.id.settings_tab_network)`；
   - 改为 `OnKeyListener`：处于编辑状态（软键盘或已激活输入）时，`KEYCODE_DPAD_LEFT` 与 `KEYCODE_DPAD_RIGHT` 交由 `EditText` 移动光标；仅在非编辑态（刚落焦未按 OK 进入编辑）按 `←` 时跳回 `settings_tab_network`；按 `OK` 进入/结束输入，按 `BACK` 先收起键盘退出编辑态，不退出设置页。
4. **浮动应用条（Dock Bar）可达性**：当右侧正文焦点位于最后一项且 Dock Bar 可见时，按 `↓` 顺畅落焦到「保存并应用」按钮，`← / →` 可在「查看明细 / 还原 / 保存并应用」间切换，按 `↑` 回到正文最后一项；收起「进阶排障」时若焦点在内部子项上，先将焦点回退到触发行 `row_playback_advanced` 再执行收起。
5. **底栏键位图例（`settings_tv_legend`）**：根据当前焦点区域（侧栏 / 正文 / 输入编辑中）与是否有未保存修改实时切换极简键位提示，避免过时提示误导用户。

### 5.2 Pad 宽屏 ↔ Pad 分屏窄窗动态自适应

- 判定阈值：在 `DeviceUi` 新增 `isSplitCompact(Context)`——非 TV 端且非手机时，当前窗口可用宽 `< 720dp` 或估算正文宽 `< 440dp` 触发单栏钻取模式（`SPLIT_LIST` ↔ `SPLIT_DETAIL`）。
- 切换保护：窗口跨阈值重建或 `onConfigurationChanged` 时，将 `SettingsDraft`、当前激活分类、正文滚动偏移量与最近一次抽查结果保存在内存会话状态中，**零丢草稿、零重置输入**；`settings_dock_bar` 挂载在壳层全局底部，列表页与详情页均可直接还原或应用。

### 5.3 手机横屏安全区与软键盘适配

- 保持横屏双栏基线，监听 `ViewCompat.setOnApplyWindowInsetsListener` 读取 `WindowInsetsCompat.Type.displayCutout()` 与 `systemBars()`：
  - 仅在有挖孔的一侧叠加 `paddingStart` / `paddingEnd`（避免双侧对称浪费空间，也不产生双重 Insets 空白）；
  - 侧栏 `layout_width = 152dp + leftCutoutInset`，确保左侧分类文本净宽 ≥ `132dp`，单行无折行；
  - 弹出软键盘（`ime()` Insets）时压缩正文 `ScrollView` 底部间距并将 `et_settings_udpxy` 滚入可见区，顶栏「返回」与「保存并应用」始终固定可达。

---

## 6. 物理阻尼微动效与无障碍降级规范

| 动效对象 | 目标参数与曲线 | 减少动态效果降级（`!areAnimatorsEnabled()`） |
| --- | --- | --- |
| 侧栏选中胶囊滑动 | `translationY` + `height`，`240ms`，`PathInterpolator(0.22f, 1f, 0.36f, 1f)` | 立即定位，无滑动过程 |
| 分类正文切换 | `alpha 0→1` + 沿导航方向 `translationY ±8dp → 0`，`190ms` | 立即切换或 `≤50ms` 淡显，无位移 |
| TV 液态玻璃焦点 | `scale 1→1.022`（按钮 `1.035`）+ `translationZ 0→8dp`，`170ms`，新焦点立即中断旧动画 | **强制 `scale = 1.0f`（无缩放）**，仅保留静态液态玻璃高光底与描边（同步修正 `GlassMotion.java` 中降级仍保留缩放的问题） |
| 液态玻璃开关切换 | 滑块平移动画 `200ms` 轻回弹；按压滑块拉伸 `+4dp`；业务草稿立即写入，不依赖动画结束回调 | 立即切换滑块位置、轨道亮度与左侧 `|` 刻度 |
| 代理地址 / 进阶排障展开 | `TransitionManager` `ChangeBounds` + `Fade`（或 `ValueAnimator` 高度过渡），`220ms`，箭头旋转 `180°` | 直接切换 `VISIBLE / GONE` 与箭头角度 |
| 底部 Dock Bar 浮现 | `translationY 24dp→0` + `scale 0.96→1.0` + `alpha 0→1`，`240ms` | 立即显隐 |
| 测试 / 保存连续变形按钮 | 同容器宽度稳定，切换微转圈 `ProgressBar`、圆角 `999dp ↔ 14dp` 与背景色，`200ms` | 静态图标与文字切换，容器不跳动 |

---

## 7. 分阶段实施顺序与改动文件清单

建议严格按 4 个可独立回滚、可逐阶段跑测试的里程碑落地：

1. **阶段 P0 · 材质、开关与尺寸资源基线**
   - `app/src/main/res/values/settings_colors.xml`
   - `app/src/main/res/values/settings_dimens.xml`、`app/src/main/res/values-television/settings_dimens.xml`
   - `app/src/main/res/values/settings_styles.xml`、`app/src/main/res/values/phone_settings_styles.xml`
   - `app/src/main/res/color/settings_category_text.xml`、`settings_control_text.xml`
   - `app/src/main/res/drawable/bg_settings_*.xml`（新增 `bg_settings_tv_focus_glass.xml`、`bg_settings_selected_glass.xml`、`bg_settings_tv_probe_focus.xml`、`bg_settings_save_focus.xml`、`bg_settings_dock.xml` 等）
   - 新增 `app/src/main/java/com/kankan/iptv/ui/LiquidGlassSwitchDrawables.java` 与 `SettingsFocusAnimator.java`
2. **阶段 P1 · 布局重构、人话文案与三端形态适配**
   - `app/src/main/res/layout/dialog_player_settings.xml`
   - `app/src/main/res/layout/dialog_player_settings_phone.xml`
   - 新增 `app/src/main/res/layout/dialog_settings_sheet.xml`、`item_settings_sheet_option.xml`
   - `app/src/main/java/com/kankan/iptv/ui/DeviceUi.java`、`PhoneSettingsUi.java`、`GlassMotion.java`
3. **阶段 P2 · 草稿模型、TV 焦点闭环、内嵌抽查与单层选源**
   - 新增 `app/src/main/java/com/kankan/iptv/ui/SettingsDraft.java`、`SettingsSheetUi.java`
   - `app/src/main/java/com/kankan/iptv/ui/MainActivity.java`（拆分出独立的 `SettingsDialogController.java` 降低 `MainActivity` 体积，保持所有公共入口签名不变）
   - `app/src/main/java/com/kankan/iptv/ui/SourceNetworkController.java`、`SourceSettingsController.java`、`SourceRegionPicker.java`
4. **阶段 P3 · 自动化单测升级与三端还原度验收**
   - 同步更新与扩充 `app/src/test/java/com/kankan/iptv/ui/SettingsDesignContractTest.java`、`PhoneSettingsTest.java`、`RegionalSourceSettingsTest.java`、`SourceNetworkControllerTest.java`、`DraftNetworkProbeTest.java`、`AdaptiveDeviceUiTest.java`，按 [settings-redesign-test-plan-20261214.md](settings-redesign-test-plan-20261214.md) 全量验收。
