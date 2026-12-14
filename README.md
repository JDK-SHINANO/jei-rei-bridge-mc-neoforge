# JEI-REI Bridge

[English](README.en.md)

把模组的 JEI 配方转换成 REI 显示的 NeoForge 1.21.1 模组。整合包内通过 JEI 注册的配方类别、配方、催化剂与原料，运行时统一转换为 REI 的类别和显示，由 REI 搜索与浏览。

## 是什么

本模组面向 Minecraft 1.21.1 / NeoForge 21.1.248 / REI 16.x，提供一个通用桥接，不针对具体模组写特判：

- JEI 侧（`@JeiPlugin`）：`configureJei` 中调用 `IJeiFeatures#disableJeiGui()`，只保留 JEI 的 API、原料/配方注册与运行时，不绘制 JEI 自带界面。`onRuntimeAvailable` 之后通过 `IRecipeManager` 的公共查询接口（`createRecipeCategoryLookup`、`createRecipeLookup`、`createRecipeCatalystLookup`、`createRecipeLayoutDrawable` 等）动态读取全部可见类别、配方、槽位原料与催化剂。
- REI 侧（`@REIPluginClient`）：把读取结果注册为 `DisplayCategory` / `Display`。类别 ID 使用 JEI `RecipeType` 的 UID；标题、图标、宽高、边框与催化剂取自 JEI 类别及催化剂查询；原料按 JEI 槽位分组映射到 `getInputEntries` / `getOutputEntries` / `getRequiredEntries`；显示直接调用原 JEI 类别的 `IRecipeLayoutDrawable#drawRecipe` 渲染，保留模组自定义背景、槽位、动画与文本；悬停提示通过 `ITooltipBuilder` 转为 REI 提示，点击槽位或按 R/U 调用 `ViewSearchBuilder` 打开 REI 的配方/用途视图。
- 加载时序：REI 收到配方同步包后先在自己的线程重载插件（本实例 `registerRecipesInAnotherThread=true`），JEI 在同一事件的 LOWEST 优先级才启动并回调 `onRuntimeAvailable`。本模组用客户端 tick 状态机等待 REI 当前重载结束，再触发一次 REI END 阶段重载；若 REI 自动重载已用当前 JEI 运行时完成注册，则跳过。
- 只读桥接结果：`bridgeOnly=true`（默认）时，两个 Mixin 拦截 `CategoryRegistryImpl#acceptPlugin` 与 `DisplayRegistryImpl#acceptPlugin`，REI 自身和其他模组的 REI 插件不再注册类别与显示，REI 只展示桥接结果（REI 的界面、物品列表、收藏等核心功能保留）；`bridgeOnly=false` 时保留 REI 原生类别与显示，桥接只补充 REI 尚未注册的类别。

### 已验证结果

在完整整合包副本（118 个模组，含 simulated、Create、AnvilCraft 等）上用无头 Xvfb 客户端实测：131 个 JEI 类别、32637 条配方全部转换，`failedCategories=0`、`lookupErrors=0`、`layoutErrors=0`、`badRecipes=0`、`unconvertedTypes={}`；进入世界、打开 REI、搜索、R/U 查配方/用途、标准槽位悬停与点击均正常，无崩溃。专用服务器在无 JEI/REI 与带 JEI/REI 两种组合下均正常启动，只打印初始化日志，不加载客户端类。

### 版本约束

JEI 固定为 **19.43.0.398**。整合包内 `create-aeronautics-bundled` 内嵌的 `simulated 1.3.0` 带有 Mixin `simulated.mixins.json:silence_jei.ItemStackListFactoryMixin`，它注入 JEI 内部类 `ItemStackListFactory#create` 方法中对 `LOGGER.error(String,Object,Object)` 的调用；JEI 从 19.44 起把这段调用移入 `lambda$create$2`，19.76.x 上该 Mixin 注入失败会导致游戏在 JEI 启动阶段崩溃。19.43.0.398 是仍能匹配该 Mixin、且具备 `IJeiFeatures#disableJeiGui()`（19.42+）的版本；19.43 也不需要 `mezz_config`。

## 怎么用

### 安装

客户端 `mods/` 放置两个文件：

- `jei-rei-bridge-0.1.0.jar`
- `jei-1.21.1-neoforge-19.43.0.398.jar`

不要放其他版本的 JEI，也不要放 `mezz_config` / `mezz_config_gui`（JEI 19.43 不需要）。REI 16.0.799 保持原样。

服务端：不需要安装本模组；误放到服务端 `mods/` 时只做空转，不加载任何客户端类，也不需要 JEI/REI。

### 配置

`config/jei-rei-bridge.json` 默认内容：

```json
{
  "enabled": true,
  "bridgeOnly": true
}
```

- `enabled=false`：完全停用桥接，JEI 界面也不会被禁用，REI 保持原样。
- `bridgeOnly=false`（实验性）：保留 REI 原生类别与显示，桥接只补充 REI 中尚未存在的类别。

### 构建

需要 Java 21 与仓库自带 Gradle wrapper。编译依赖不在仓库内，需先准备好：

- `libs/`：JEI 19.43.0.398、REI 16.0.799、Architectury 13.0.11、Cloth Config 15.0.140 的 NeoForge 1.21.1 jar。
- `libs-dev/`：Minecraft 1.21.1 + NeoForge 21.1.248 的合并编译工件，以及 FML loader、event bus、Sponge Mixin、log4j-api、gson、commons-lang3、brigadier、datafixerupper、JetBrains annotations。

准备好后执行：

```bash
./gradlew build --offline
```

产物：`build/libs/jei-rei-bridge-0.1.0.jar`。

## 目录

```
jei-rei-bridge/
├── README.md                    中文说明
├── README.en.md                 英文说明
├── LICENSE                      GPL-3.0 全文
├── .gitignore
├── build.gradle                 离线构建脚本（仅 java 插件 + 本地 jar）
├── settings.gradle
├── gradle.properties
├── gradlew / gradlew.bat / gradle/wrapper/
├── src/
│   ├── main/java/me/shinano/jeireibridge/
│   │   ├── JeiReiBridge.java            模组入口，服务端只读配置
│   │   ├── BridgeConfig.java            JSON 配置与 REI 插件屏蔽判断
│   │   ├── client/
│   │   │   ├── ClientBootstrap.java       客户端 tick 注册
│   │   │   ├── JeiBridgePlugin.java       JEI 插件，禁用 JEI GUI 并传运行时
│   │   │   ├── BridgeReiPlugin.java       REI 插件，注册桥接类别与显示
│   │   │   ├── BridgeScheduler.java       JEI/REI 重载时序状态机与快照缓存
│   │   │   ├── BridgeSnapshot.java        JEI 类别/配方/催化剂快照构建
│   │   │   ├── BridgedCategory.java       REI 类别（标题/图标/尺寸）
│   │   │   ├── BridgedDisplay.java        REI 显示（原料列表与懒加载布局）
│   │   │   ├── JeiLayoutWidget.java       绘制 JEI 布局、提示与点击转发
│   │   │   ├── IngredientConverter.java   JEI 物品/流体到 REI EntryStack 转换
│   │   │   └── SimpleTooltipBuilder.java  按 JEI 19.43 接口实现 ITooltipBuilder
│   │   └── mixin/
│   │       ├── CategoryRegistryImplMixin.java  屏蔽 REI 其他插件类别注册
│   │       └── DisplayRegistryImplMixin.java   屏蔽 REI 其他插件显示注册
│   └── main/resources/
│       ├── META-INF/neoforge.mods.toml
│       └── jeireibridge.mixins.json
└── docs/
    └── crash-review-2026-12-14.md   JEI 版本兼容崩溃日志审阅
```

## 依赖

运行时（仅客户端）：Minecraft 1.21.1、NeoForge 21.1.248、REI 16.0.799、JEI 19.43.0.398，以及 REI 自带依赖 Architectury 13.0.11 与 Cloth Config 15.0.140。服务端无依赖。

构建：Java 21、Gradle 9.2.1（wrapper 已随仓库提供）。第三方 jar 与 Minecraft/NeoForge 编译工件不随仓库分发，见「构建」一节。

## 边界

### 已知限制

- 只索引物品与流体两种 JEI 原料类型；其它自定义原料类型由 JEI 布局正常绘制，但无法被 REI 左侧物品列表反查。
- 桥接显示内槽位的悬停提示、点击查配方/用途与 R/U 由本模组转发；REI 原生的 "+" 合成转移按钮、显示收藏等依赖 REI 槽位与转移处理器的功能不适用于桥接显示。
- 个别 JEI 类别用自定义 draw 绘制物品且不创建可见槽位（如 AnvilCraft 矿物涌泉的方块预览），这些元素可以正常显示，但无法悬停提示或点击跳转。
- 隐藏配方/隐藏类别以 JEI 运行时的可见集合为准；运行期若模组直接调用 `hideRecipes` / `unhideRecipes` 且未触发 JEI 重启，需要重新进入世界后桥接才会更新。
- 仅兼容 JEI 19.42–19.43.x；不要与 JEI 19.44+ 同用（原因见「版本约束」）。

### 维护状态

仅在本整合包环境（Minecraft 1.21.1 / NeoForge 21.1.248 / REI 16.0.799 / JEI 19.43.0.398）验证，其它版本不保证。

## 许可

本项目以 GNU General Public License v3.0（GPL-3.0-only）发布，全文见 [LICENSE](LICENSE)。可自由使用、修改与再分发；衍生作品须同样以 GPL-3.0 开源并保留版权与许可声明。
