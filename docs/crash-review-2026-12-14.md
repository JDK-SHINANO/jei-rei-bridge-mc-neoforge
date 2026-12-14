# 崩溃日志审阅（2026-12-14）

审阅范围：`crash-reports/crash-2026-12-14_21.48.36-client.txt`、`crash-2026-12-14_21.47.23-client.txt`、`crash-2026-12-14_21.45.41-client.txt`、`logs/latest.log`、`logs/debug.log`（仅作旁证）、`logs/rei.log`、`logs/rei-issues.log`、`config/jei-rei-bridge.json`。
环境：MC 1.21.1 / NeoForge 21.1.248 / FML 4.0.43 / Mixin 0.8.7 / MixinExtras 0.5.3 / JEI 19.76.1.484 / REI 16.0.799 / Java 21.0.13.1。

## 1. 结论摘要（三句以内）

最近两次崩溃（21:47:23 与 21:48:36）是同一根因：Create Simulated 1.3.0（`simulated`）的 `simulated.mixins.json:silence_jei.ItemStackListFactoryMixin` 在注入 JEI 的 `ItemStackListFactory` 时找不到目标方法，抛出 Mixin `InjectionError` 并升级为 `MixinTransformerError`，发生在 JEI 启动的“注册材料（registerIngredients）”阶段。第三次（21:45:41）是另一类异常（`MultiPlayerGameMode` 中 `minecraft.player` 为空的 NPE，发生时机像离开世界/换世界时），与这两次不是同一根因。崩溃栈、日志均无 `jei-reibridge` 的 mixin/插件帧，`jei-reibridge` 0.1.0 在崩溃前已正常初始化并完成它的 REI 侧工作；本崩溃是 `simulated 1.3.0` 与 `JEI 19.76.1.484` 之间的版本不兼容，`jei-rei-bridge` 只是让 JEI 被启用/加载，从而暴露了该不兼容。

## 2. 两次崩溃对照表

| 次数 / 时间 | 异常类型 | 根因 | 是否涉及 jei-reibridge | 关键栈顶帧 |
|---|---|---|---|---|
| 第 3 次（最近）2026-12-14 21:48:36 | `org.spongepowered.asm.mixin.transformer.throwables.MixinTransformerError`；`Caused by` `org.spongepowered.asm.mixin.injection.throwables.InjectionError` | `simulated` 模组的 `simulated.mixins.json:silence_jei.ItemStackListFactoryMixin` 对 `mezz.jei.library.plugins.vanilla.ingredients.ItemStackListFactory` 的 MixinExtras 回调 `simulated$error(Logger, String, Object, Object, Operation, LocalRef)V` 注入失败：`(0/1) succeeded. Scanned 0 target(s)` | 否（无 bridge 帧；bridge 插件/混合器此前均成功应用） | `VanillaPlugin.registerIngredients(VanillaPlugin.java:195)` → `IngredientManagerBuilder.registerIngredients:54` → `PluginLoader.registerIngredients:90` → `JeiStarter.start:125` → `StartEventObserver.onRecipesUpdatedEvent:103` |
| 第 2 次 2026-12-14 21:47:23 | 同上：`MixinTransformerError`；`Caused by` `InjectionError` | 同上，完全相同的 mixin、目标类与失败计数 | 否 | 同上，`VanillaPlugin.registerIngredients(VanillaPlugin.java:195)` → … → `StartEventObserver.onRecipesUpdatedEvent:103` |
| 第 1 次 2026-12-14 21:45:41（旁证） | `java.lang.NullPointerException` | `Cannot invoke "net.minecraft.client.player.LocalPlayer.getInventory()" because "this.minecraft.player" is null`，发生在 `MultiPlayerGameMode.ensureHasSentCarriedItem(MultiPlayerGameMode.java:284)`（由 `MultiPlayerGameMode.tick:270` 调用） | 否（栈中无 bridge；有 `simulated.mixins.json:quiet_use.MultiPlayerGameModeMixin` 参与该类变换，但 NPE 本身是原版 tick 路径） | `MultiPlayerGameMode.ensureHasSentCarriedItem:284` → `MultiPlayerGameMode.tick:270` → `Minecraft.tick:1805` → `Minecraft.runTick:1161` |

## 3. 逐次崩溃详述

### 3.1 最近一次：21:48:36（`crash-reports/crash-2026-12-14_21.48.36-client.txt`）

- 时间与描述：21:48:36，`Unexpected error`（第 10–11 行）。
- 最顶层异常：`org.spongepowered.asm.mixin.transformer.throwables.MixinTransformerError: An unexpected critical error was encountered`（第 13 行）。
- 触发路径（栈底下方 → 实际类加载点）：
  - `Minecraft.runTick` (48) → `ClientPacketListener.handleUpdateRecipes` (40) → `ClientHooks.onRecipesUpdated` (39) → `EventBus.post` (38) → `StartEventObserver.onRecipesUpdatedEvent:103` (35) → `startIfReady:114` (34) → `transitionState:202` (33) → `JeiStarter.start:125` (32) → `PluginLoader.registerIngredients:90` (31) → `PluginCaller.callOnPlugins:26` (30) → `IngredientManagerBuilder.registerIngredients:54` (29) → `VanillaPlugin.registerIngredients(VanillaPlugin.java:195)` (28)。
  - 第 28 行是 JEI 在 `VanillaPlugin.registerIngredients` 里触发某个类加载（`ClassLoader.loadClass:526`，第 27 行），对该类的 Mixin 变换失败；`-- Head --` 段重复给出同一栈（第 100 行）。
  - `logs/debug.log` 第 22295 行明确了被加载并套用 Mixin 的类：`Mixing silence_jei.ItemStackListFactoryMixin from simulated.mixins.json into mezz.jei.library.plugins.vanilla.ingredients.ItemStackListFactory`（21:48:29.432，Render thread）。
- 完整 `Caused by` 链（唯一一层 Caused by）：
  - `Caused by: org.spongepowered.asm.mixin.injection.throwables.InjectionError: Critical injection failure: Callback method simulated$error(Lorg/apache/logging/log4j/Logger;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;Lcom/llamalad7/mixinextras/sugar/ref/LocalRef;)V in simulated.mixins.json:silence_jei.ItemStackListFactoryMixin from mod simulated failed injection check, (0/1) succeeded. Scanned 0 target(s). No refMap loaded.`（第 66 行；`logs/latest.log` 第 2346 行相同）
  - 其后是 MixinExtras 后注入链：`InjectionInfo.postInject:531` → `MixinExtrasLateInjectionInfo.latePostInject:57` → `InjectorWrapperImpl.doPostInject:88` → `SugarWrapperImpl.doPostInject:88` → `WrapperInjectionInfo.latePostInject:101` → `LateInjectionApplicatorExtension.postApply:43` → `Extensions.postApply:167` → `TargetClassContext.postApply:448` → `TargetClassContext.applyMixins:420` → `MixinProcessor.applyMixins:363`（第 67–76 行）。
  - 说明：回调参数表 `(Logger, String, Object, Object, Operation, LocalRef)` 表明这是用 MixinExtras `@WrapOperation` 包裹某处 `Logger.error(String, Object, Object)` 调用；但日志未打印该调用所在方法名，`Scanned 0 target(s)` 表示未匹配到注入点（详见第 7 节）。
- 出错模组：`simulated`（Create Simulated 1.3.0，模组列表第 301 行；`logs/latest.log` 第 287 行、第 2759 行；内嵌 jar 见 `logs/latest.log` 第 176 行：`dev.simulated_team.simulated.simulated-neoforge-1.21.1-1.3.0.jar`，`parent: create-aeronautics-bundled-1.21.1-1.3.0.jar`）。
- 出错类/方法：Mixin 配置 `simulated.mixins.json` 中的 `silence_jei.ItemStackListFactoryMixin`，回调方法 `simulated$error(...)`；目标类 `mezz.jei.library.plugins.vanilla.ingredients.ItemStackListFactory`（`logs/debug.log` 第 22295 行）。
- 运行状态：JVM uptime 57.557s，客户端 ticks 250 / 12.5s（第 121–124 行）；玩家 `LocalPlayer['JDK_SHINANO'/5]`，世界 `新的世界`，种子 `-8185116873571484129`（第 149、229 行）；单人集成服务器运行中（第 155、223–224 行）。模组列表中 `jei-rei-bridge` 在第 341 行、JEI 在第 343 行、REI 在第 379 行。

### 3.2 倒数第二次：21:47:23（`crash-reports/crash-2026-12-14_21.47.23-client.txt`）

- 时间与描述：21:47:23，`Unexpected error`（第 10–11 行）。
- 最顶层异常：`MixinTransformerError: An unexpected critical error was encountered`（第 13 行）。
- 触发点：`VanillaPlugin.registerIngredients(VanillaPlugin.java:195)`（第 28 行、`-- Head --` 第 100 行）；完整链与 3.1 逐帧一致。
- `Caused by`：`InjectionError: Critical injection failure: Callback method simulated$error(...) in simulated.mixins.json:silence_jei.ItemStackListFactoryMixin from mod simulated failed injection check, (0/1) succeeded. Scanned 0 target(s). No refMap loaded.`（第 66 行）。
- 运行状态：JVM uptime 82.190s、客户端 ticks 577 / 28.850s（第 121–124 行）；玩家 `LocalPlayer['JDK_SHINANO'/9]`（第 149 行），同一世界 `新的世界`、种子 `-8185116873571484129`（第 229 行）；模组列表同样含 `jeireibridge 0.1.0`（第 341 行）、`jei 19.76.1.484`（第 343 行）、`simulated 1.3.0`（第 301 行）、`roughlyenoughitems 16.0.799`（第 379 行）。
- 与 3.1 的差异：只有时间、会话时长/tick 数、玩家实体号（9 vs 5）、内存占用（本文件第 172 行 1770 MiB vs 21:48:36 报告第 172 行 2663 MiB）与崩溃 UUID（第 410 行）不同；异常、栈帧、mixin、目标类、失败计数完全相同。该次运行的 `latest.log` 已被轮转为 `.log.gz`（见 `logs/` 目录清单），本次只依据崩溃报告本身核对。

### 3.3 第一次：21:45:41（`crash-reports/crash-2026-12-14_21.45.41-client.txt`，旁证）

- 最顶层异常：`java.lang.NullPointerException: Cannot invoke "net.minecraft.client.player.LocalPlayer.getInventory()" because "this.minecraft.player" is null`（第 13 行）。
- 栈：`MultiPlayerGameMode.ensureHasSentCarriedItem(MultiPlayerGameMode.java:284)`（第 14 行）← `MultiPlayerGameMode.tick:270`（第 15 行）← `Minecraft.tick:1805`（第 16 行）← `runTick:1161`（第 17 行）。
- 现场：`All players: 0 total`（第 75 行），`Level time: 60829`（第 79 行），`Server Running: false`、`Player Count: 0 / 8`（第 149–150 行），世界种子 `2254093898240737563`（第 155 行），JVM uptime 49.280s（第 47 行）。这是另一局旧世界会话在**无玩家/退出集成服务器**状态下继续 tick `MultiPlayerGameMode` 的竞态 NPE，与后两次的 JEI Mixin 失败不是同一异常，也不是同一触发阶段；原因未进一步确认（见第 7 节）。
- 注意：该类（`MultiPlayerGameMode`）确实带 `simulated.mixins.json:quiet_use.MultiPlayerGameModeMixin from mod simulated`（第 14 行 `{...}` 元数据），但 NPE 消息指向原版 `ensureHasSentCarriedItem` 读取 `this.minecraft.player` 为空，日志已缺失，不能把这次归到 `simulated` 的 JEI 混合器上。

### 3.4 是否同一根因 / 是否与 jei-reibridge 有关

- 第 2、3 次：**同一根因**（同一 `simulated.mixins.json:silence_jei.ItemStackListFactoryMixin` 注入 `ItemStackListFactory` 失败，同一 JEI 启动阶段 `VanillaPlugin.registerIngredients`，同一 `(0/1) succeeded. Scanned 0 target(s)` 报错文本）。第 1 次不同根因。
- 是否与 `jei-reibridge` 有关：**不是 bridge 的代码缺陷**。证据：
  1. 两份崩溃栈及 `logs/latest.log` 的完整异常块（第 2279–2524 行）中没有任何 `me.shinano` / `jeireibridge` / `BridgeReiPlugin` 帧；唯一 `simulated` 的异常来自 Mixin 自身。
  2. `logs/debug.log` 第 9113–9117 行显示 bridge 的自身 Mixin（`jeireibridge.mixins.json:CategoryRegistryImplMixin` → `me.shedaniel.rei.impl.client.registry.category.CategoryRegistryImpl`；`DisplayRegistryImplMixin` → `me.shedaniel.rei.impl.client.registry.display.DisplayRegistryImpl`）在 21:47:47 全部成功应用（`does use it's CallbackInfo`）。
  3. bridge 作为 JEI 插件在崩溃前各阶段已成功运行：`logs/debug.log` 第 22192–22194 行 `Configuring JEI: jeireibridge:bridge` / `JEI GUI is being disabled by jeireibridge:bridge` / bridge 日志；第 22233 行 `Registering item subtypes: jeireibridge:bridge`；第 22272 行 `Registering fluid subtypes: jeireibridge:bridge`（对应 `logs/latest.log` 第 2271–2272、2274–2277 行）。
  4. 崩溃发生在 JEI 第一个内置插件 `jei:minecraft` 的 `registerIngredients`（`logs/debug.log` 第 22293–22295 行：`Registering ingredients...` → `jei:minecraft...` → 触发类加载 → mixin 失败），此时 bridge 插件尚未进入 `registerIngredients` 阶段。
  5. 因果边界：bridge 需要 JEI（`config/jei-rei-bridge.json`：`enabled=true, bridgeOnly=true`，第 1–4 行），JEI 被启用后才会加载 `ItemStackListFactory`、进而应用 `simulated` 的这个 JEI 兼容 Mixin；因此这是“启用 JEI 后暴露的 `simulated 1.3.0` ↔ `JEI 19.76.1.484` 不兼容”，不是 bridge 逻辑错误。即使把 bridge 换成 JEI 正常 GUI，只要 JEI 19.76.1.484 与 simulated 1.3.0 同在，同样会在该点崩溃（因为 GUI 禁用不跳过 ingredient 注册）。

## 4. 时间线（带日志文件与行号）

### 4.1 第 3 次运行（对应 `logs/latest.log`、`crash-2026-12-14_21.48.36`）

| 时间 | 阶段 | 关键日志/事件 | 出处 |
|---|---|---|---|
| 21:47:32 | 启动 | `ModLauncher running ... 1.21.1-NeoForge ... 21.1.248 ... 4.0.43` | latest.log L1 |
| 21:47:33 | 启动 | Mixin Subsystem `Version=0.8.7`；发现 `*jei-1.21.1-neoforge-19.76.1.484.jar`、`*jei-rei-bridge-0.1.0.jar`；`mezz_config` 记为 gamelibrary、`mezz_config_gui` 为 mod | latest.log L13, L23–L26 |
| 21:47:35 | 启动 | `Create Simulated 1.3.0 (simulated)`，jar 内嵌于 `create-aeronautics-bundled-1.21.1-1.3.0.jar` | latest.log L176, L287（版本列表） |
| 21:47:37 | Mixin 配置 | `simulated.refmap.json ... could not be read` | latest.log L419 |
| 21:47:38 | Mixin 配置 | 与 JEI 19.76 不兼容的非致命告警：`polymorph` 的 `jei.MixinPacketRecipeTransfer` 找不到 `mezz.jei.common.network.packets.PacketRecipeTransfer`；`maid_storage_manager` 的 `JeiGuiIconToggleButtonAccessor`/`JEIRecipeTransferHook` 找不到 `GuiIconToggleButton`/`RecipeTransferButton` | latest.log L531–L532, L560–L563 |
| 21:47:39 | Mixin 配置 | `Initializing MixinExtras ... version=0.5.3` | latest.log L570 |
| 21:47:45.507 | 模组加载 | `NeoForge mod loading, version 21.1.248, for MC 1.21.1` | latest.log L703 |
| 21:47:45.931 | 模组加载 | `JEI-REI Bridge initialized (dist=CLIENT, enabled=true, bridgeOnly=true)` | latest.log L727；`debug.log` L7977、L7980 |
| 21:47:47.146–150 | 模组加载 | bridge 自身 Mixin 成功应用到 REI `CategoryRegistryImpl`/`DisplayRegistryImpl` | debug.log L9113–L9117 |
| 21:47:47.341 / .489 | 模组加载 | REI 注册 `BridgeReiPlugin [jeireibridge]` 到 `REIPlugin` / `REIClientPlugin` | latest.log L825, L854；rei.log L200, L227 |
| 21:47:53.951 | 资源重载 | `Reloading ResourceManager: ...` | latest.log L945 |
| 21:48:17.342 | 配方同步前 | `Loaded 12816 recipes` | latest.log L1923 |
| 21:48:18.338 | 世界加载 | `Starting integrated minecraft server version 1.21.1` | latest.log L2020 |
| 21:48:19.197 / 19.736 | 世界加载 | `Preparing start region for dimension minecraft:overworld`；`Time elapsed: 524 ms` | latest.log L2034, L2038 |
| 21:48:20.779 | 世界加载 | `JDK_SHINANO[local:E:3ae771d8] logged in with entity id 5` | latest.log L2059 |
| 21:48:21.229–230 | REI 重载 | 桥接插件警告：`Forcing plugin BridgeReiPlugin ... to run on the main thread for reloadable-plugin/EntryTypeRegistryImpl/! This is extremely dangerous...` | latest.log L2197；rei.log L621 |
| 21:48:24.339 | REI 重载 | `Trying to start reload plugins of stage START but found 1 existing reload task(s)!` | latest.log L2227 |
| 21:48:29.363 | REI 重载 | `Took too long to terminate reload tasks (over 5 seconds)!` / `Failed to terminate reload tasks! Found 1 running tasks!` | latest.log L2228–L2230；rei.log L654–L658 |
| 21:48:29.418 | JEI 启动 | `Starting JEI...` | latest.log L2269 |
| 21:48:29.418–419 | JEI 启动 | `Configuring JEI...`；`JEI GUI is being disabled by jeireibridge:bridge`；bridge 确认日志 | latest.log L2270–L2273；debug.log L22192–L22194 |
| 21:48:29.418–429 | JEI 启动 | 配置/注册 item subtypes/fluid subtypes（含 `jeireibridge:bridge`）耗时日志 | latest.log L2274–L2277；debug.log L22233, L22272 |
| 21:48:29.431 | JEI 启动 | `Registering ingredients...`，首个插件 `jei:minecraft` | latest.log L2278；debug.log L22293–L22294 |
| 21:48:29.432 | **崩溃起点** | `Mixing silence_jei.ItemStackListFactoryMixin from simulated.mixins.json into mezz.jei.library.plugins.vanilla.ingredients.ItemStackListFactory` | debug.log L22295 |
| 21:48:29.434 | 崩溃 | `Exception caught during firing event: An unexpected critical error was encountered`；`MixinTransformerError`；`Caused by: ... InjectionError ... (0/1) succeeded. Scanned 0 target(s)` | latest.log L2279, L2293, L2346；debug.log L22296, L22310, L22363 |
| 21:48:30.128 | 收尾 | `Stopping server`（玩家/世界开始保存） | latest.log L2425–L2437 |
| 21:48:30–36 | 收尾 | REI 再次报 reload tasks 强制终止失败；21:48:36.022 `Stopping worker threads`；生成 21:48:36 崩溃报告 | latest.log L2457；rei.log L696–L699 |
| （崩溃报告） | 结束 | `Time: 2026-12-14 21:48:36`，JVM uptime 57.557s | crash-21.48.36 L10, L121 |

### 4.2 第 2 次运行（`crash-2026-12-14_21.47.23`）

- 仅能从崩溃报告取时间锚点：`Time: 21:47:23`（第 10 行）、JVM uptime 82.190s（第 121 行）→ 约为 21:46:01 启动；崩溃同栈（第 13、28、66 行）。对应 `latest.log` 已轮转为 gz，未逐行核对（未确认）。

### 4.3 第 1 次运行（`crash-2026-12-14_21.45.41`）

- `Time: 21:45:41`（第 10 行）、JVM uptime 49.280s（第 47 行）→ 约 21:44:52 启动；已在旧世界/退出过程中（`Level time: 60829`、`All players: 0 total`、`Server Running: false`，第 79、75、149 行）发生 NPE（第 13–15 行）。无对应文本日志可查。

## 5. 涉及的模组与不兼容点

| 模组 / 文件 | Mixin 配置 : 类 / 插件 | 目标类（及方法） | 现象与性质 | 证据 |
|---|---|---|---|---|
| `simulated` — Create Simulated 1.3.0，文件 `dev.simulated_team.simulated.simulated-neoforge-1.21.1-1.3.0.jar`，内嵌于 `create-aeronautics-bundled-1.21.1-1.3.0.jar` | `simulated.mixins.json` : `silence_jei.ItemStackListFactoryMixin`；回调 `simulated$error(Logger, String, Object, Object, Operation, LocalRef)V`（MixinExtras `@WrapOperation` 包裹某处 `Logger.error(String, Object, Object)`） | `mezz.jei.library.plugins.vanilla.ingredients.ItemStackListFactory`；**具体被注入方法名日志未给出（未确认）**；`Scanned 0 target(s)` 表示找不到注入点 | **致命**：`InjectionError` → `MixinTransformerError`，客户端崩溃；两次崩溃相同 | crash-21.48.36 L66；crash-21.47.23 L66；latest.log L2346；debug.log L22295, L22363；latest.log L176, L287, L2759 |
| `polymorph` — polymorph 1.1.0+1.21.1，文件 `polymorph-neoforge-1.1.0+1.21.1.jar` | `polymorph-compatibility.mixins.json` : `jei.MixinPacketRecipeTransfer` | `mezz.jei.common.network.packets.PacketRecipeTransfer`（类不存在：`ClassNotFoundException`） | 非致命：启动告警，对应功能静默失效 | latest.log L531–L532 |
| `maid_storage_manager` — maid storage manager 1.15.6，文件 `1.21.1-maid_storage_manager-1.15.6.jar` | `maid_storage_manager.mixins.json` : `JeiGuiIconToggleButtonAccessor`；`JEIRecipeTransferHook` | `mezz.jei.gui.elements.GuiIconToggleButton`；`mezz.jei.gui.recipes.RecipeTransferButton`（均为 `ClassNotFoundException`） | 非致命：启动告警，JEI 相关功能失效 | latest.log L560–L563 |
| `patchouli` — Patchouli 1.21.1-93-NEOFORGE（文件 `Patchouli-1.21.1-93-NEOFORGE.jar`） | 无 Mixin 失败；模块日志告警 | JEI keybindings 反射/查找失败 | 非致命：手册内 JEI 查询可能不可用 | latest.log L750 |
| `jei-reibridge` — 0.1.0，文件 `*jei-rei-bridge-0.1.0.jar` | `jeireibridge.mixins.json`：`CategoryRegistryImplMixin`、`DisplayRegistryImplMixin`（均作用于 REI，非 JEI）；`BridgeReiPlugin` 注册为 REIPlugin/REIClientPlugin | REI `CategoryRegistryImpl` / `DisplayRegistryImpl`；JEI 插件 `jeireibridge:bridge` | 自身无报错；但 **REI 侧有质量告警**：`Forcing plugin BridgeReiPlugin ... to run on the main thread for reloadable-plugin/EntryTypeRegistryImpl/! This is extremely dangerous`，随后 REI reload task 超时强杀 | debug.log L9113–L9117；latest.log L2197, L2227–L2230, L2268；rei.log L621, L654–L699 |

补充：
- `logs/debug.log` 中 `simulated` 其余 Mixin（如 `quiet_use.MultiPlayerGameModeMixin`、`spring_item_bounce.EntityMixin` 等）均正常应用，仅 `silence_jei.ItemStackListFactoryMixin` 失败；失败仅因 JEI 19.76.1.484 中 `ItemStackListFactory` 的结构/日志调用与 simulated 1.3.0 编译期假设不一致。
- `polymorph`、`maid_storage_manager` 三个目标类同时缺失（加上 `ItemStackListFactory` 内部调用点变化）共同指向 JEI 19.76.1.484 是一次较大的内部重构/迁移（含新配套 `mezz_config` 0.7.3 / `mezz_config_gui` 0.7.1），旧版 JEI 兼容 Mixin 普遍失配。
- `config/jei-rei-bridge.json` 只有 `{"enabled": true, "bridgeOnly": true}`（第 1–4 行），无会导致 Mixin 崩溃的配置项。

## 6. 修复建议（编号、可执行、含版本号）

1. **首选（最小改动、先恢复可启动）：处理 Create Aeronautics 捆绑包中的 Simulated 1.3.0。**
   - 更新 `create-aeronautics-bundled-1.21.1-1.3.0.jar`（或其内的 `simulated-neoforge-1.21.1-1.3.0.jar`）到作者已适配 JEI 19.76.x 的版本；若暂时不需要 Create Aeronautics，把 `mods/create-aeronautics-bundled-1.21.1-1.3.0.jar` 移出 `mods/`（会一并移除 `aeronautics`/`offroad`/`simulated`，注意确认其他整合包内容不依赖它们）。
   - 约束：`simulated` 必须 > 1.3.0（具体兼容 JEI 19.76.1.484 的版本号日志未给出，**未确认**，需向 Create Aeronautics/Simulated 发布渠道确认）；不要试图靠 JEI 配置或 bridge 配置关闭——`jei-rei-bridge` 的 `bridgeOnly` 只禁用 JEI GUI，JEI 仍会在 `registerIngredients` 阶段加载 `ItemStackListFactory`，崩溃必然复现。
2. **备选（若必须保留 Simulated 1.3.0）：将 JEI 从 19.76.1.484 降到 Simulated 1.3.0 所适配的旧 19.x 版本。**
   - 具体可用版本日志无法确认（**未确认**）；验收硬标准（装完先静态检查 jar）：
     - jar 内存在 `mezz/jei/gui/elements/GuiIconToggleButton.class`、`mezz/jei/gui/recipes/RecipeTransferButton.class`、`mezz/jei/common/network/packets/PacketRecipeTransfer.class`（当前 19.76.1.484 全部缺失，见 latest.log L531–L563）；
     - `ItemStackListFactory` 中仍包含 `Logger.error(String,Object,Object)` 调用点（即 simulated 回调签名的注入目标）。
   - 同时按旧版 JEI 的 `mods.toml` 依赖要求配套 `mezz_config` 版本；`mezz_config_gui 0.7.1` 是 19.76 配套的新库，如旧版 JEI 不依赖可移出（**未确认**是否旧版 JEI 需要它）。
3. **若既要 JEI 19.76.1.484 又要 Create Aeronautics：** 等/请求 Simulated 作者提供修复版 Mixin（把 `silence_jei.ItemStackListFactoryMixin` 的 `@WrapOperation` 改为匹配 19.76 的新 `ItemStackListFactory`，或让该客户端 Mixin 在失配时非致命）。不建议手工改 jar 内 `simulated.mixins.json`（每次更新会被覆盖、且属于二进制改动）；若临时这样改，只能作为验证性实验，验证后应换回官方修复版本。
4. **一并更新/降级其它对 JEI 19.76 失配的非致命模组（避免功能缺失）：**
   - `polymorph`：当前 `1.1.0+1.21.1` 的 `jei.MixinPacketRecipeTransfer` 目标类消失（L531–L532）；更新到支持 JEI 19.76 的版本，或若该功能不需要可保留（不崩溃）。
   - `maid_storage_manager`：当前 `1.15.6` 两个 JEI Mixin 目标类消失（L560–L563）；同样更新到适配版本。
   - `patchouli` 1.21.1-93-NEOFORGE 的 JEI keybindings 告警（L750）为低优先级。
5. **bridge 侧后续修复（非本次崩溃阻断项）：** 优化 `BridgeReiPlugin` 在 REI `reloadable-plugin/EntryTypeRegistryImpl/` 阶段的注册方式，避免触发 `Forcing plugin ... to run on the main thread`（latest.log L2197；rei.log L621）与后续 REI reload task 超时强杀（latest.log L2227–L2230；rei.log L654–L699）。这属于 REI 重载稳定性/性能问题，与 21:48:36 的 `MixinTransformerError` 无关。
6. **第 1 次 21:45:41 的 NPE：** 不建议为此改代码；它发生在 0 玩家/退出世界时 `MultiPlayerGameMode.tick` 读到 `minecraft.player == null`（crash-21.45.41 L13–L15、L75、L149–L150）。若修好第 1 条后仍复现，再收集该次退出过程的完整日志单独排查（是否与某模组在 `MultiPlayerGameMode` 的 Mixin 有关**未确认**）。

### 修复后的验证方法

1. 启动前静态核对（可选，降级 JEI 时必做）：
   `unzip -l mods/*jei-1.21.1-neoforge-*.jar | grep -E 'mezz/jei/(gui/elements/GuiIconToggleButton|gui/recipes/RecipeTransferButton|common/network/packets/PacketRecipeTransfer)\.class'`，三条均应命中。
2. 启动并进入世界后检查日志：
   - `grep -nE "MixinTransformerError|InjectionError|silence_jei|Critical injection failure" logs/latest.log logs/debug.log` → 应无输出。
   - `grep -n "Mixing silence_jei.ItemStackListFactoryMixin" logs/debug.log` → 换掉 simulated 后应不再出现；若仍出现且无 InjectionError，说明改用了非致命版本。
   - `grep -nE "@Mixin target mezz\.jei|Error loading class: mezz/jei" logs/latest.log` → 降级 JEI 后应无 JEI 相关 `was not found`；若用 JEI 19.76 + 仅更新 simulated，则这 4 条 polymorph/maid 告警仍存在（可接受但功能缺失）。
   - `grep -nE "Starting JEI|Registering ingredients|Registering ingredients took|JEI GUI is being disabled|Registered plugin provider BridgeReiPlugin" logs/latest.log` → 应看到 JEI 从 `Starting JEI...` 顺利越过 `Registering ingredients...` 进入后续启动日志；bridge 的 GUI 禁用提示与 REI 插件注册仍应出现。
3. 游戏内：进入 `/新的世界` 后等待 REI 配方浏览器加载完成，确认无崩溃、REI 能显示 JEI 插件提供的配方（bridge 生效），退出世界再进入一次确认不复现第 1 次的退出 NPE。
4. 观察 5–10 分钟并确认未生成新的 `crash-reports/crash-*.txt`。

## 7. 未能确认的问题

1. **Simulated 1.3.0 对应的兼容 JEI 精确版本号**：现有日志只证明 JEI 19.76.1.484 不兼容，没有可供核对的旧版 JEI jar 或版本清单；需查模组发布页/模组 `mods.toml` 声明（当前环境无法联网检索）。
2. **`silence_jei.ItemStackListFactoryMixin` 注入的具体目标方法名**：日志只打印了回调方法签名 `simulated$error(Logger, String, Object, Object, Operation, LocalRef)V` 与 `Scanned 0 target(s)`（crash-21.48.36 L66、debug.log L22363），未打印 `@WrapOperation` 所在方法；推测目标为 `ItemStackListFactory` 内某处 `Logger.error(String, Object, Object)` 调用，但方法名未确认。
3. **第 2 次（21:47:23）运行的逐行时间线**：对应 `latest.log` 已被轮转为 `logs/2026-12-14-*.log.gz`，本次只允许读纯文本，未解压核对。
4. **第 1 次（21:45:41）NPE 的准确触发场景及是否受 `simulated.mixins.json:quiet_use.MultiPlayerGameModeMixin` 影响**：该 run 的日志不可读；崩溃报告只显示“0 玩家、Server Running: false、旧世界种子”，只能判断为退出/无玩家时的 tick 竞态，根因未确认。
5. **`mezz_config` 0.7.3 / `mezz_config_gui` 0.7.1 与 JEI 19.76.1.484 的依赖关系**：`logs/latest.log` L25–L26 只显示 `mezz_config` 作为 gamelibrary、`mezz_config_gui` 作为 mod 被加载，未读取 JEI 的 `mods.toml`，无法确认降级 JEI 时应配哪一版 `mezz_config`。
6. **bridge 的 REI 主线程警告与 REI reload task 超时的直接因果**：时间线吻合（21:48:21 警告 → 21:48:24/29 重载任务超时），但缺少带 bridge 方法帧的栈证据，只能列为待优化项，未确认是唯一原因。
