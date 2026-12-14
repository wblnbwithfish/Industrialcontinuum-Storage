# HANDOFF（每次会话结束更新）

- main HEAD: e852b0e4b2c7d4af524dffb2999b85df98e37da0；绿基线: 39 gametest / 37 单测
- 依赖: mi-api 0.4.0 + Core mod modern-industry-neoforge-0.1.0.jar
- 下一任务: S1-4 托盘叉车（T1 实体，玩家驾驶、人工上下架）：实体 mi_storage:forklift，
  可骑乘+控制移动，1 单元槽；从 rack/roller/port 拾整托、向 rack/roller/port 放整托，
  满/无空位拒绝；守恒不复制不丢；破坏掉出所载整托；占位资产补齐。
  测试：forklift_pick_place_conservation / forklift_rack_roundtrip / forklift_ride。
- 未决裁定: C1 多方块成型等 Core 暴露「第三方控制器宿主」API（mi-api 0.4.0 无 Controller* 类，
  54 个结构 JSON 的 controller 全为 *_controller 专属方块）；C1 挂起，不与 S1-4 冲突。
- 债清单: 叉车/占位资产待 S1-4；RackLogic 委托与 InventoryProvider.handle/commit 相关
  gametest 待 S1-4 之后；托盘方块 onRemove 掉空托、创造不掉已补。