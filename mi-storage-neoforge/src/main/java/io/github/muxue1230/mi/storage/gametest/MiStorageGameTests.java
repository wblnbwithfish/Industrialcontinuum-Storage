package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.capability.CapabilitySet;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.inventory.InventoryApi;
import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.api.inventory.Reservation;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.machine.ReasonCode;
import io.github.muxue1230.mi.api.multiblock.DropSink;
import io.github.muxue1230.mi.api.multiblock.PortInfo;
import io.github.muxue1230.mi.api.multiblock.PortRole;
import io.github.muxue1230.mi.api.multiblock.PortType;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.api.plc.PlcApi;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.muxue1230.mi.api.storage.StorageApi;
import io.github.muxue1230.mi.api.storage.StorageEnvironment;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.storage.MiStorageIds;
import io.github.muxue1230.mi.storage.condition.FrozenCondition;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.logic.RackLogic;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.plc.LocQueryCommand;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlock;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * S0 验收测试（WP1）。命名空间 mi_storage，六个用例与 docs/PLAN-NOW.md WP1 表一一对应。
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class MiStorageGameTests {

    private static final String TEMPLATE = "empty";

    // ---------------- 夹具 ----------------

    /** 记录掉落，用于验证拆除守恒。 */
    static final class RecordingDropSink implements DropSink {
        final List<ItemStack> dropped = new ArrayList<>();
        final List<TemperedFluid> fluids = new ArrayList<>();
        int fluidCount;

        @Override
        public void item(ItemStack stack) {
            dropped.add(stack.copy());
        }

        @Override
        public void itemQueued(ItemStack stack) {
            dropped.add(stack.copy());
        }

        @Override
        public void fluid(Fluid fluid, long amount, int temperature) {
            fluidCount++;
            fluids.add(new TemperedFluid(fluid, amount, temperature));
        }

        @Override
        public void fluid(TemperedFluid portion) {
            if (portion != null && !portion.isEmpty()) {
                fluidCount++;
                fluids.add(portion);
            }
        }

        int itemTotal() {
            int total = 0;
            for (ItemStack stack : dropped) {
                total += stack.getCount();
            }
            return total;
        }
    }

    /** StructureContext 桩：状态机只做记录，不碰世界。 */
    static final class StubStructureContext implements StructureContext {
        private final ServerLevel level;
        private final BlockPos pos;
        private final CompoundTag parameters;
        private long gameTime;
        private MachineStatus status = MachineStatus.OFF;
        private ReasonCode reason = ReasonCode.NONE;
        private boolean active;
        private int dirtyCount;

        StubStructureContext(ServerLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
            this.parameters = new CompoundTag();
            this.parameters.putInt("slots_per_segment", 8);
        }

        @Override public ServerLevel level() { return level; }
        @Override public BlockPos controllerPos() { return pos; }
        @Override public ResourceLocation structureId() { return MiStorageIds.id("rack"); }
        @Override public int segmentCount() { return 1; }
        @Override public CapabilitySet capabilities() { return CapabilitySet.EMPTY; }
        @Override public CompoundTag parameters() { return parameters; }
        @Override public List<PortInfo> ports() { return List.of(); }
        @Override public List<PortInfo> ports(PortType type, PortRole role) { return List.of(); }
        @Override public long gameTime() { return gameTime; }
        @Override public MachineStatus status() { return status; }
        @Override public ReasonCode reason() { return reason; }
        @Override public void running() { status = MachineStatus.RUNNING; }
        @Override public void idle() { status = MachineStatus.IDLE; }
        @Override public void blocked(ReasonCode code) { status = MachineStatus.BLOCKED; reason = code; }
        @Override public void fault(ReasonCode code) { status = MachineStatus.FAULT; reason = code; }
        @Override public void clearFault() { reason = ReasonCode.NONE; }
        @Override public void setActive(boolean value) { active = value; }
        @Override public void markDirty() { dirtyCount++; }

        boolean active() { return active; }
        void advance(long ticks) { gameTime += ticks; }
    }

    /** PlcContext 桩：预算读 MiApi.plc()，不写死。 */
    static final class StubPlcContext implements PlcContext {
        private final ServerLevel level;
        private final BlockPos pos;
        private final CompoundTag state = new CompoundTag();
        private int budget;
        private long gameTime;

        StubPlcContext(ServerLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
            this.budget = MiApi.plc().budgetPerScan();
        }

        StubPlcContext(ServerLevel level, BlockPos pos, int budget) {
            this.level = level;
            this.pos = pos;
            this.budget = budget;
        }

        @Override public ServerLevel level() { return level; }
        @Override public BlockPos plcPos() { return pos; }
        @Override public long gameTime() { return gameTime; }
        @Override public int budget() { return budget; }

        @Override
        public boolean spend(int units) {
            if (units < 0 || units > budget) {
                return false;
            }
            budget -= units;
            return true;
        }

        @Override public CompoundTag state() { return state; }
    }

    private static ItemStack iron(int count) {
        return new ItemStack(Items.IRON_INGOT, count);
    }

    // ---------------- 1. rack_logic_forms ----------------

    /**
     * W3：**stub 级**用例。
     *
     * <p>真正的「放置成型」需要 rack_controller / rack_bay 方块与
     * data/mi_storage/mi/structure/pallet_rack.json，属于 WP4 的交付物；
     * 这里用 {@link StubStructureContext} 直接驱动 {@link RackLogic}，
     * 只验证逻辑层契约（空闲态、顺序填充、拆除掉落守恒）。
     * WP4 落地后用真实成型替换本用例的 stub 部分。</p>
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_logic_forms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        StubStructureContext ctx = new StubStructureContext(level, pos);

        RackLogic logic = new RackLogic(ctx.parameters());
        logic.onFormed(ctx);
        helper.assertTrue(ctx.active(), "成型后控制器应处于激活态");

        logic.tick(ctx, 1);
        helper.assertValueEqual(MachineStatus.IDLE, ctx.status(), "无任务时应空闲");

        // 语义：一库位 = 一托 = 16 堆（16×64 = 1024 个），不是一库位一堆。
        int perPallet = 16 * 64;
        int slots = logic.capacity(1);
        ItemStack leftover = logic.storage().insert(iron(slots * perPallet), false);
        helper.assertTrue(leftover.isEmpty(), "空货架应能放下 " + slots + " 整托");
        helper.assertValueEqual(slots * perPallet, (int) logic.storage().totalCount(),
                "总量应为 库位数 × 一托");

        ItemStack overflow = logic.storage().insert(iron(1), false);
        helper.assertValueEqual(1, overflow.getCount(),
                "所有库位都已满托，再多 1 个也应放不下");

        RecordingDropSink sink = new RecordingDropSink();
        int before = (int) logic.storage().totalCount();
        logic.onDismantled(ctx, sink);

        // 掉落物是「一托一个」的托盘物品（count=1），内容不在物品上，
        // 所以守恒要按 UUID 回查登记簿来算，不能累加 ItemStack 的 count。
        PalletRegistry registry = PalletRegistry.get(level);
        int droppedItems = 0;
        for (ItemStack stack : sink.dropped) {
            java.util.UUID id = io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem.palletId(stack);
            helper.assertTrue(id != null, "掉落的托盘物品应带 mi_storage:pallet_id 组件");
            io.github.muxue1230.mi.storage.data.PalletRecord record = registry.get(id);
            helper.assertTrue(record != null, "掉落的托盘 UUID 应能在登记簿里查到内容");
            droppedItems += record.count();
        }
        helper.assertValueEqual(slots, sink.dropped.size(), "每个满托应掉一个托盘物品");
        helper.assertValueEqual(before, droppedItems, "拆除掉落总量（按登记簿回查）必须等于原库存");
        helper.assertValueEqual(0L, logic.storage().totalCount(), "拆除后控制器内不应再保留物品");
        helper.assertFalse(ctx.active(), "拆除后控制器应停止");
        helper.succeed();
    }

    // ---------------- 2. access_port_rate_limit ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void access_port_rate_limit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        StubStructureContext ctx = new StubStructureContext(level, pos);

        AccessPortBlock block = MiStorageBlocks.ACCESS_PORT.get();
        BlockState inputState = block.defaultBlockState();
        helper.assertValueEqual(PortType.ITEM, block.portType(inputState), "存取口端口类型应为 ITEM");
        helper.assertValueEqual(PortRole.INPUT, block.fixedRole(inputState).orElse(PortRole.NONE),
                "默认变体应固定为 INPUT");
        BlockState outputState = inputState.setValue(AccessPortBlock.INPUT, Boolean.FALSE);
        helper.assertValueEqual(PortRole.OUTPUT, block.fixedRole(outputState).orElse(PortRole.NONE),
                "input=false 变体应固定为 OUTPUT");

        // 未绑定（无邻接宿主）：进出都必须被拒
        BlockPos loneRel = new BlockPos(1, 1, 1);
        helper.setBlock(loneRel, MiStorageBlocks.ACCESS_PORT.get());
        BlockPos loneAbs = helper.absolutePos(loneRel);
        helper.assertTrue(level.getBlockEntity(loneAbs) instanceof AccessPortBlockEntity,
                "存取口方块实体应存在");
        AccessPortBlockEntity lone = (AccessPortBlockEntity) level.getBlockEntity(loneAbs);
        lone.serverTick();
        helper.assertFalse(lone.bound(), "无邻接货架时不应绑定");
        helper.assertValueEqual(16, lone.insert(iron(16), false).getCount(), "未绑定时 insert 应整份拒绝");
        helper.assertTrue(lone.extract(s -> true, 8, false).isEmpty(), "未绑定时 extract 应返回空");
        helper.assertValueEqual(0, lone.count(s -> true), "未绑定时计数应为 0");

        // 邻接货架控制器：预置一个还有空位的铁托盘（现有 100 / 容量 1024）
        BlockPos hostRel = new BlockPos(3, 1, 1);
        helper.setBlock(hostRel, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostAbs = helper.absolutePos(hostRel);
        helper.assertTrue(level.getBlockEntity(hostAbs) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应存在");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostAbs);
        RackStorage storage = host.storage();
        storage.insert(iron(100), false);
        helper.assertValueEqual(100L, storage.summary().count(Items.IRON_INGOT), "预置 100 个铁");

        BlockPos portRel = new BlockPos(3, 1, 2);
        helper.setBlock(portRel, MiStorageBlocks.ACCESS_PORT.get());
        BlockPos portAbs = helper.absolutePos(portRel);
        helper.assertTrue(level.getBlockEntity(portAbs) instanceof AccessPortBlockEntity,
                "存取口方块实体应存在");
        AccessPortBlockEntity port = (AccessPortBlockEntity) level.getBlockEntity(portAbs);
        port.serverTick(); // 邻接拉取绑定
        helper.assertTrue(port.bound(), "存取口应绑定邻接货架控制器");

        // perTick(2) => perTick=2, burst=40（perTick(n) 的 burst 是 n*20），TokenBucket 初始满桶 40
        PortRateLimit limit = PortRateLimit.perTick(2);
        port.setRateLimit(limit, PortRateLimit.perTick(1));
        helper.assertValueEqual(40L, limit.burst(), "perTick(2) 的 burst 应为 40");

        // 满桶 40：一次投入 50（> 可用），必须精确吃 40 退回 10（散件只填已有同种托盘）
        ItemStack first = port.insert(iron(50), false);
        helper.assertValueEqual(10, first.getCount(), "满桶 40，投入 50 应退回 10 个");
        helper.assertValueEqual(140L, storage.summary().count(Items.IRON_INGOT), "100 + 40 = 140");

        // 同 tick 桶已空：再投 10 全部退回
        ItemStack second = port.insert(iron(10), false);
        helper.assertValueEqual(10, second.getCount(), "桶空时再投应整份退回");

        // 出料走整库句柄 + 过滤谓词
        ItemStack out = port.extract(s -> s.is(Items.IRON_INGOT), 8, false);
        helper.assertValueEqual(8, out.getCount(), "已绑定且有库存时 extract 应取出 8 个");
        helper.assertValueEqual(132L, storage.summary().count(Items.IRON_INGOT), "140 - 8 = 132");
        helper.assertValueEqual(132, port.count(s -> s.is(Items.IRON_INGOT)), "端口计数应反映整库余量");
        helper.succeed();
    }

    // ---------------- 3. reason_code_jammed ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void reason_code_jammed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        StubStructureContext ctx = new StubStructureContext(level, pos);

        ReasonCode jammed = new ReasonCode(MiStorageIds.id("jammed"));
        ctx.blocked(jammed);

        helper.assertValueEqual(jammed, ctx.reason(), "ctx.reason() 应原样反映阻塞原因");
        helper.assertValueEqual(MachineStatus.BLOCKED, ctx.status(), "阻塞时状态应为 BLOCKED");
        helper.assertValueEqual("mi.reason.mi_storage.jammed", jammed.translationKey(),
                "ReasonCode 翻译键必须是 mi.reason.<ns>.<path>");

        ctx.clearFault();
        helper.assertValueEqual(ReasonCode.NONE, ctx.reason(), "清故障后 reason 应回到 NONE");
        helper.succeed();
    }

    // ---------------- 4. plc_loc_query_register ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void plc_loc_query_register(GameTestHelper helper) {
        PlcApi plc = MiApi.plc();
        helper.assertTrue(plc != null, "Core 未安装，MiApi.plc() 为 null");

        LocQueryCommand command = new LocQueryCommand();
        Optional<PlcCommand> found = plc.command(command.id());
        helper.assertTrue(found.isPresent(), "mi_storage:loc_query 应在 mod 初始化时已注册");
        helper.assertValueEqual(command.id(), found.get().id(), "注册的指令 id 应一致");

        boolean duplicateRejected = false;
        try {
            plc.registerCommand(command);
        } catch (IllegalStateException expected) {
            duplicateRejected = true;
        }
        helper.assertTrue(duplicateRejected, "重复注册同一 id 必须抛 IllegalStateException");

        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);

        // 预算充足 -> DONE 且写 out
        StubPlcContext rich = new StubPlcContext(level, pos);
        CompoundTag args = new CompoundTag();
        args.putInt("slots", 2);
        CompoundTag out = new CompoundTag();
        PlcCommand.Status status = command.execute(rich, args, out);
        helper.assertValueEqual(PlcCommand.Status.DONE, status, "预算充足应为 DONE");
        helper.assertTrue(out.contains("scanned"), "DONE 时应把结果写进 out");
        helper.assertValueEqual(2, out.getInt("scanned"), "应扫描完 2 个库位");

        // 预算不足 -> PENDING 且 state 保留进度
        StubPlcContext poor = new StubPlcContext(level, pos, 0);
        CompoundTag args2 = new CompoundTag();
        args2.putInt("slots", 8);
        CompoundTag out2 = new CompoundTag();
        PlcCommand.Status pending = command.execute(poor, args2, out2);
        if (PlcApi.inventoryCost(1) > 0) {
            helper.assertValueEqual(PlcCommand.Status.PENDING, pending, "预算为 0 时应为 PENDING");
            helper.assertTrue(poor.state().contains("scanned"), "PENDING 时 state 应保留进度");
        } else {
            helper.assertValueEqual(PlcCommand.Status.DONE, pending, "计费为 0 时应直接完成");
        }

        // 计费单调且非负
        long cost1 = PlcApi.inventoryCost(1);
        long cost10 = PlcApi.inventoryCost(10);
        helper.assertTrue(cost1 >= 0 && cost10 >= cost1, "inventoryCost 应非负且随库位数不下降");
        helper.succeed();
    }

    // ---------------- 5. storage_condition_frozen ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void storage_condition_frozen(GameTestHelper helper) {
        StorageApi api = MiApi.storage();
        boolean registered = api.conditions().stream()
                .anyMatch(c -> c.id().equals(FrozenCondition.ID));
        helper.assertTrue(registered, "mi_storage:frozen 应已注册到 StorageApi");

        FrozenCondition condition = new FrozenCondition();
        ItemStack stack = iron(1);
        helper.assertTrue(condition.test(
                        new StorageEnvironment(Temperature.ofCelsius(-25.0), 0.4, Set.of()), stack),
                "-25C 应判定为冻结");
        helper.assertTrue(condition.test(
                        new StorageEnvironment(Temperature.ofCelsius(-18.0), 0.4, Set.of()), stack),
                "-18C 为阈值，应判定为冻结");
        helper.assertFalse(condition.test(
                        new StorageEnvironment(Temperature.ofCelsius(20.0), 0.4, Set.of()), stack),
                "常温不应判定为冻结");

        AtomicBoolean delivered = new AtomicBoolean(false);
        StorageEvent.Listener listener = event -> delivered.set(true);
        api.addListener(listener);
        try {
            api.fire(new StorageEvent(StorageEvent.Kind.STORE, helper.getLevel(),
                    helper.absolutePos(BlockPos.ZERO), stack));
            helper.assertTrue(delivered.get(), "fire(StorageEvent) 后监听器应被调用");
        } finally {
            helper.assertTrue(api.removeListener(listener), "removeListener 应成功注销已注册监听");
            helper.assertFalse(api.removeListener(listener), "重复注销同一监听应返回 false");
        }
        helper.succeed();
    }

    // ---------------- 6. inventory_provider_reserve ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void inventory_provider_reserve(GameTestHelper helper) {
        InventoryApi inv = MiApi.inventory();
        helper.assertTrue(inv != null, "Core 未安装，MiApi.inventory() 为 null");

        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);

        // 真实宿主：priority 10 的 provider 直接从方块实体解析整库，
        // 不再使用 WP1 期间的测试专用绑定点（bind/unbind 已删除）。
        helper.setBlock(BlockPos.ZERO, MiStorageBlocks.RACK_CONTROLLER.get());
        helper.assertTrue(level.getBlockEntity(pos) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应已创建");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(pos);

        // 三托：铁 64 + 铁 32 + 铜 16（显式建托，保留「一库位一托」的库位粒度）
        PalletRegistry registry = PalletRegistry.get(level);
        RackStorage storage = host.storage();
        storage.insertPallet(registry.get(registry.create(Items.IRON_INGOT, 64, null)));
        storage.insertPallet(registry.get(registry.create(Items.IRON_INGOT, 32, null)));
        storage.insertPallet(registry.get(registry.create(Items.COPPER_INGOT, 16, null)));

        InventoryView view = inv.view(level, pos, Direction.UP);
        helper.assertTrue(view != null, "view 应来自 priority 10 的 StorageInventoryProvider");
        helper.assertValueEqual(3, view.slots(), "占用 3 个库位，视图应有 3 槽");
        helper.assertTrue(view.get(0).is(Items.IRON_INGOT), "第 0 槽应是铁锭");
        helper.assertValueEqual(64, view.get(0).getCount(), "第 0 槽数量应为 64");
        helper.assertTrue(view.get(2).is(Items.COPPER_INGOT), "第 2 槽应是铜锭");
        helper.assertValueEqual(16, view.get(2).getCount(), "第 2 槽数量应为 16");

        ItemStack template = iron(1);
        long before = inv.available(level, pos, template);
        helper.assertValueEqual(96L, before, "铁锭总可用量应为 64+32");

        Optional<Reservation> reservation = inv.reserve(level, pos, template, 10, 200);
        helper.assertTrue(reservation.isPresent(), "reserve 应返回 Optional 且可预留");
        Reservation r = reservation.get();
        helper.assertValueEqual(10, r.count(), "预留数量应与请求一致");

        long after = inv.available(level, pos, template);
        helper.assertValueEqual(86L, after, "available 应扣减已预留的 10 个");

        helper.assertTrue(inv.release(level, r.id()), "release(uuid) 应成功释放预留");
        helper.assertTrue(inv.reservations(level, pos).stream()
                        .noneMatch(x -> x.id().equals(r.id())),
                "释放后 reservations 不应再含该条目");
        helper.assertValueEqual(96L, inv.available(level, pos, template), "释放后可用量应恢复");

        // TTL 到期自动释放
        Optional<Reservation> shortLived = inv.reserve(level, pos, template, 5, 1);
        helper.assertTrue(shortLived.isPresent(), "TTL=1 的预留也应能建立");
        Reservation s = shortLived.get();
        helper.runAfterDelay(40, () -> {
            boolean stillListed = inv.reservations(level, pos).stream()
                    .anyMatch(x -> x.id().equals(s.id()));
            helper.assertFalse(stillListed, "TTL 到期后预留应自动释放");
            helper.assertValueEqual(96L, inv.available(level, pos, template),
                    "TTL 到期后可用量应恢复");
            helper.succeed();
        });
    }
}