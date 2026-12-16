# Rock and Stone —— 模组现状总览

> 用途：把至今为止所有已实现的内容汇总成一份可对照修改的清单。
> 权威设计文档仍是 `docs/swarm-design.md`（虫潮）与本文件（全模组）。
> 运行环境：Minecraft 1.20.1 / Forge 47.x（开发 47.4.10，测试实例 47.4.29）/ Java 17。
> 语言约定：代码、注释、`mods.toml` 全英文；`en_us.json` 英文、`zh_cn.json` 中文。

---

## 1. 模组概况

| 项 | 值 |
|---|---|
| mod id / 包名 | `rockandstone` / `com.rockandstone` |
| 版本 | 0.1.0 |
| 主类 | `RockAndStoneMod`（无参构造，`FMLJavaModLoadingContext` 取 mod 总线） |
| 构建 | `gradlew build` → `build/libs/rockandstone-0.1.0.jar` |
| 测试实例安装路径 | `C:\Reconstruct Element\mod test\.minecraft\versions\ras\mods\rockandstone-0.1.0.jar` |

主类做的事：注册 `common` 配置、`SwarmNetwork` 频道、`ModEntities`（实体 + 刷怪蛋），
并把 `SpiderTraitHandler`、`SpiderCollisionHandler`、`NaturalSpawnHandler`、
`GuardSpiderArmorHandler`、`SwarmManager`、`DeepRockCommand` 挂到 Forge 事件总线。

---

## 2. 代码结构

```
com.rockandstone
├─ RockAndStoneMod            主类
├─ config/RockAndStoneConfig  common 配置（全部键见 §4.5）
├─ registry/ModEntities       实体类型 + 护卫蜘蛛刷怪蛋 + 属性 + 创造页
├─ network/SwarmNetwork       频道 rockandstone:swarm
│   └─ SwarmMessagePacket     服务端 → 客户端（语言键 + 持续 tick）
├─ client/
│   ├─ ClientSwarmMessages    ActionBar 打字机
│   ├─ SwarmRenderers         替换原版蜘蛛渲染器 + 注册护卫图层/渲染器
│   ├─ SwarmSpiderModel       抬前腿动画
│   ├─ SwarmSpiderRenderer / SwarmCaveSpiderRenderer
│   ├─ SpiderCeilingRenderHandler  贴墙/贴顶的姿态倾斜
│   ├─ GuardSpiderModel / GuardSpiderRenderer / GuardSpiderEyesLayer
├─ entity/
│   ├─ SpiderChargeGoal       冲锋/贴面移动/岩浆恐惧/天花板路线
│   ├─ SpiderIdleGripGoal     无仇恨时的贴面待机
│   ├─ SwarmSenseGoal         按 FOLLOW_RANGE 隔墙索敌（64 / 128 格）
│   ├─ SpiderFacing           朝向唯一来源
│   ├─ SurfaceProbe           方块表面探测工具
│   ├─ GuardSpider            护卫蜘蛛实体
│   ├─ GuardSpiderPart        11 个部位盒 + 护甲类型
│   └─ GuardSpiderHitbox      射线 → 部位（含贴壁倾斜）
├─ event/
│   ├─ SpiderTraitHandler     原版蜘蛛通用强化注入
│   ├─ SpiderCollisionHandler 蜘蛛之间不互相推挤（同队 NEVER）
│   ├─ NaturalSpawnHandler    Y<40 自然蜘蛛片 + 虫潮期间禁止自然刷怪
│   ├─ GuardSpiderArmorHandler 护卫蜘蛛护甲结算
│   └─ EliteSpiderTrait       随机生成的蜘蛛 25% 成为精英（永久药水效果）
├─ swarm/
│   ├─ SwarmManager           触发/计时/锚点/波次状态机
│   ├─ SwarmSpawner           分片生成、落点校验、粒子预警
│   └─ SwarmBroadcast         播报语言键
└─ command/DeepRockCommand    /ras wave start|end|status
```

---

## 3. 蜘蛛通用改造（原版 `minecraft:spider` + `minecraft:cave_spider` 永久生效）

| 项 | 规则 | 代码位置 |
|---|---|---|
| 冲锋 AI | 距离 > 8 格进入冲锋，贴着方块表面爬行；1.5 格/秒吸附 | `SpiderChargeGoal` |
| 冲锋速度 | `MOVEMENT_SPEED 0.3 × 1.8 ≈ 10.8 格/秒`（疾跑跳的 1.5 倍） | `SpiderTraitHandler.CHARGE_SPEED_MODIFIER` |
| 距敌 8 格外 | 冲锋速度 `0.3 × 1.8 ≈ 10.8 格/秒` |
| 距敌 8 格内 | **同一套贴面移动**，速度 = 玩家走路速度（4.317）× 1.25 ≈ **5.4 格/秒**（护卫 × 0.75 ≈ 4.0）；攻击由这套 AI 自己执行（2 格内，20 tick 冷却） |
| 冲锋速度 | `0.3 × 1.25 ≈ 7.5 格/秒`（略快于玩家疾跑跳跃 ~7.1） |
| 仇恨范围 | **非虫潮 64 格**，虫潮成员（带 `rockandstone_swarm` 标签）128 格；虫潮结束时幸存者摘掉标签并降回 64 | `SpiderTraitHandler.applyAggroRange` |
| 隔墙索敌 | priority 0 的 `NearestAttackableTargetGoal(Player, mustSee=false)`，不受光照/昼夜影响 | `SwarmSenseGoal` |
| 摔落免疫 | 取消 `LivingFallEvent` | `SpiderTraitHandler` |
| 击退免疫 | 取消 `LivingKnockBackEvent` | 同上 |
| 火/岩浆 | 受伤 → `forceEscape()` 逃离 60 tick；火/岩浆有 4 格「恐惧场」，绕不开时直接冲锋 20 tick | `SpiderChargeGoal` |
| 天花板 | 目标在下方且卡住时找 4 格内的天花板边沿，爬边沿下爬（不再直落） | `SpiderChargeGoal` |
| 朝向 | 移动速度 > 0.15 格/tick 时朝移动方向，静止时朝目标 | `SpiderFacing` |
| 跳跃 | 普通蜘蛛移除 `LeapAtTargetGoal`；洞穴蜘蛛保留 | `SpiderTraitHandler` |
| 护甲 | 普通蜘蛛 `ARMOR 1.0`；洞穴蜘蛛不加 | `SpiderTraitHandler.SPIDER_ARMOR` |
| 节肢类型 | 原版蜘蛛、洞穴蜘蛛、护卫与刀锋均为 `MobType.ARTHROPOD`，节肢杀手附魔正常生效 | 模组蜘蛛继承 `Spider#getMobType()` |
| 中毒免疫 | 所有原版及本模组蜘蛛都不能受到中毒效果；Forge 效果事件统一拒绝，避免其他模组重新允许中毒 | `SpiderTraitHandler.onMobEffectApplicable` |
| 互推 | 所有蜘蛛加入计分板队伍 `rockandstone_spiders`，碰撞规则 `NEVER` | `SpiderCollisionHandler` |
| 渲染 | 模型贴到所踩方块面（连续 3 tick 稳定才倾斜；脚下有方块不倾斜） | `SpiderCeilingRenderHandler` |
| 抬前腿 | 4 格内有敌对目标且目标不在上方时抬起前腿，攻击时下压；创造/旁观玩家不触发 | `SwarmSpiderModel` |
| 精英蜘蛛 | **随机生成**的蜘蛛（原版/洞穴/护卫/刀锋，含自然片与虫潮）有 **25%** 成为精英，永久携带 1 个药水效果。6 种效果各占**权重 1**：迅捷、抗性、力量、生命恢复、伤害吸收（各 I~III，同级平分 → 每级 1/18）、隐身（1/6）。效果无粒子（隐形精英真的看不见），Jade 面板会列出全部生效效果 | `event/EliteSpiderTrait` + `SwarmSpawner.spawnCreature` |
| 虫潮音乐 | 首波前 3 秒起播 `rockandstone:swarm.music`（`run.ogg`，148.5 秒，走客户端 `TickableSoundInstance`）；播完停 5 秒后重播；最后一波存活 < 25% 或结束播报后 20 秒停止；停止时 **5 秒淡出**（`SwarmMusicPacket` 两种动作：START / FADE_OUT） | `swarm/SwarmMusic` + `client/SwarmMusicSound` |

---

## 4. 虫潮系统

### 4.1 触发条件

| 条件 | 值 |
|---|---|
| 维度 | 仅主世界（`onlyOverworld`） |
| Y | ≤ 40 视为地下（`maxY`） |
| 遮挡 | 头顶必须有方块（`requireRoof`） |
| 玩家 | 排除创造 / 旁观（`excludeCreativeAndSpectator`） |
| 全局唯一 | 同一时间只能有一场虫潮 |
| 每日限次 | 每游戏日 1 次（`oneSwarmPerGameDay`） |
| 冷却 | 上一场「最后一波」播报起 600 秒（`cooldownSeconds`） |

### 4.2 计时与概率

- 地下累计 180 秒（`minUndergroundSeconds`）后开始判定；首次判定再等 60 秒（`firstJudgeDelaySeconds`）。
- 之后每 60 秒（`judgeIntervalSeconds`）判定一次；状态扫描每 10 秒（`scanIntervalSeconds`）。
- 概率 `y = 1.25 ^ x`（`base`），y ≥ 100 必触发。x 为全局共享的判定次数。
- 锚点：最先满足条件的玩家；传送 → 跟随；下线 / 换维度 → 120 格内找继任者，找不到则取消。

### 4.3 权重与分片

| 项 | 值（默认） |
|---|---|
| 每波预算 | 8 ~ 12（`weightBudgetMin/Max`） |
| 蜘蛛 / 洞穴蜘蛛 / 护卫蜘蛛 / 刀锋蜘蛛 | 1.0 / 0.5 / 1.5 / 1.5（权重只消耗预算，四型等概率各 1/4） |
| 玩家加成 | `×(1 + 0.25 × (N-1))`，封顶 1.75 |
| 同屏上限 | 64（`sameScreenCap`） |
| 分片数 | `min(随机 2~4, floor(W/4))`，片间 ≥ 8 格，片内以中心 ±3 格散布（`patchSpreadBlocks=6`）；huge 只增加**单片内的数量**，分片数不变 |
| 每片最低权重 | 4 |
| 生成窗口 | 10 秒内出完（`spawnWindowSeconds`） |
| 距离 | 4 ~ 128 格；**正态分布**，均值 40、σ 24，峰值落在 32~48 格 |
| 预警粒子 | 生成前 2 秒，黑/灰/混合 dust，每批 30 颗、尺寸 1.3 |

**虫潮生成点校验（`SwarmSpawner.spawnPositionAt`）**

1. 必须附着方块，地面 / 天花板各 1/2 概率：
   - 地面：脚下方块 `isFaceSturdy(UP)`，碰撞箱底面贴方块顶；
   - 天花板：上方方块 `isFaceSturdy(DOWN)`，碰撞箱顶面贴天花板底面（蜘蛛 0.9 高 → y+0.1），由 `SpiderIdleGripGoal` 关重力贴住；
   - 首选支撑找不到时自动尝试另一种；
2. 该单位自身碰撞箱（`type.getDimensions()`）在 XYZ 三轴无碰撞：
   - 蜘蛛 1.4×0.9 → 需要 2 格宽通道；
   - 洞穴蜘蛛 0.7×0.5 → 一格通道即可。

### 4.3.1 自然生成片

- 普通、洞穴、护卫、刀锋四类蜘蛛都可通过自然混合片生成，实际脚底位置硬性要求 **Y < 40**，Y ≥ 40 的原版自然生成直接拒绝。
- 一次原版自然刷怪组只转换成**一片**，以触发个体为中心 ±3 格散布；组内其余原版个体取消，不会一组变多片。
- 类型池与虫潮相同，四型等概率；每片成功调度的总权重随机为 **4 / 5 / 6 / 7 / 8**。附近空间凑不到最低权重 4 时整片取消。
- 每个体首选附着面按**天花板 : 地面 = 2 : 1**抽取，首选面找不到合法点时仍尝试另一面；现有虫潮保持 1:1，不受此规则影响。
- 沿用虫潮的 10 秒生成窗口、生成前 2 秒黑/灰/混合 dust 预警和 25% 精英判定；自然成员**不带虫潮标签**，仇恨范围保持 64 格。
- 自然落点还需满足非和平、黑暗、世界边界、无液体、无碰撞及坚固支撑等条件；地面走原版地面刷怪规则，天花板使用坚固顶面支撑。实际出现前会再次检查，条件失效则取消该个体。

### 4.4 波次

| 项 | 值 |
|---|---|
| 波数 | 3 ~ 5（`wavesMin/Max`） |
| 波间隔 | 20 秒（`waveIntervalSeconds`），从上一波生成完成起算 |
| 加速 | 本波存活 < 25% 时，间隔缩为 25%（5 秒） |
| 强制结束 | 最后一波开始后 180 秒（`finalWaveTimeoutSeconds`） |
| 个体存续 | 虫潮蜘蛛不设 persistent，事件结束后可自然消失 |

### 4.5 播报与命令

- ActionBar 逐字打字机，服务端只发语言键，客户端按自己语言渲染（`en_us` / `zh_cn`）。
- 语言键：`rockandstone.swarm.warning1/2/3`、`rockandstone.swarm.final`。
- 命令：`/ras wave start`、`/ras wave start with huge 1|2`、`/ras wave end`、`/ras wave status`，
  权限等级 `permissionLevel`（默认 2）。
- `huge 1` → 每波权重预算 ×1.5、同屏上限 80；`huge 2` → ×2.0、上限 96（封顶 96）。
  乘数作用在**权重预算**上而非只数；自然虫潮永远按 100% 预算与配置上限运行。

### 4.6 配置项（common，键名 = 代码默认值）

```
[general] enabled=true onlyOverworld=true maxY=40 requireRoof=true excludeCreativeAndSpectator=true
[timing]  minUndergroundSeconds=180 firstJudgeDelaySeconds=60 judgeIntervalSeconds=60 scanIntervalSeconds=10
[probability] base=1.25 oneSwarmPerGameDay=true cooldownSeconds=600
[spawn]   weightBudgetMin=8.0 weightBudgetMax=12.0 spiderWeight=1.0 caveSpiderWeight=0.5
          guardSpiderWeight=1.5
          bladeSpiderWeight=1.5
          patchesMin=2 patchesMax=4 patchSpreadBlocks=6 patchMinDistance=8 minWeightPerPatch=4.0
          spawnWindowSeconds=10 minDistanceFromPlayer=4 maxDistanceFromPlayer=128
          playerBonusPerExtra=0.25 playerBonusCap=1.75 sameScreenCap=64 particleLeadSeconds=2
[waves]   wavesMin=3 wavesMax=5 waveIntervalSeconds=20 waveClearThresholdPercent=25
          waveIntervalShortenPercent=25 finalWaveTimeoutSeconds=180
[commands] permissionLevel=2
```

---

## 5. 护卫蜘蛛（Guard Spider）

### 5.1 基本

| 项 | 值 |
|---|---|
| 注册 id | `rockandstone:guard_spider` |
| 生命 / 护甲 | 40 / 2.5（`GuardSpider.BASE_ARMOR`） |
| 攻击力 | 简单 / 普通 / 困难 = **2 / 2 / 3**，与原版蜘蛛同步 |
| 移速 | `0.225` = `BASE_SPEED 0.3 × SPEED_FACTOR 0.75`；冲锋与近身移动都乘在这个属性上，所以自动同比例变慢（冲锋 ≈5.6 格/秒，8 格内 ≈4.0 格/秒） |
| 移动速度 | 0.3（与普通蜘蛛相同） |
| 碰撞箱 | 1.4 × 0.9（底盘照抄原版） |
| 刷怪蛋 | `rockandstone:guard_spider_spawn_egg`，创造页「刷怪蛋」 |
| 掉落 | 线 2~6（抢夺 +0~2）、蜘蛛眼 0~2（抢夺 +0~1） |
| 生成 | 刷怪蛋 + 虫潮 + Y<40 自然混合片（权重 1.5，四型等概率） |
| 特殊技能 · 护脸 | **有仇恨目标时**受到伤害才触发；创造/旁观玩家造成的伤害既不会触发，也不会被盾牌格挡。前腿常驻「倒 V」形并整体前摆（不会缩在身体后方）：一小截上翘胫节 + 一条垂下的大护甲；触发后整条倒 V 立直——胫节竖直向上、护甲段竖直向下，像刀锋十字线的长白线一样垂直挡在头前（左腿在左前、右腿在右前）；持续 **5 秒**，**结束后**才开始计 **5 秒**冷却；期间**移速减半、不进入冲锋**，贴近目标仍正常攻击（含挥击动画）。护脸期间命中头部的伤害全部转移到该侧前腿，按前腿护甲规则结算（左/右由命中来向决定） |

### 5.2 护甲规则

| 部位 | 减伤 | 破坏条件 | 护甲损失 |
|---|---|---|---|
| 头 | 无 | 不可破（原版蜘蛛头，无甲片） | 0 |
| 胸（body0）/ 腹（body1）外壳 | −50% | 一击即碎 | 各 −1 |
| 两条前腿 | −50% | 护甲血量 8 点（按减伤后受到的伤害累计，≈原始 16 点） | 各 −0.5 |
| 其余六条腿 | −50% | 一击即碎 | 各 −0.5 |

- 两条前腿是**血量护甲池**：护套还有血量时本体完全不受伤，一次命中的减伤后伤害先扣护套，超出部分才溢出到本体。
  例：20 点伤害 → 减伤后 10 点 → 扣 8 点护套 → 本体只受 2 点。
- 命中已碎甲部位：伤害恢复正常（含 100% 本体）。
- 爆炸：范围内所有盒一次判定，全部甲片一起碎，减伤只算一次。
- 甲碎后不恢复；护甲属性下限 0；读档按已碎部位重算。
- 碎甲表现：该甲片隐藏、露出肉体贴图，并抛几丁质 + 肉体粉尘。

### 5.3 命中判定

- 单实体 + 11 个模型空间 AABB（头/胸/腹/2 前腿/6 腿），**不建 PartEntity**。
- 近战与弹射物：攻击射线经「偏航 + 贴壁倾斜」矩阵变换进模型空间后做 ray-AABB，取最近盒；
  射线从盒间穿过时退化为「盒心离射线最近」。
- 无方向伤害（火、毒等）不判部位、不破甲。

### 5.4 模型与贴图

- 继承 `SwarmSpiderModel`（保留抬前腿动画）。
- 新增：胸/腹各一层加厚外壳（各方向 +1 单位）、两条前腿宽面盾形护板（橄榄绿金属质感，完全包住腿的肉体并延伸到肩端，末端带宽窄渐变的尖端）、<br>  其余六腿各一片棕色薄甲片（3×3 截面）。
- 贴图 `assets/rockandstone/textures/entity/guard_spider.png`（128×128，肉体 + 几丁质两套配色）。
- 眼睛独立发光层 `guard_spider_eyes.png`（同样 128×128）。

---

## 5A. 刀锋蜘蛛（Blade Spider）

参考：DRG 刀锋异虫（`2026-12-16 15-34-01.mp4` 全身、`15-34-51.mp4` 屁股）。
腹部顶面为白色十字，毛刺沿腹部至胸部的纵线排列；腹部后端覆白，六条普通腿无白色与绒毛，两条前腿是蓝灰色长刀。

### 5A.1 基本

| 项 | 值 |
|---|---|
| 生命 | **22**（蜘蛛 16 × 1.4 = 22.4，向下取整） |
| 护甲 | **1.4**（蜘蛛 1.0 × 1.4） |
| 攻击力 | 简单 / 普通 / 困难 = **5 / 5 / 7.5**，严格为原版蜘蛛的 2.5 倍；简单难度补偿原版减伤公式 |
| 移速 | `0.375` = `BASE_SPEED 0.3 × SPEED_FACTOR 1.25`，冲锋/近身自动同比例（冲锋 ≈9.4、近身 ≈6.7 格/秒） |
| 生成 | 刷怪蛋 + 虫潮 + Y<40 自然混合片（`bladeSpiderWeight` 默认 **1.5**） |
| 特殊技能 | 每次成功命中给目标附加**缓慢 III，持续 5 秒**（`doHurtTarget`，命中才生效） |
| 代码 | `entity/BladeSpider.java`（**继承 `GuardSpider`**，复用部位盒/护甲掩码/命中判定） |

### 5A.2 护甲规则

| 部位 | 减伤 | 破坏 | 护甲损失 | 绒毛 |
|---|---|---|---|---|
| 头 / 底盘 | 无 | 不可破 | 0 | 无毛 |
| 胸（`BODY`） | −50% | 一击 | −1 | 破甲后消失 |
| 屁股（`ABDOMEN`） | −50% | 一击 | −1 | 破甲后消失 |
| 其余六腿 | −50% | 一击 | 各 −0.5 | 破甲后露出黄色肉体，无白色、无毛 |
| **两条前腿（刀）** | **−50%，永久** | **不可破坏**（爆炸也不行） | 0 | **永不消失** |

- 实现方式：`BladeSpider.breakArmor()` 对 `isFrontLeg()` 直接 return；
  `usesFrontLegArmorPool()` 覆写为 `false`，刀没有护甲血量池，减伤后伤害恒定为 50% 并直接打到本体；
  `baseArmor()` 覆写为 1.4，读档重算护甲不会错用护卫的 2.5。
- 减伤判定、爆炸判定、碎片粒子完全复用 `GuardSpiderArmorHandler`（`instanceof GuardSpider` 命中子类）。

### 5A.3 模型与贴图

- `client/BladeSpiderModel extends GuardSpiderModel`：骨架相同，**甲片子部件沿用 `shell` / `armor` 命名**，
  所以父类的「破甲隐藏」逻辑直接作用于绒毛，不用重写 `setupAnim`。
- 腹部顶面为白色十字：较长的是纵向 Z 臂，从腹部后端延伸至胸部，毛刺仅沿这条纵线排列（腹部 3 根、胸部 2 根）；
  较短的横向 X 臂在顶面之外继续包到左右两侧面，向下延伸到腹部侧面中下部即止，**不到底盘**。
- 腹部正对后方的端面全白，顶面其余区域与两侧不再整体涂白；六条普通腿无白色或绒毛，
  薄甲片打碎后显示黄色肉体（`flesh` 子部件，破甲前隐藏），基础甲机制不变。
- 胸与腹部底层均为与护卫蜘蛛相同的完整黄色肉体；完整深棕外壳在未破甲时遮住肉体，破甲后与白色绒毛一起隐藏。
- 前腿 = 12 单位蓝灰刀身 + 3 单位刀尖，外加永久保留的白色腿毛；抬前腿动画保留。
- 贴图 `blade_spider.png`（128×128：深棕几丁质 / 黄色肉体 / 白毛 / 蓝灰刀），
  发光眼 `blade_spider_eyes.png`；由临时 PowerShell 脚本程序化生成（System.Drawing 逐像素噪声）。

---

## 6. 资源清单

```
src/main/resources
├─ _orig/mods.toml, _orig/pack.mcmeta        构建时渲染 UTF-8 模板
├─ assets/rockandstone/lang/{en_us,zh_cn}.json
├─ assets/rockandstone/models/item/guard_spider_spawn_egg.json
├─ assets/rockandstone/textures/entity/guard_spider.png
├─ assets/rockandstone/textures/entity/guard_spider_eyes.png
└─ data/rockandstone/loot_tables/entities/guard_spider.json
```

语言键：`entity.rockandstone.guard_spider`、`item.rockandstone.guard_spider_spawn_egg`，
以及 4 条虫潮播报键。

---

## 7. 细节修改速查（想改哪里 → 改哪个文件）

| 想调的东西 | 位置 |
|---|---|
| 虫潮触发概率 / 时长 / 冷却 | `config/RockAndStoneConfig.java`（`[timing]` `[probability]`） |
| 每波数量、权重、分片、距离 | 同上（`[spawn]` `[waves]`） |
| 自然片 Y 限制、4~8 权重、顶/地 2:1 | `event/NaturalSpawnHandler.java` + `swarm/SwarmSpawner.startNaturalPatch()` |
| 冲锋速度、仇恨范围、普通蜘蛛护甲 | `event/SpiderTraitHandler.java` 顶部常量 |
| 贴面吸附、绕障、岩浆恐惧、天花板路线 | `entity/SpiderChargeGoal.java` 顶部常量 |
| 抬前腿距离 / 平滑速度 | `client/SwarmSpiderModel.java` 常量 |
| 贴墙渲染倾斜的稳定性 | `client/SpiderCeilingRenderHandler.java`（`CONTACT_STABLE_TICKS`） |
| 护卫蜘蛛血量 / 护甲 / 攻击 / 移速 / 减伤 / 前腿护甲血量 | `entity/GuardSpider.java`（`createAttributes`、`VANILLA_ATTACK_DAMAGE`、`BASE_SPEED`、`SPEED_FACTOR`、`ARMOR_DAMAGE_MULTIPLIER`、`FRONT_LEG_ARMOR_HEALTH`） |
| 各部位护甲损失 | `entity/GuardSpiderPart.Armor` 的构造参数 |
| 部位盒范围 / 命中容差 | `entity/GuardSpiderPart.java` / `GuardSpiderHitbox.PICK_INFLATE` |
| 甲片几何、UV、贴图 | `client/GuardSpiderModel.createBodyLayer()` + 两张 png |
| 护卫蜘蛛进虫潮的权重 / 类型概率 | `swarm/SwarmSpawner.startWave()` 的类型列表 + `[spawn] guardSpiderWeight` |
| 刀锋蜘蛛数值（血/甲/攻击/速/权重） | `entity/BladeSpider.java` + `[spawn] bladeSpiderWeight` |
| 刀锋绒毛/刀的造型 | `client/BladeSpiderModel.java`（毛刺在 `spike()`，刀在 `blade()`） |
| 精英概率 / 精英效果池 | `event/EliteSpiderTrait.java` 的 `ELITE_CHANCE` 与 `EFFECTS` |
| 播种距离分布 | `swarm/SwarmSpawner.java` 的 `SPAWN_DISTANCE_PEAK` / `SPAWN_DISTANCE_SPREAD` |
| 播报台词 | `lang/*.json` |

---

## 8. 已知取舍 / 待办

1. 虫潮四种单位等概率（各 1/4），权重只用来消耗预算；若想让护卫蜘蛛更稀有，改 `startWave()` 的类型列表即可。
2. 护卫蜘蛛的护甲属性会被 Jade 取整显示（2.5 → 2），属显示行为，不是数值问题。
3. 部位命中在「贴墙且完全静止」时用的是偏航方向而非实际移动方向，极端情况下前后判定可能偏差。
4. 原版蜘蛛的护甲 1.0 只走 `Attributes.ARMOR`，没有部位概念。
