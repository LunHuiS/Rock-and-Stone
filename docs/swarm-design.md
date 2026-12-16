# 虫潮系统设计规格（Swarm System Design）

> 本文件为 Rock and Stone 虫潮玩法的权威设计文档。代码实现以此为准。
> 语言约定：游戏内显示文本一律英文（English-first），zh_cn.json 为中文玩家保留。

---

## 1. 概述

玩家在地下矿洞持续活动时，按递增概率触发「异虫虫潮」（Glyphid Swarm）。
虫潮由多波蜘蛛与洞穴蜘蛛组成，从玩家周围多个位置分散涌出，并具备冲锋 AI。

触发与刷怪均为**全局唯一虫潮**：同一时间整个服务器只能存在一场虫潮。

---

## 2. 触发环境

| 条件 | 值 |
|---|---|
| 维度 | 仅主世界（Overworld） |
| Y 坐标 | `< 40` |
| 遮挡 | 头顶必须有方块遮挡（非露天） |
| 玩家模式 | 排除创造（Creative）与旁观（Spectator） |

---

## 3. 计时与判定

| 项 | 规则 |
|---|---|
| 进入判定 | 在地下累计满 180 秒（3 分钟） |
| 首次判定 | 累计满 3 分钟后再等 60 秒 → 第 4 分钟，x = 1 |
| 判定周期 | 每 60 秒判定一次 |
| 状态扫描 | 每 10 秒扫描一次（地下状态 / 锚点有效性） |
| 概率公式 | `y = 1.25^x`（y 为百分比；y ≥ 100 必触发） |
| 条件1 每日限次 | 一个游戏日（20 分钟）最多触发 1 次 |
| 条件2 冷却 | 上次虫潮「即将结束」播报起 ≥ 600 秒 才开新一轮判定；与条件1 取更严格者；换人不重置冷却 |
| 条件3 锚点 | 全局共享 1 个 x；最先满足条件的玩家为锚点；锚点失效则继承 x 换人；无人可继承则取消本次事件 |

### 概率表（1.25^x）

| x | 累计时长 | 本次概率 | 累计概率 |
|---|---|---|---|
| 1 | 4 分 | 1.25% | 1.25% |
| 5 | 8 分 | 3.05% | 9.86% |
| 8 | 11 分 | 5.96% | 22.35% |
| 10 | 13 分 | 9.31% | 34.83% |
| 12 | 15 分 | 14.55% | 50.80% |
| 14 | 17 分 | 22.74% | 68.90% |
| 17 | 20 分 | 44.41% | 92.02% |
| 21 | 24 分 | 108% | 100% |

### 锚点失效处理

- 锚点玩家**传送**但仍主世界 → 继续，刷怪中心跟随其新位置（含地表，不再要求地下）
- 锚点玩家**下线 / 切换维度** → 立即在 120 格内寻找最近的、符合判定条件的玩家继承 x
- 找不到 → 取消本次事件，等待下次有玩家符合条件

---

## 4. 权重与数量

| 项 | 规则 |
|---|---|
| 计数方式 | 权重预算制，非固定只数 |
| 每波预算 W | 8 ~ 12（每波独立 roll） |
| 蜘蛛权重 | 1.0 / 只 |
| 洞穴蜘蛛权重 | 0.5 / 只 |
| 护卫蜘蛛权重 | 1.5 / 只 |
| 类型选择 | 三种单位等概率（各 1/3），权重只用于消耗预算 |
| 玩家加成 | `W_final = W × (1 + 0.25 × (N-1))`，封顶 ×1.75（N = 128 格内含自己的玩家数） |
| 同屏上限 | 虫潮存活蜘蛛 ≤ 64 只 |
| 自然刷怪 | 虫潮期间，锚点 120 格内停止自然刷怪 |

> 权重换算：W=12 → 20 洞穴蜘蛛(10) + 2 蜘蛛(2) = 12。
> 预算不够支付 roll 到的单位时，自动降级为当前最便宜的单位；最便宜的也付不起才收尾。

---

## 5. 分片生成

| 项 | 规则 |
|---|---|
| 生成方式 | 不是一口气出完，分片（patch）分散生成 |
| 片数 | `min(随机 2~4, floor(W_final / 4))`（单人最多 3 片；huge 只让**单片数量**变多，分片数不变） |
| 每片范围 | 以片中心 ±3 格散布（`patchSpreadBlocks = 6`，即 7×7 列内取点） |
| 每片最低权重 | 4 |
| 片间最小间距 | ≥ 8 格 |
| 视野要求 | 至少 1 片在玩家视野外；找不到则降级为任意合法点 |
| 生成时限 | 全部在 10 秒内出完；**出完后**才开始波次间隔计时 |
| 生成点校验 | **必须附着在方块上**，分两种支撑各占 1/2 概率：<br>① 地面：脚下方块顶面坚实（`isFaceSturdy(UP)`），碰撞箱底面贴方块顶；<br>② 天花板：上方方块底面坚实（`isFaceSturdy(DOWN)`），碰撞箱顶面贴天花板底面（蜘蛛 0.9 高 → y+0.1），由 `SpiderIdleGripGoal` 关重力贴住。<br>两种情况都要求单位碰撞箱 XYZ 三轴无碰撞（蜘蛛 1.4×0.9 需 2 格宽通道；洞穴蜘蛛 0.7×0.5 一格通道即可）；首选支撑找不到时自动尝试另一种 |
| 距离约束 | 距锚点 > 4 格 且 ≤ 128 格；距离按**正态分布**抽取，均值 40、标准差 24（区间外重抽，最多 8 次后退化为均匀分布），即大部分分片落在 32~48 格附近 |
| 区块 | 生成点所在区块未加载则跳过 |
| 预算不足 | 找不到合法点时，剩余预算丢弃 |

### 粒子预警
- 仅虫潮怪：生成前 **2 秒**在该点出现粒子
- 颜色三种随机：黑、灰、黑+灰混合（`minecraft:dust`）
- 浓度：每批 30 颗，颗粒尺寸 1.3，散布 0.45 / 0.5 / 0.45

---

## 6. 波次

| 项 | 规则 |
|---|---|
| 波数 | 3 ~ 5 波（随机） |
| 每波预算 | 各自独立 roll 8 ~ 12（再乘玩家加成） |
| 波间隔 | 20 秒（从上一波生成完成起算） |
| 加速 | 本波剩余存活 < 初始 25%（且至少剩 1 只）→ 间隔缩为 25%（5 秒） |
| 结束播报 | 最后一波开始时触发 |
| 强制结束 | 最后一波开始后 180 秒（`finalWaveTimeoutSeconds`）虫潮直接结束，存活个体不再计入事件 |
| 个体存续 | 虫潮蜘蛛**不设** persistent，事件结束后可自然消失 |

---

## 7. 播报

| 项 | 规则 |
|---|---|
| 位置 | ActionBar（物品栏上方） |
| 预警时机 | 触发前 10 ~ 15 秒 |
| 预警配色 | 橙红 `§c` / `§6` |
| 结束配色 | 金色 `§6` |
| 动画 | 逐字打字机效果，整句 3 秒内出完 |
| 语言 | 客户端渲染：服务端只下发语言键，玩家按自己客户端语言显示（en_us / zh_cn） |
| 音效 | 仅预警使用 `minecraft:event.raid.horn`；其余暂无声效 |

### 台词

| 场景 | English | 中文（zh_cn） |
|---|---|---|
| 预警1 | `Warning: Glyphid Swarm detected. Prepare for contact!` | 警告：检测到异虫虫潮。准备接敌！ |
| 预警2 | `Motion sensors are going wild — Glyphids are heading your way!` | 运动传感器剧烈反应——异虫正朝你涌来！ |
| 预警3 | `Heads up, miners. A swarm is inbound.` | 注意，矿工们。虫潮来袭。 |
| 最后一波 | `Final wave incoming. Hold the line!` | 最后一波来袭。坚守阵地！ |
| 最后一波（备选） | `This is it — last wave! Rock and Stone!` | 就是现在——最后一波！Rock and Stone！ |

---

## 8. AI 强化

| 项 | 规则 |
|---|---|
| 生效范围 | **仅原版** `minecraft:spider` + `minecraft:cave_spider`，永久全局生效 |
| 冲锋 AI | 目标距离 **> 8 格**：贴方块表面爬行追击，移速 = `0.3 × 1.8 ≈ 10.8 格/秒` |
| 攻击 AI | 距离 **≤ 8 格**：冲锋结束，恢复普通移速，由原版近战 AI 负责攻击 |
| 注入方式 | `EntityJoinLevelEvent` 动态注入 ChargeGoal（不用 Mixin） |
| 优先级 | ChargeGoal 设最高（priority 0），远距时压制原版近战 Goal |
| 仇恨范围 | `Attributes.FOLLOW_RANGE` 提升至 128 格（原版个体同样生效），避免远距离丢失目标 |
| 感应 AI | priority 0 的 `NearestAttackableTargetGoal(Player, mustSee=false)`：128 格内玩家隔墙也能被发现，不受光照 / 昼夜 / 虫潮状态影响，始终优先锁定最近玩家 |
| 摔落免疫 | 两种原版蜘蛛免疫摔落伤害（虫潮常在洞顶生成） |
| 虫潮蜘蛛 | 同样具备该 AI；打标签 `rockandstone_swarm` 用于统计；设 persistent 不自然消失 |

---

## 9. 命令

| 命令 | 行为 |
|---|---|
| `/ras wave start` | 以执行者为中心强制开启虫潮（任意维度，等同创造指令权限） |
| `/ras wave start with huge 1` | 同上，且每波**权重预算 ×1.5**，同屏上限 64 → 80 |
| `/ras wave start with huge 2` | 同上，且每波**权重预算 ×2.0**，同屏上限 64 → 96（上限封顶 96） |
| `/ras wave end` | 强制结束虫潮并击杀所有虫潮怪 |
| `/ras wave status` | 显示是否激活、当前波次、剩余怪数、当前 x 值（huge 时附带等级与乘数） |

> huge 只对命令强开的虫潮生效，**自然触发的虫潮永远按 100% 预算、64 上限**。
> 权重乘数作用在「预算」上，不是只数：预算越高，按权重消耗的只数自然越多。

- 全局**唯一**虫潮；若已有虫潮，重复执行在聊天栏提示「只能存在一波虫潮」
- 权限等级：2（OP / 创造指令权限）

---

## 10. 其他规则

| 项 | 规则 |
|---|---|
| 掉落 | 正常（线、蜘蛛眼、经验） |
| 服务器重启 | 虫潮状态不保留 |
| 重置 | 重启即重置 |

---

## 11. 配置项（common，纯英文）

见 `config/rockandstone-common.toml`，键名与默认值：

```toml
[general]
enabled = true
onlyOverworld = true
maxY = 40
requireRoof = true
excludeCreativeAndSpectator = true

[timing]
minUndergroundSeconds = 180
firstJudgeDelaySeconds = 60
judgeIntervalSeconds = 60
scanIntervalSeconds = 10

[probability]
base = 1.25
oneSwarmPerGameDay = true
cooldownSeconds = 600

[spawn]
weightBudgetMin = 8.0
weightBudgetMax = 12.0
spiderWeight = 1.0
caveSpiderWeight = 0.5
guardSpiderWeight = 1.5
patchesMin = 2
patchesMax = 4
patchSpreadBlocks = 6
patchMinDistance = 8
minWeightPerPatch = 4.0
spawnWindowSeconds = 10
minDistanceFromPlayer = 4
maxDistanceFromPlayer = 128
playerBonusPerExtra = 0.25
playerBonusCap = 1.75
sameScreenCap = 64
particleLeadSeconds = 2

[waves]
wavesMin = 3
wavesMax = 5
waveIntervalSeconds = 20
waveClearThresholdPercent = 25
waveIntervalShortenPercent = 25
finalWaveTimeoutSeconds = 180

[commands]
permissionLevel = 2
```

---

## 12. 实现模块规划

| 模块 | 文件（建议） | 说明 |
|---|---|---|
| 配置 | `config/RockAndStoneConfig.java` | ForgeConfigSpec |
| AI 注入 | `entity/SpiderChargeGoal.java` + `event/EntityJoinHandler.java` | ChargeGoal + 事件注入 |
| 虫潮管理 | `swarm/SwarmManager.java` | 状态机、计时、判定、锚点、波次 |
| 分片生成 | `swarm/SwarmSpawner.java` | 分片、地面/天花板 1:1 落点校验、粒子预警 |
| 播报 | `swarm/SwarmBroadcast.java` | ActionBar 逐字 |
| 命令 | `command/DeepRockCommand.java` | `/ras wave start\|end\|status` |
| 自然刷怪抑制 | `event/NaturalSpawnHandler.java` | MobSpawnEvent.CheckSpawn |
| 主类 | `RockAndStoneMod.java` | 注册事件、配置、命令 |

---

## 13. 护卫蜘蛛（Guard Spider）

首个独立生物，基于原版蜘蛛底盘改出的重甲单位。**逻辑与普通蜘蛛完全一致**（同一套冲锋 AI / 贴面移动 / 朝向规则），差异只在护甲与外观；以后改 AI 必须两种蜘蛛同步改。

### 13.1 数值

| 项 | 值 |
|---|---|
| 生命 | 40（原版蜘蛛 16 × 2.5） |
| 护甲（`Attributes.ARMOR`） | 2.5 |
| 原版蜘蛛 护甲 | 1.0 |
| 洞穴蜘蛛 护甲 | 0（不设护甲） |
| 碰撞箱 | 1.4 × 0.9，与普通蜘蛛相同（底盘不改） |

### 13.2 命中判定

单实体 + 模型空间部位盒，**不建 PartEntity**：

| 部位 | 盒（模型单位，+X 右 / +Y 下 / +Z 后） |
|---|---|
| 头 | (-4,11,-11) → (4,19,-3) |
| 胸（body0） | (-3,12,-3) → (3,18,3) |
| 腹（body1） | (-5,11,3) → (5,19,15) |
| 两条前腿 | x ±3~±19，y 14~16，z -2~0 |
| 六条其余腿 | x ±3~±19，y 14~16，z 分别为 -1~1 / 0~2 / 1~3 |

- 近战 / 弹射物：把攻击射线变换进模型空间（含偏航、贴壁倾斜）后做 ray-AABB，取最近命中盒；射线从盒间穿过时退化为「盒心距射线最近」。
- 爆炸：`IS_EXPLOSION` 命中范围内所有盒，一次剥掉全部甲片。
- 无方向的伤害（火焰、中毒等）：不判定部位，不破甲。

### 13.3 护甲规则

| 部位 | 类型 | 破坏条件 | 护甲损失 |
|---|---|---|---|
| 两条前腿 | 血量甲（8 点护甲血量） | 累计承受伤害 ≥ 8 点（按减伤后结算，相当于原始 16 点） | 各 -0.5 |
| 胸 / 腹外壳 | 外壳甲 | 一击即碎 | 各 -1 |
| 其余六条腿 | 普通甲 | 一击即碎 | 各 -0.5 |

- **有甲部位受到的伤害减半**（×0.5）；甲碎之后该部位伤害恢复正常。
- **头是原版蜘蛛的头，不设护甲**：没有甲片、不吃减伤、任何攻击/弹射物都不会触发破甲，伤害全额穿过。
- 前腿未破时同样只吃 50%，其护甲血量按「减伤后实际吃到的伤害」累计。
- 爆炸：范围内所有盒一次判定，全部甲片一起碎，伤害只减半一次。
- 护甲属性下限 0；**甲碎后不恢复**。
- 碎甲表现：对应甲片隐藏（露出肉体贴图）+ 几丁质/肉体粉尘击飞。
- 状态存于同步实体数据（位掩码）+ NBT；读档时按已碎部位重算护甲属性。

### 13.4 外观

- 底盘照抄原版蜘蛛（含抬前腿动画）。
- 胸口与腹部各加一层加厚外壳（比原版体块各方向厚 1 单位）。
- 两条前腿套黑色厚护层，其余六腿各有一片棕色薄甲片。
- 贴图 `textures/entity/guard_spider.png`（128×128，含肉体与几丁质两套配色），眼睛为独立发光层 `guard_spider_eyes.png`。

### 13.5 生成

当前只提供刷怪蛋（创造模式「刷怪蛋」页），**暂不进入虫潮权重表**。
