# 知轨（StationScreen-Android）

把「车站信息屏」（`http://39.106.52.177:4310/`）做成 **纯原生 Android App「知轨」**：Kotlin + Jetpack Compose，零 WebView；液态玻璃效果由 [`io.github.kyant0:backdrop:2.0.2`](https://github.com/Kyant0/AndroidLiquidGlass) 提供。是 iOS 版 [`Andy-transport/StationScreen-App`](https://github.com/Andy-transport/StationScreen-App) 的 Android 对应版本。

## 功能

- **01 车站信息**：当天全部车次列表、搜索（车次 / 始发 / 终到 / 类型 / 站台）、筛选（全部 / 始发 / 终到 / 经停 / 隐藏已发已到）、统计条、数据来源卡片、**车站语音播报**（自动播报开关 + 点车次试听，云端合成 WAV，原生 MediaPlayer 播放）；状态按计划时刻与北京时间本地推断（已发车 / 即将发车 / 候车 / 即将到达 / 停站中 / 已到达）。
- **02 车站大屏**：上行 / 下行分列（宽屏并排、手机竖屏分段切换）；未来 1 小时内「检票 / 候车」优先，余位用当天「后续」车次补足；每侧最多 40 条、每页 14 条、**20 秒自动翻页**。
- **全国车站**：从 `/api/stations` 读取全国 3,423 站，可按站名、拼音、缩写、电报码、车站 id 搜索；默认车站 `fengtai`（北京丰台），记住上次选择。
- **冷启动片头「550W 站务推演」**：纯 Compose Canvas 绘制的深黑棕径向光晕、多层旋转雷达刻度环、暖金核心铁轨 / 信号灯徽标、金属暖金渐变 `550W`、`站务推演`、红→暖金进度条与免责声明；约 3.6 秒自动播放并淡出（点击「跳过片头 ↗」立即淡出），仅冷启动播放一次，播放期间后台同时拉取车站与车次数据；「设置」中提供「启动动画（550W 片头）」开关（默认开启）。
- **外观**：默认跟随系统，自动切换深色（黑曜石 `#0B0D10` + 暖金 `#D8B36A`）/ 浅色（暖象牙白 `#F5F3EE` + 铜金 `#9A7228`）；「设置」中可切换 `跟随系统 / 深色 / 浅色` 并持久化。
- **自动刷新**：45 秒（与服务端缓存 TTL 一致），失败 12 秒重试，可手动「立即刷新」。

## 液态玻璃（Backdrop 2.0.2）

- 页面滚动内容通过 `rememberLayerBackdrop()` / `Modifier.layerBackdrop(backdrop)` 捕获为背景层；**记录层内部不得有任何 `drawBackdrop` 采样**（会采样正在录制的自身图层 → RenderThread SIGSEGV，v1.0.0 冷启动闪退根因）。
- **只有记录层之外的兄弟节点**（底部悬浮导航栏，`LiquidGlassSurface` / `LiquidGlassButton`）通过 `Modifier.drawBackdrop` 绘制：`vibrancy()` + `blur()` + `lens()`（AGSL 折射）+ `Highlight` 高光 + `Shadow` 投影，并按压缩放（弹性按压）。
- 其余所有按钮 / 胶囊 / 搜索框（`GlassSurface` / `GlassButton`）一律使用不采样的磨砂材质：半透明磨砂底 + 白→暖金渐变描边 + 弹性按压。
- **Android 13+（API 33）**：底部导航栏启用真实 AGSL 折射、高光、轻度模糊。
- **Android 8–12（API 26–32）**：全部自动降级为磨砂外观，且不挂载 `layerBackdrop`。
- 适配 edge-to-edge 状态栏 / 导航栏安全区；页面底部统一留出 `BottomNavContentClearance（64dp 栏高 + 10dp 外边距 + 10dp 间隔）+ 导航栏高度`，末行车次不会被悬浮栏挡住。

## 动效升级（v1.0.2）

- **底部悬浮玻璃导航栏（`Root.kt` / `BottomGlassNav`）**：
  - 选中态由独立的「液态玻璃胶囊指示器」（`NavIndicator`）绘制，点击 tab 时用低阻尼弹簧（`dampingRatio = 0.72, stiffness = 380`）连续滑向目标，不再硬切。
  - 指示器带速度驱动的果冻形变：移动越快，水平略拉长（最多约 +14%）、垂直略压扁（最多约 −6%）；松手时把手势末速度交给弹簧延续形变。
  - 支持在底栏上水平拖动：指示器跟手移动（夹在 0..1 索引内），松手按「位置 + 速度投影」吸附到最近 tab 并切换页面。
  - 动态折射与高光：按压 / 拖动 / 切换途中，底栏与指示器的 `lens()` 折射高度 / 幅度、模糊半径、`Highlight` 高光角度与透明度、缩放、`Shadow` / `InnerShadow` 均随进度平滑插值（绘制阶段读取进度，不逐帧重组）；指示器开启 `chromaticAberration` 色散。所有折射参数经 `safeDpPx` 夹在安全正值范围，杜绝 NaN / 负数。
  - 指示器与底栏容器同样只采样内容记录层这同一个**兄弟层** `backdrop`（位于内容 `layerBackdrop` 记录层子树之外）；内容层子树内仍然没有任何 `drawBackdrop`，不会形成记录层自采样循环。
- **页面切换**：`车站信息 ↔ 车站大屏` 使用 `AnimatedContent` 交叉淡入淡出 + 与底栏指示器滑动方向一致的轻微水平位移（约 1/9 屏宽）与缩放（0.975 → 1.0），滑入用弹簧、退出用 `tween` 淡出；过期页面显式携带自己的 `mode` 标题，切换期间标题不会串。
- **磨砂按钮 / 筛选胶囊（`GlassSurface` / `GlassButton`）**：弹性按压缩放（`spring(dampingRatio = 0.55, stiffness = 520)`）、按压高光进度、底色 / 金色染色 / 渐变描边用 `animateColorAsState` + 弹簧平滑过渡，切换选中态不再生硬跳变。
- **层叠红线不变**：`drawBackdrop` 仍只出现在底部悬浮导航栏及其指示器（记录层之外的兄弟节点），`CrashGuard` 安全模式、API 26–32 磨砂降级、深浅主题、`network_security_config` 与零 WebView 约束全部保留。

## 帧率与丝滑度优化（v1.0.3）

v1.0.2 真机实测「过渡动画生硬、卡」，v1.0.3 针对 GPU 渲染与 Compose 重组两大卡顿源做了彻底整治：

- **全屏只保留 1 次轻量折射**：`NavIndicator` 改为 **零采样** 轻玻璃高光胶囊（半透明暖金/白渐变 + 顶部高光细描边 + 内圈柔光 + 轻投影），不再对 `backdrop` 做第二遍 `vibrancy + blur + lens`；底栏容器 `LiquidGlassSurface` 单层固定 `vibrancy() + blur(6dp) + lens(10dp, 14dp, chromaticAberration = false)` + 高光 + 双层细描边（外圈渐变 + 内圈柔光）。去掉 `chromaticAberration = true` 的多通道色散采样。
- **RenderEffect 不再逐帧重建**：`blur` / `lens` 半径改为 `remember` 的固定常量，`effects` lambda 不读取任何动画状态；表面填充 / 描边颜色与按压进度只在绘制阶段读取，`GlassSurfaceImpl` 的 `drawBackdrop` 修饰符在动画期间保持相等、不触发 `invalidateDrawCache() → updateEffects()`。按压缩放改在 `graphicsLayer` 图层块中读取弹簧状态，弹簧动画全程零重组。
- **底栏滑动手感**：指示器只走 `graphicsLayer` 的 `translationX + scaleX/scaleY`（速度驱动果冻拉伸）硬件合成；拖动时在指针手势里直接 `snapTo`（无协程调度延迟，跟手），松手按位置 + 速度投影吸附到最近 tab，弹簧改为高刚度高阻尼（`dampingRatio = 0.88, stiffness = 620`），干脆利落不过冲。
- **Tab 切换过渡精简**：`AnimatedContent` 去掉 `scaleIn/scaleOut` 与弹簧滑移，改为 `fadeIn(180ms, 0.25→1) + 6% 位移 (190ms tween)` / `fadeOut(130ms)`，切换瞬间响应、少整屏重录 `layerBackdrop`。
- **消灭「每秒全页重组」**：`AppStore.nowMs` 每秒更新曾被顶栏、时钟、每张车次卡片、数据来源卡片、大屏整张表直接读取。v1.0.3 把时钟读数下沉到 `NowDateText` / `NowClockText` / `FetchedAgeItem` / `NextRefreshText` / `BoardPagerText` 等最小 Composable；新增 `AppStore.nowMinuteMs` 分钟桶，车次状态（`TrainStatusPill`）、筛选结果（`StationInfoScreen`）、大屏车次模型（`BoardBody`，`filledModel` 过滤 + 排序每分钟才重算一次）全部用 `derivedStateOf` 按分钟派生，翻页页码按 20 秒节拍派生。
- **红线与功能全部保留**：`layerBackdrop` 兄弟层红线（记录层内无任何 `drawBackdrop`）、`CrashGuard` 安全模式、API 26–32 磨砂降级、深浅模式、550W 片头与开关、零 WebView、`network_security_config`（仅 `39.106.52.177` 放行 HTTP）。

## 滑动动画优化（v1.0.4）

- **页面改为原生 `HorizontalPager`**：`01 车站信息 ↔ 02 车站大屏` 由 `AnimatedContent` 换成 `HorizontalPager`（`beyondViewportPageCount = 1`，弹簧吸附 `dampingRatio = 0.92, stiffness = 420`，位置阈值 0.42），手势中两页直接跟手，松手后不再另播一次整屏动画；打开片头 / 选站 / 设置期间 `userScrollEnabled = false`。
- **底栏与 Pager 同源**：`NavIndicator` 位置直接读取 Pager 的连续进度（`currentPage + currentPageOffsetFraction`），页面滑动、点击 Tab、在玻璃胶囊上拖动都驱动同一个位置；只有完全吸附后才通过 `snapshotFlow` 调用 `store.switchMode`（大屏翻页计时等业务状态仍只在整页停稳后切换）。
- **底栏拖动**：`pointerInput` + 手写速度投影改为 `draggable` + 单一 `Channel` 驱动的 `pager.scroll(MutatePriority.UserInput)` 协程，整个手势不为每个触摸事件启动协程；松手按速度投影吸附到最近页。组合被销毁时 `DisposableEffect` 关闭通道并取消协程，防止泄漏。
- **指示器果冻形变精简**：中间位置（两页之间）水平略拉长 +4.5% / 垂直压扁 −3.5%，按压时再放大 2%，仍只走 `graphicsLayer`，零采样。
- **不变的红线**：底栏 `LiquidGlassSurface` 仍是唯一采样点且参数固定（`blur(6dp) + lens(10dp, 14dp)`），`layerBackdrop` 只包裹 Pager 内容层，记录层内没有任何 `drawBackdrop`；`NavIndicator` 仍是零采样胶囊。

## 新年红金主题与「按 19 铁路局选站」（v1.0.14 · versionCode 15）

- **「新年红金」1:1 视觉还原**（`Theme.kt` + `Components.kt`）：
  - **深酒红暗纹背景**：`Modifier.appBackground` 纯 Compose `Canvas` 绘制 `#6B131B → #490A10` 竖向渐变 + 极淡暖金（`#D8B165`，约 5.5% 透明度）45° / −45° 菱形暗格纹（26dp 间距、0.8dp 线宽）与顶部柔和暖光，零图片体积；仅「新年红金」主题生效，普通主题仍为纯色背景、无暗格纹。Root 两层背景、设置页、法律声明弹窗、全国车站页背景统一改用该修饰符。
  - **细金描边半透卡片**：`ThemePalettes.panelFill` 让 `Panel` 在「新年红金」下使用半透深红 / 暗金渐变底（左上暗金 → 深红 → 暗酒红），配合 `1dp` 暖金细框 `#D8B165`（`Palette.border` ≈ 34% 透明度）；选中 / 当前项使用更亮的暖金描边（`borderStrong` ≈ 86%）与轻暖金光底色。调色板同步更新：暖金 `#D8B165`、亮金文字 `#FFE2A8`、暖白主文字 `#FFF4DA`、米金副说明 `#F0CFA0`。
  - **金边祝福横幅**（`NewYearBanner`，仅「新年红金」主题显示在 `01 车站信息` 顶部标题上方，可在「设置 → 外观与配色 → 顶部新年祝福条」关闭）：圆角细金描边胶囊（`1dp #FFDD8F`）、内部深酒红绸带横向渐变、左侧金色菱形盘扣祥纹（45° 圆角方框 + 十字细线）、两侧各 4 根金色短竖条（由外向内渐亮）、`2027 · 新年快乐  一路平安 · 万事顺遂` 居中紧凑排版。
  - **排版气质**：等宽英文眉标（`01 / INFORMATION`、`BUREAU · 按铁路局选站`）、醒目暖白主标题、米金副说明；全部沿用原有 `textStyle` 体系。
- **新增「按 19 铁路局选站」折叠 / 展开面板**（`BureauData.kt` + `BureauSection.kt`，位于 `01 车站信息` 顶部、数据来源卡片之前）：
  - **随包数据**：`assets/bureau_data.json` 与网页版 `bureau_data.js` 同源（CnTrainHub 公开数据 + 本地 12306 站名快照推断，`builtAt 2026-12-27`），含 18 个铁路局 + 未归属共 19 项、3,423 站归属映射与各局城市站数；启动后在 IO 线程解析，离线可用。
  - **紧凑 3 列网格**：19 张局卡显示「局名 + 当前角标 + N 站 · N 城」；当前站所属局带「当前」胶囊、展开中的局卡亮金描边 + 暖金底。
  - **点击展开辖区**：`BUREAU · 北京局` / `北京局 辖区车站`、方位说明与「N 站 / N 城」、非官方提示；城市筛选胶囊（全部城市 + 各城市站数，限高滚动）；局内搜索（站名 / 拼音 / 缩写 / 电报码，清空按钮）；2 列车站网格（最多 60 站，当前站高亮「· 当前」）。点车站即切换 `01/02` 当前站并持久化（复用 `AppStore.selectStation`，与全国车站目录同一条路径）；「收起」可折叠。
  - **诚实边界**：照网页版标注「铁路局归属为公开数据与站名快照推断（非官方），交界地区可能有跨局例外」；青藏集团按全称显示；未归属车站单列，不编造归属，也不新增任何站名。
- **保留全部既有功能与红线**：`v1.0.12`「和谐」红色机车图标、`v1.0.13` 底栏液态玻璃光学高光修复、`drawBackdrop` 仅在 `Glass.kt`、零 WebView（注释亦不出现字面）、隐私政策 / 法律声明 / 版权说明、`05 列车预警`、11 套主题、6 Tab 底栏全部保留。
- **版本**：`1.0.14 (15)`（`app/build.gradle.kts` 与设置页同步）。

## 底栏液态玻璃光学高光修复（v1.0.13 · versionCode 14）

- **合入用户提供的 Codex 补丁**（`知轨-v1.0.11-底栏液态玻璃修复`），针对底栏「双层描边、高光过量、指示器叠玻璃」做减法，回归 Backdrop 自带的光学高光：
- **`Glass.kt`**：`Highlight` 透明度 `0.82 → 0.66`；`Shadow` 由 `12dp` 收为 `8dp`（alpha 深色 `0.45 → 0.27`、浅色 `0.16 → 0.12`）；移除自绘 `doubleBorderBlock` 双层白边 / 内圈，`onDrawFront = {}`，外框只保留 Backdrop 自身高光；不再使用的 `SolidColor` 导入删除。
- **`Root.kt` 底栏折射参数**：`blur 3dp → 4dp`、`lensHeight 14dp → 12dp`、`lensAmount 22dp → 16dp`；`boost = navBoost`（`remember(press)` 固定引用，避免 drawBackdrop 修饰符比较失配而逐帧重建 RenderEffect）。
- **`NavIndicator` 极简化**：选中胶囊改为轻薄半透明暖金 / 白渐变 + 单一道内收 `0.8dp` 细描边（`inset 0.4dp`），去掉不透明白底、第二层玻璃、顶部白亮内高光与 `shadow`；只给已折射的底栏轻度染色，不重复采样。
- **内容留白统一**：新增 `BottomNavHeight = 64.dp`、`BottomNavOuterMargin = 10.dp`、`BottomNavContentClearance = BottomNavHeight + BottomNavOuterMargin + 10.dp`（84dp）；信息 / 大屏 / 时刻 / 位置 / 预警 / 设置 6 个页面底部留白全部改用 `BottomNavContentClearance + navBottom`。
- **设置页液态玻璃状态行**：说明文字同步为「vibrancy + blur 4dp + lens 12/16dp；选中胶囊为半透明轻染色单边高光，不重复采样」。
- **红线不变**：`drawBackdrop` 仍仅在 `Glass.kt`；图标（「和谐」红色机车）、零 WebView、隐私政策 / 法律声明 / 版权说明、05 预警、11 套主题均未改动。
- **版本**：`1.0.13 (14)`（`app/build.gradle.kts` 与设置页同步）。

## 启动图标更换为「和谐」红色机车（v1.0.12 · versionCode 13）

- **新图标**：采用用户提供的「和谐」红色机车正面插画（`artwork/launcher-source.jpg`，主稿 `artwork/appicon-1024.png`），白底 `#FFFFFF`。
- **自适应图标（Android 8.0+）**：`mipmap-anydpi-v26/ic_launcher.xml` / `ic_launcher_round.xml` 保持不变（背景 `@color/ic_launcher_background` 由 `#0B0D10` 改为 `#FFFFFF`，前景 `@mipmap/ic_launcher_foreground`）。前景为 108dp 透明画布，插画等比缩放、按内容外接框精确居中，最远像素半径限制在 `32.5dp`（66dp 安全圆半径 33dp，留 0.5dp 余量）：主内容 `42.2 × 60.0 dp`（占 108dp 画布 55.6%），受电弓顶部、两侧扶手、排障器与车轮底部在圆形 / 水滴 / 圆角矩形遮罩下均不裁切。原图与边缘连通的近白底色泛洪去除为透明，与 `#FFFFFF` 背景层无缝融合。
- **传统图标**：`mipmap-{m,h,xh,xxh,xxxh}dpi` 的 `ic_launcher.png`（白底方形）、`ic_launcher_round.png`（白底圆形）与 `ic_launcher_foreground.png`（108dp 透明前景）全部重新生成；传统图标内主内容高约 48dp 的 88%（最远点半径 22.9dp < 24dp 内切圆）。
- **启动页**：仓库无 `values-v31` 自定义启动页配置，Android 12+ 系统启动画面默认使用更新后的自适应图标（前景已收在安全区内，不裁切）；冷启动 550W 片头不变。
- **生成脚本**：`scripts/make_icons.py` 重写为白底去背 + 安全圆约束的自适应 / 传统图标生成流程（`python3 scripts/make_icons.py` 一键重建）。
- **版本**：`1.0.12 (13)`（`app/build.gradle.kts` 与设置页同步）。

## 底栏液态玻璃通透感修复（v1.0.11 · versionCode 12）

- **根因**：`glassSurface` 底色 alpha 偏高（`0.42–0.55`）、`fallbackGlass` 高达 `0.86–0.90`，把底栏背后的内容与折射几乎盖死；底栏 `blur 6dp + lens 10/14dp` 折射偏弱、模糊偏糊；指示器胶囊缺少玻璃高光边缘；Android 12 及以下或 `CrashGuard` 安全模式会静默降级，用户无从得知。
- **主题通透度（`Theme.kt`）**：深色 `glassSurface 0.14` / `fallbackGlass 0.64`；夜间暗红 `0.12 / 0.62`；新年红金 `0.16 / 0.68`；浅色 `0.18 / 0.68`；彩色 `0.22 / 0.72`。真实背景内容与折射清晰透出。
- **底栏折射（`Root.kt` `BottomGlassNav`）**：`LiquidGlassSurface` 固定常量改为 `blurRadius = 3.dp, lensHeight = 14.dp, lensAmount = 22.dp`（保持 `remember` 固定常量，严禁逐帧重建 RenderEffect；`layerBackdrop` 仍只包裹内容层、记录层内零 `drawBackdrop`）。
- **镜面高光（`Glass.kt` / `Root.kt` `NavIndicator`）**：`Highlight` 透明度 `0.62 → 0.82`；`doubleBorderBlock` 顶部高光 alpha 深色 `0.50` / 浅色 `0.92`（内圈柔光同步微增）；`NavIndicator` 新增顶部白亮内高光细描边（垂直渐变自顶边亮白向下淡出，零采样，纯 `drawBehind` 硬件层），现有描边与内圈柔光微增强。
- **实时诊断状态行（`SettingsScreen.kt`「外观与配色」底部）**：新增「液态玻璃状态」一行，实时显示 `已启用（AGSL 实时折射 · Android API xx）`；安全模式降级时显示 `已降级（安全模式已关闭采样 · 点此恢复）` 并给出「恢复」按钮（`CrashGuard.clearSafeMode` 清除安全模式标志与待展示崩溃记录，提示重启 App 生效）；系统低于 Android 13 时显示 `已降级（系统低于 Android 13，不支持 AGSL 折射）`。
- **版本**：`1.0.11 (12)`（`app/build.gradle.kts` 与设置页同步）。

## 隐私政策与法律声明（v1.0.10 · versionCode 11）

- **设置页「关于知轨与数据边界」新增两个可点击入口行**：「隐私政策」与「法律声明与许可证明」，点开为纯原生 Compose 全屏 `Dialog`（`BasicText` + 磨砂 `Panel`，零 WebView、不采样 `Backdrop`，随深浅模式与 11 套主题自适应）。
- **隐私政策**：应用名「知轨（RailMind）」、更新日期 `2026-12-31`；无需注册登录、无第三方广告 / 追踪 SDK、无云端画像；定位信息仅在用户主动点击「获取软件定位」或开启「后台预警监测」时通过系统 `LocationManager` 获取，仅在本机内存用于离线 haversine 距离估算，绝不上传至任何服务器，不写入持久化存储，离开 05 或点「清除定位」即清空（后台监测仅在前台服务运行期间内存持有）；本地存储仅 `SharedPreferences` 保存主题、字号、减少动效、提示音偏好、预警阈值及选定线路 / 车次，`filesDir` 缓存离线时刻与站坐标包（可在设置页随时重置）；网络请求仅后端车站大屏 / 语音合成 / 离线数据包与 Esri World Imagery 卫星底图瓦片；可随时在系统设置撤回定位与通知权限，不影响 `01–04` 正常使用。
- **法律声明与许可证明**：版权归属（`知轨 版权所有 / Copyright © 2026-2027 RailMind. All rights reserved.`）；非官方声明（与国铁集团、12306、各铁路局集团公司或任何官方机构无隶属、合作或授权关系）；数据与估算免责（时刻、站序、列车位置、速度、里程与预警均为离线计划数据估算推演，非实时、非官方，不作为出行或安全唯一依据，检票 / 正晚点 / 发车以现场及官方公告为准）；开源与数据署名（OpenStreetMap `@railroute-ts/china` ODbL-1.0、Esri World Imagery、第三方离线时刻数据免责、Backdrop 2.0.2 Apache-2.0）。
- **版本**：`1.0.10 (11)`（`app/build.gradle.kts` 与设置页同步）。

## 知轨命名与版权说明（v1.0.9 · versionCode 10）

- **App 显示名称**：由「车站信息屏」改为 **知轨**（`strings.xml` `app_name`），**包名 `com.andy.stationscreen` 不变**，可直接覆盖安装。
- **后台预警常驻通知**：渠道名与通知标题同步为「知轨 · 列车预警」（`AlertMonitorService.kt`）。
- **设置页「关于知轨与数据边界」**：显示应用名「知轨」、版本 `1.0.9 (10)`，卡片底部居中显示版权说明（随 11 套主题与深浅模式自适应配色，不采样 Backdrop）。
- **版权说明**（`SettingsScreen.kt` 与 README 原样）：

```
知轨 版权所有
Copyright © 2026-2027 RailMind. All rights reserved.
```

## 列车预警 与 主题设置（v1.0.8 · versionCode 9）

- **底栏 6 Tab**：`信息 / 大屏 / 时刻 / 位置 / 预警 / 设置`（极简图标 + 2 字短标签、`maxLines = 1`，360dp 窄屏不折行、不裁切、不拥挤）；仍共享同一个 `HorizontalPager` 与 `BottomGlassNav`（`Backdrop 2.0.2` 单层固定折射，`drawBackdrop` 仅在 `Glass.kt`）。原右上角齿轮保留为快速跳转「设置」页。
- **05 列车预警**（对齐网站 `#/alerts`）：
  - 数据：新增 `RailGeoRepository` 运行时直拉 `http://39.106.52.177:4310/site/rail_geo_data.js`（约 1.7 MB），流式解析 `RAIL_STATION_GEO`（OSM 近似站坐标，2214 站）与 `RAIL_LINE_DISTANCES`（估算里程），原子缓存到 `filesDir/rail_geo_data.js`；失败保留旧缓存并提示；不打包进 APK。复用 `RailDataRepository`（`rail_data.js`）。
  - 估算引擎（`AlertModel.kt`）：对齐 `geo_satellite_model.js` v1.10.0——缺站坐标按线路站序插值 / 首尾外推 / 单锚贴靠 / 越界或整线无锚记 missing；按当前北京时间（`RAIL_GEO_TIME_OFFSETS = [-1440, 0, 1440, 2880]` 分钟）对全国 659 线逐趟线性插值在途 / 停站位置；同车次去重保留最近一条；与设备软件定位做 haversine（R=6371.0088）直线距离筛选 `≤ 阈值`（含边界），按距离升序并按线路分组（最近铁路优先展示）。
  - 本机坐标：`LocationManager` 原生单次定位（仅在点击「获取软件定位」后请求一次，12 秒超时，不申请 Google Play Services），`ACCESS_COARSE/FINE_LOCATION` 运行时权限；坐标只存内存，离开 05 或「清除定位」立即清空，不写 `SharedPreferences`；阈值偏好 `0.5–100 km / 步长 0.5`（默认 5 km）单独持久化。
  - 后台预警监测：原生 `AlertMonitorService`（`foregroundServiceType="location"` + 低打扰常驻通知，`POST_NOTIFICATIONS`、`FOREGROUND_SERVICE_LOCATION`）开关默认关闭；不申请 `ACCESS_BACKGROUND_LOCATION`，不接入厂商私有 SDK；常驻通知显示阈值与最近命中估算摘要；不保证锁屏 / 各品牌胶囊 / 灵动岛（未真机验证），无远程推送。
  - 结果展示：预警车次数、10 项统计网格（扫描线路 / 车次 / 在途 / 可估算 / 用估算坐标 / 缺坐标跳过 / 估算补全站 / 无法估算站 / 去重后 / 最近可估算车次）、按线路分组卡片（车次、方向、线路、距你距离、阈值、机车车底 `—`、配属 `—`、估算速度、估算里程、估算坐标 DMS + 估算方法、区间、计划时刻、停站状态），未定位 / 无命中空态与 7 条诚实边界脚注完整保留。
  - 预警卫星图 · 估算位置：复用 Esri World Imagery 瓦片（纯原生 `Canvas`，保留署名，离线明示降级），叠加全国铁路线虚拟示意（按估算站序连站）、用户定位点、haversine 阈值圆、命中车次点与估算区间连线，阈值外最近车次用空心点；支持单指拖动、双指缩放、＋/－/全览；逐秒只刷新覆盖层且不重置用户视图；未定位时不画用户点和任何列车；点估算车次点可查看发站 / 终到与坐标说明。
- **主题配色（11 套，全 App 实时生效并持久化到 `stationscreen.theme`）**：`跟随系统 / 彩色 / 新年红金 / 浅色 / 深色 / 随站（旧）/ 丰台金黄 #D4A017 / 冰城青蓝 #38BDF8 / 铁路蓝 #2563EB / 夜间暗红 #B91C1C / 京张绿 #22C55E`；彩色主题按当前站色相生成柔和浅色底；新年红金为独立节庆主题（#B91C1C / #D4A017）并可在顶部显示细窄新年祝福条（可关）。
- **设置页重构（分组卡片）**：外观与配色（11 套色点预览、界面字号滑块 0.9–1.3× 全局缩放、减少动效开关 —— 片头改为 1.4 秒、翻页与切换动画改为瞬时）；广播与预警偏好（发车提醒提示音 正常 / 仅发车铃 / 关闭 本机偏好、当前预警阈值与后台监测状态、快速跳转 05 预警）；离线数据与缓存（`rail_data.js` / `rail_geo_data.js` 状态、版本、缓存大小、一键刷新）；各板块独立重置（车站信息 / 车站大屏 / 运行时刻 / 列列车位置 / 列车预警，均带二次确认弹窗）；关于与数据边界（1.0.8 (9)、路路通离线包、OSM ODbL-1.0、Esri World Imagery、非官方非实时诚实边界）。
- **红线保持**：纯原生 Kotlin + Compose + Canvas，零 WebView；`Glass.kt` 单层结构与 `CrashGuard.kt` / `network_security_config.xml` / 01/02/03/04 与 v1.0.7 全国运行图、v1.0.6 车站语音播报完整保留。

## 全国铁路运行图（v1.0.7）

- **`03 运行时刻` 升级为全国铁路运行图**（对齐网站 `#/timetable` 最新版）：数据来自 `http://39.106.52.177:4310/site/rail_data.js`（路路通离线包，约 3.4 MB，ES Module 文本 `export const RAIL_META / RAIL_TYPE_LABELS / RAIL_LINES / RAIL_DEFAULT_LINE / RAIL_LINE_BY_NAME`）。共 **659 条线路**（高速 101 / 普速 558 / 普高共线 0），其中 **436 条可绘、223 条无可绘站序**；默认 **京沪高速线** 1318 km / 23 站 / 显示 1016 列（原表 1210 条，末尾字母为内部时刻变体已合并显示）。
- **原生 HTTP 下载 + 本地缓存（`RailModel.kt` `RailDataRepository`）**：后台线程 `HttpURLConnection` 下载到 `filesDir/rail_data.js.tmp`，再用 `android.util.JsonReader` 流式解析（不整份建 DOM，防 OOM）并校验，最后原子替换 `filesDir/rail_data.js`；首次进入先读缓存立即显示，再后台尝试刷新；也可在 03 页点「刷新数据」手动重拉并显示下载进度。网络失败时继续用本地缓存（界面提示）；无缓存则显示错误与「重试加载」，并优雅回退到 v1.0.6 的本地演示运行图（`LegacyDemoTimetableBody` / `LocalDemo`）。
- **线路选择弹层**：类别 `全部 / 高速 / 普速 / 可绘`（显示数量）+ 搜索框（同时匹配线名与站名，跨类别搜索），每行显示类型、里程、站数、可绘车次数（原表条数）；选中即切换线路并重置选中车次 / 晚点 / 缩放。
- **虚拟时钟（03 独立）**：`1× / 10× / 60× / 300×` 倍速、暂停 / 继续、`HH:mm` 跳转；全新安装从当天 08:10:00 起跑（与网站一致）；不关联 01/02/04。
- **高性能运行图 `Canvas`（纯 Compose Canvas，零 WebView）**：暗色画布，横轴底部站序、右侧纵轴时间向下（`24:00+` 连续小时跨零点）；坐标公式与网页一致（桌面 1120×566 / 窄屏 430×620 逻辑坐标等比缩放）；1000+ 列车按 `displayTrainNo` 合并变体后，非选中车次合并为**单条 Path 一次绘制**，选中车次单独加粗高亮并最后绘制；站名按可视范围自动抽稀、时刻刻度步长随缩放自适应。
- **交互**：拖动平移、双指缩放（锚点中点）、`＋ / －` ×1.5、`全景`、`跟随` 开关、缩放百分比；当前时刻横虚线 + 「现在 HH:mm」+ 在途圆点（按时刻表相邻站线性插值站序）；已通过区段顶部遮罩。点击运行线或在途点选中列车，底部「已选列车」面板显示车次、类型·方向·线名、始发→终到、状态 pill、始发/终到/停站数/当前推算、`模拟晚点 +10 分` / `恢复正点`（显示「推演晚点 +N 分」）、停站明细（到开时刻，≥24:00 显示「次日 HH:mm」）；原表带变体后缀的车次会注明原表车次名。
- **数据口径脚注**：说明 659 条线路（高速 101 / 普速 558 / 普高共线 0）、436 可绘 / 223 无可绘站序，纵轴 24:00 后为跨零点次日，状态与晚点均为本地推算、非实时。
- **红线保持**：仍为纯原生 Kotlin + Compose + Canvas，无任何 WebView；未改动 `Glass.kt` / `CrashGuard.kt` / `network_security_config.xml` / `VoiceAnnouncer.kt` / `VoiceModel.kt` / `VoiceUi.kt` / 01/02/04 页面与 Backdrop 2.0.2 单层结构；`HorizontalPager` 4 Tab 保持不变；01 车站语音播报（v1.0.6）完整保留。

## 车站语音播报（v1.0.6）

- **01 车站信息顶部卡片 `STATION VOICE / 车站语音播报`**：自动播报开关（`SharedPreferences` 持久化）、当前状态、下一次推算播报时刻 / 场景 / 车次、「停止播报」按钮与「点车次试听」提示，标注「本地推算 · 非官方」。
- **本地时刻推算（`VoiceModel.kt`）**：逐条对照网页端 `/site/voice_model.js`——检票开点前 20 分、催促开点前 10 分、停止检票开点前 5 分、到站按终到计划到点（过路车提前 10 分作「到站预告」）；仅当天真实 payload 生效，按北京时间计算，到点后 90 秒内可追赶，同一事件按 key 去重只播一次；切换车站或离开 / 返回 01 页面会重新计时并停止当前播放。
- **云端合成 + 原生播放（`VoiceAnnouncer.kt`）**：`POST http://39.106.52.177:4310/api/announcements/synthesize`，请求体 `{ scene, fields: { trainNo, origin, dest, platform, through } }`，读取返回的 `url`（相对路径自动拼服务器地址），用 `HttpURLConnection` 下载 WAV 到 `cacheDir` 临时文件，再交给原生 `MediaPlayer`（`AudioAttributes`：`USAGE_MEDIA` + `CONTENT_TYPE_SPEECH`）播放；不内置本地音频包。
- **并发与停止**：每次播报递增请求序号并取消上一条协程 / 断开连接 / 释放上一条 `MediaPlayer`，下载与回调都校验序号，防止串音；播报完成 / 出错自动清理临时文件。
- **点车次试听**：点击 01 车站信息任意车次行打开底部弹窗「{车次} 次播报试听」，列出 检票 / 到站 / 催促 / 停止检票 4 个场景及推算时刻、说明和「试听」按钮（无对应计划时刻则禁用），底部带状态、「停止播报」、「关闭」及非官方来源说明；试听不受自动播报开关限制。

## 崩溃安全网（v1.0.1 新增）

- `StationScreenApplication` 安装 `Thread.setDefaultUncaughtExceptionHandler`，把未捕获异常完整堆栈（时间、线程、机型 / Android 版本、堆栈）同步写入 `SharedPreferences`。
- Android 11+ 启动时额外读取 `ActivityManager.getHistoricalProcessExitReasons()`，可获取 RenderThread 原生崩溃（SIGSEGV）、ANR 等系统保存的退出原因与堆栈。
- 下次冷启动若发现上次崩溃：在 `MainActivity.onCreate()` 里、`setContent` **之前**用系统原生 `AlertDialog` 显示「上次崩溃日志（可复制）」（`TextView` 可选中 + `ScrollView` + 「复制日志」按钮），即使本次 Compose 首帧仍崩也能看到堆栈；同时不播片头，本次启动进入安全模式（关闭 Backdrop 实时采样，退回磨砂材质），下次启动自动恢复正常。
- 正常启动（无崩溃记录）不显示任何提示、不影响体验。

## 数据与权限

- `GET http://39.106.52.177:4310/api/stations`
- `GET http://39.106.52.177:4310/api/screen/trains?station=<id>`
- `POST http://39.106.52.177:4310/api/announcements/synthesize`（请求 `{ scene, fields }`，返回 `{ ok, url, meta }`）与同一主机 `http://39.106.52.177:4310/audio/station_announcements/*.wav` 音频 GET
- `app/src/main/res/xml/network_security_config.xml`：默认禁止明文 HTTP，**仅对 `39.106.52.177` 放行**；仅声明 `INTERNET` 权限。
- 所有 JSON 字段宽松解析（缺失 / null / 类型漂移都不会崩溃），无演示假数据。

## 构建

环境：JDK 21、Android SDK Platform 37.2、Build-Tools 37.0.0。

```bash
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

CI：`.github/workflows/build-apk.yml` 在 `ubuntu-latest` 上用 `./gradlew :app:assembleDebug` 编译 debug 签名 APK，校验后上传 `StationScreen-Android-apk` 产物（含 `StationScreen-Android.apk` 与 `apk-sha256.txt`）。

## 实际采用的版本

| 组件 | 版本 |
| --- | --- |
| Backdrop（`io.github.kyant0:backdrop`） | 2.0.2（依赖 `io.github.kyant0:shapes:1.2.1`） |
| Kotlin / Compose Compiler 插件 | 2.4.21 |
| Compose Multiplatform 工件（Android 解析到 androidx Compose） | 1.13.0 |
| Android Gradle Plugin | 9.5.3（内置 Kotlin） |
| Gradle | 9.9.3 |
| compileSdk / targetSdk | 37.2 / 37（Backdrop AAR 要求 `minCompileSdk=37, minCompileMinorSdk=2`） |
| minSdk | 26（Android 8.0） |
| activity-compose / core-ktx | 1.13.0 / 1.19.1 |

## 工程结构

```
app/src/main/java/com/andy/stationscreen/
  MainActivity.kt        入口（edge-to-edge + Compose + 原生崩溃日志对话框）
  Models.kt              宽松 JSON 解析的数据模型
  ApiClient.kt           HttpURLConnection 客户端
  BoardRules.kt          上下行 / 检票候车 / 翻页 / 北京时间规则
  VoiceModel.kt          车站语音播报的本地时刻推算模型（对照 voice_model.js）
  VoiceAnnouncer.kt      语音播报状态、云端合成下载与 MediaPlayer 播放
  VoiceUi.kt             01 语音播报卡片与「次播报试听」弹窗
  AppStore.kt            状态、定时刷新、目录与搜索
  Theme.kt               深 / 浅双主题与外观模式
  Glass.kt               Backdrop 液态玻璃（仅底部悬浮导航栏）与磨砂材质实现
  CrashGuard.kt          未捕获异常捕获 + ApplicationExitInfo 读取 + 安全模式
  StationScreenApplication.kt  应用入口（安装崩溃捕获）
  Components.kt          Panel、徽标、状态胶囊、数据来源卡片、手绘图标
  Root.kt                顶栏、车站切换、底部悬浮玻璃导航栏
  StationInfoScreen.kt   01 车站信息
  ShowBoardScreen.kt     02 车站大屏
  StationPickerScreen.kt 全国车站搜索
  TimetableScreen.kt     03 运行时刻入口（全国运行图 / 加载失败时回退本地演示）
  RailModel.kt           全国铁路运行图模型、流式解析、下载缓存与几何/状态规则
  RailTimetableScreen.kt 03 全国铁路运行图（Canvas 绘制、手势、线路选择弹层、已选列车面板）
  LegacyTimetable.kt     03 本地演示回退（v1.0.6 原 DemoRoute 推演，仅离线兜底）
  SettingsScreen.kt      设置与关于
  IntroScreen.kt         冷启动 550W 站务推演片头（Canvas 雷达 + 渐变标题 + 进度条）
app/src/main/res/xml/network_security_config.xml
scripts/make_icons.py    由 artwork/appicon-1024.png 生成 launcher 图标（安全区自适应前景 + 传统方形/圆形）
artwork/                 图标主稿（appicon-1024.png）与原始插画（launcher-source.jpg）
```

## 已知限制

- 仅限个人侧载，非官方数据：车次来自 12306 微信小程序「车站大屏」接口的非官方代理，不是铁路官方授权实时数据；不提供正晚点与检票口。
- 上行 / 下行按车次号末位奇偶推断，检票 / 候车按计划开点本地推断，均仅供参考。
- 真实 AGSL 折射仅在 Android 13+ 开启（仅底部悬浮导航栏），其余控件与 Android 8–12 为磨砂外观。
- 使用 debug 签名（个人侧载可直接安装）；未上架应用商店。

## 版权

```
知轨 版权所有
Copyright © 2026-2027 RailMind. All rights reserved.
```
