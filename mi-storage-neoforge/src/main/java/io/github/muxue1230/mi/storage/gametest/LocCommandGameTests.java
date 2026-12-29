package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.plc.PlcApi;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity;
import io.github.muxue1230.mi.storage.plc.LocCommitCommand;
import io.github.muxue1230.mi.storage.plc.LocCountCommand;
import io.github.muxue1230.mi.storage.plc.LocFindCommand;
import io.github.muxue1230.mi.storage.plc.LocReleaseCommand;
import io.github.muxue1230.mi.storage.plc.LocReserveCommand;
import io.github.muxue1230.mi.storage.plc.LocSummaryCommand;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * S2a：库位数据库 + LOC_* 指令族在真实货架宿主上的闭环验收。
 *
 * <p>覆盖：指令全部注册；按标签解析仓库（{@link WarehouseDirectory}）；
 * {@code loc_summary / loc_count / loc_find} 读取汇总表与逐库位扫描（含预算不足
 * PENDING 断点续扫）；{@code loc_reserve / loc_commit / loc_release} 预留-提交-释放；
 * 控制器 {@code ControlPoint} 读控制点；改标签后目录同步。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class LocCommandGameTests {
    private static final String TEMPLATE = "empty";

    public LocCommandGameTests() {}

    /** PlcContext 桩：预算按 MiApi.plc().budgetPerScan()，state 可跨调用续传（模拟 PENDING 重试）。 */
    static final class StubPlcContext implements PlcContext {
        private final ServerLevel level;
        private final BlockPos pos;
        private final CompoundTag state = new CompoundTag();
        private int budget;

        StubPlcContext(ServerLevel level, BlockPos pos) {
            this(level, pos, MiApi.plc().budgetPerScan());
        }

        StubPlcContext(ServerLevel level, BlockPos pos, int budget) {
            this.level = level;
            this.pos = pos;
            this.budget = budget;
        }

        @Override public ServerLevel level() { return level; }
        @Override public BlockPos plcPos() { return pos; }
        @Override public long gameTime() { return 0L; }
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

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void loc_commands_on_real_rack_host(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PlcApi plc = MiApi.plc();
        helper.assertTrue(plc != null, "Core 未安装，MiApi.plc() 为 null");

        for (ResourceLocation id : List.of(
                LocSummaryCommand.ID, LocCountCommand.ID, LocFindCommand.ID,
                LocReserveCommand.ID, LocCommitCommand.ID, LocReleaseCommand.ID)) {
            helper.assertTrue(plc.command(id).isPresent(), "LOC 指令应在 init() 时注册: " + id);
        }

        // 真实货架宿主：铁 1500（1024 + 476 两托）+ 金 200（一托）
        BlockPos hostRel = new BlockPos(2, 1, 2);
        helper.setBlock(hostRel, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostAbs = helper.absolutePos(hostRel);
        helper.assertTrue(level.getBlockEntity(hostAbs) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应存在");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostAbs);
        RackStorage storage = host.storage();
        helper.assertTrue(storage.insert(new ItemStack(Items.IRON_INGOT, 1500), false).isEmpty(), "铁应全部入库");
        helper.assertTrue(storage.insert(new ItemStack(Items.GOLD_INGOT, 200), false).isEmpty(), "金应全部入库");
        helper.assertValueEqual(3, storage.index().occupied(), "应占用 3 个库位");

        host.setLabel("rack-a");
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        helper.assertTrue(directory.findByLabel("rack-a").filter(hostAbs::equals).isPresent(),
                "setLabel 后应登记到库位数据库（标签 → 控制器坐标）");

        // loc_summary：按标签解析 → 汇总表口径
        LocSummaryCommand summary = new LocSummaryCommand();
        CompoundTag summaryArgs = new CompoundTag();
        summaryArgs.putString("LABEL", "rack-a");
        CompoundTag out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                summary.execute(new StubPlcContext(level, hostAbs), summaryArgs, out), "loc_summary 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "应找到宿主");
        helper.assertValueEqual(128, out.getInt("slots"), "interim 容量 128 库位");
        helper.assertValueEqual(3, out.getInt("occupied"), "占用 3 库位");
        helper.assertValueEqual(125, out.getInt("free"), "空闲 125 库位");
        helper.assertValueEqual(1700L, out.getLong("total"), "总量 1500 + 200");
        helper.assertValueEqual(2, out.getInt("kinds"), "2 种物品");
        helper.assertValueEqual("rack-a", out.getString("label"), "应回传标签");

        // loc_count：按标签统计铁
        LocCountCommand count = new LocCountCommand();
        CompoundTag countArgs = new CompoundTag();
        countArgs.putString("ITEM", "minecraft:iron_ingot");
        countArgs.putString("LABEL", "rack-a");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                count.execute(new StubPlcContext(level, hostAbs), countArgs, out), "loc_count 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "应找到宿主");
        helper.assertValueEqual(1500L, out.getLong("count"), "铁 1500");
        helper.assertValueEqual(1500L, out.getLong("available"), "无预留时可用量 = 总量");
        helper.assertValueEqual(3, out.getInt("slots"), "计费按占用库位数");
        helper.assertValueEqual(1700L, out.getLong("total"), "总量 1700");

        // loc_find：按坐标从 FROM=1 起找铁 → 第 1 槽 476
        LocFindCommand find = new LocFindCommand();
        CompoundTag findArgs = new CompoundTag();
        findArgs.putString("ITEM", "minecraft:iron_ingot");
        findArgs.putInt("FROM", 1);
        findArgs.putInt("x", hostAbs.getX());
        findArgs.putInt("y", hostAbs.getY());
        findArgs.putInt("z", hostAbs.getZ());
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                find.execute(new StubPlcContext(level, hostAbs), findArgs, out), "loc_find 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "应找到铁");
        helper.assertValueEqual(1, out.getInt("slot"), "从 FROM=1 起第一个铁在槽位 1");
        helper.assertValueEqual(476, out.getInt("count"), "槽位 1 有 476 铁");
        helper.assertValueEqual(1, out.getInt("scanned"), "只扫了槽位 1");

        // loc_find：按标签找金 → 槽位 2
        CompoundTag goldArgs = new CompoundTag();
        goldArgs.putString("ITEM", "minecraft:gold_ingot");
        goldArgs.putString("LABEL", "rack-a");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                find.execute(new StubPlcContext(level, hostAbs), goldArgs, out), "loc_find 金应完成");
        helper.assertValueEqual(1, out.getInt("found"), "应找到金");
        helper.assertValueEqual(2, out.getInt("slot"), "金在槽位 2");
        helper.assertValueEqual(200, out.getInt("count"), "槽位 2 有 200 金");
        helper.assertValueEqual(3, out.getInt("scanned"), "扫了 0/1/2 共 3 格");

        // loc_find：找不到 → found=0 / slot=-1
        CompoundTag diamondArgs = new CompoundTag();
        diamondArgs.putString("ITEM", "minecraft:diamond");
        diamondArgs.putString("LABEL", "rack-a");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                find.execute(new StubPlcContext(level, hostAbs), diamondArgs, out), "找不到也应正常完成");
        helper.assertValueEqual(0, out.getInt("found"), "没有钻石");
        helper.assertValueEqual(-1, out.getInt("slot"), "未找到时 slot = -1");
        helper.assertValueEqual(128, out.getInt("scanned"), "扫完全部 128 个库位");

        // loc_find：预算不足 → PENDING 保留游标，续扫从断点继续
        int perSlot = PlcApi.inventoryCost(1);
        if (perSlot > 0) {
            StubPlcContext poor = new StubPlcContext(level, hostAbs, perSlot * 2);
            CompoundTag pendingOut = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.PENDING,
                    find.execute(poor, goldArgs, pendingOut), "预算只够扫 2 格时应 PENDING");
            helper.assertTrue(poor.state().contains("cursor"), "PENDING 应在 state 保留游标");
            helper.assertValueEqual(2, poor.state().getInt("cursor"), "扫完 0/1 后游标停在 2");

            StubPlcContext resume = new StubPlcContext(level, hostAbs, perSlot * 10);
            resume.state().merge(poor.state());
            CompoundTag resumedOut = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    find.execute(resume, goldArgs, resumedOut), "续扫应完成");
            helper.assertValueEqual(2, resumedOut.getInt("slot"), "续扫在槽位 2 找到金");
            helper.assertValueEqual(200, resumedOut.getInt("count"), "金 200");
            helper.assertValueEqual(3, resumedOut.getInt("scanned"), "从 0 起算共扫 3 格");
            helper.assertFalse(resume.state().contains("cursor"), "完成后应清掉游标");
        }

        // loc_reserve → available 扣减 → loc_release 恢复
        LocReserveCommand reserve = new LocReserveCommand();
        CompoundTag reserveArgs = new CompoundTag();
        reserveArgs.putString("ITEM", "minecraft:iron_ingot");
        reserveArgs.putInt("QTY", 100);
        reserveArgs.putInt("TTL", 60);
        reserveArgs.putString("LABEL", "rack-a");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                reserve.execute(new StubPlcContext(level, hostAbs), reserveArgs, out), "loc_reserve 应完成");
        helper.assertValueEqual(1, out.getInt("ok"), "预留应成功");
        helper.assertValueEqual(100, out.getInt("count"), "预留 100");
        String reservationId = out.getString("uuid");
        helper.assertFalse(reservationId.isEmpty(), "预留应返回 uuid");

        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                count.execute(new StubPlcContext(level, hostAbs), countArgs, out), "loc_count 应完成");
        helper.assertValueEqual(1500L, out.getLong("count"), "预留不改变总量");
        helper.assertValueEqual(1400L, out.getLong("available"), "预留 100 后可用量 1400");

        CompoundTag releaseArgs = new CompoundTag();
        releaseArgs.putString("UUID", reservationId);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocReleaseCommand().execute(new StubPlcContext(level, hostAbs), releaseArgs, out),
                "loc_release 应完成");
        helper.assertValueEqual(1, out.getInt("ok"), "释放应成功");

        out = new CompoundTag();
        count.execute(new StubPlcContext(level, hostAbs), countArgs, out);
        helper.assertValueEqual(1500L, out.getLong("available"), "释放后可用量恢复 1500");

        // loc_reserve + loc_commit 真正扣减库存
        out = new CompoundTag();
        reserve.execute(new StubPlcContext(level, hostAbs), reserveArgs, out);
        CompoundTag commitArgs = new CompoundTag();
        commitArgs.putString("UUID", out.getString("uuid"));
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocCommitCommand().execute(new StubPlcContext(level, hostAbs), commitArgs, out),
                "loc_commit 应完成");
        helper.assertValueEqual(1, out.getInt("ok"), "提交应成功");
        helper.assertValueEqual(100L, out.getLong("total"), "提交数量 100");
        helper.assertValueEqual("COMMITTED", out.getString("status"), "状态应为 COMMITTED");
        helper.assertValueEqual(1400L, storage.summary().count(Items.IRON_INGOT), "提交后铁扣减到 1400");
        helper.assertValueEqual(3, storage.index().occupied(), "扣减未清空托盘，仍占用 3 库位");

        // ControlPoint：PLC 读控制点（标签设备）
        helper.assertTrue(Math.abs(host.readControl("OCCUPIED") - 3.0) < 1e-9, "OCCUPIED=3");
        helper.assertTrue(Math.abs(host.readControl("FREE") - 125.0) < 1e-9, "FREE=125");
        helper.assertTrue(Math.abs(host.readControl("SLOTS") - 128.0) < 1e-9, "SLOTS=128");
        helper.assertTrue(Math.abs(host.readControl("TOTAL") - 1600.0) < 1e-9, "TOTAL=924+476+200=1600");
        helper.assertTrue(Math.abs(host.readControl("KINDS") - 2.0) < 1e-9, "KINDS=2");
        helper.assertTrue(Math.abs(host.readControl("COUNT:minecraft:iron_ingot") - 1400.0) < 1e-9,
                "COUNT:<item> 读汇总表");
        helper.assertTrue(Math.abs(host.readControl("COUNT:minecraft:diamond")) < 1e-9, "未登记物品为 0");
        helper.assertTrue(Math.abs(host.readControl("UNKNOWN_KEY")) < 1e-9, "未知键为 0");

        // 改标签后目录同步：旧标签失效，新标签可解析
        host.setLabel("rack-b");
        helper.assertTrue(directory.findByLabel("rack-a").isEmpty(), "旧标签应失效");
        helper.assertTrue(directory.findByLabel("rack-b").filter(hostAbs::equals).isPresent(),
                "新标签应指向同一控制器");
        CompoundTag renamedArgs = new CompoundTag();
        renamedArgs.putString("LABEL", "rack-b");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                summary.execute(new StubPlcContext(level, hostAbs), renamedArgs, out), "新标签应可解析");
        helper.assertValueEqual("rack-b", out.getString("label"), "回传新标签");

        // 不存在的标签 → FAILED + error
        CompoundTag missingLabel = new CompoundTag();
        missingLabel.putString("LABEL", "no-such-rack");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.FAILED,
                summary.execute(new StubPlcContext(level, hostAbs), missingLabel, out), "未知标签应失败");
        helper.assertTrue(out.getString("error").contains("找不到标签对应的仓库"),
                "错误信息应说明标签未找到，实际=" + out.getString("error"));

        // 料仓 ControlPoint：散料设施同样可按标签被 PLC 读控制点（DataLabeled / ControlPoint 接入）
        BlockPos siloRel = new BlockPos(4, 1, 2);
        helper.setBlock(siloRel, MiStorageBlocks.SILO.get());
        BlockPos siloAbs = helper.absolutePos(siloRel);
        helper.assertTrue(level.getBlockEntity(siloAbs) instanceof SiloBlockEntity, "料仓方块实体应存在");
        SiloBlockEntity silo = (SiloBlockEntity) level.getBlockEntity(siloAbs);
        silo.setLabel("silo-a");
        helper.assertValueEqual("silo-a", silo.label(), "料仓标签");
        helper.assertTrue(Math.abs(silo.readControl("ITEMS")) < 1e-9, "空仓 ITEMS=0");
        helper.assertTrue(Math.abs(silo.readControl("STACKS")) < 1e-9, "空仓 STACKS=0");
        helper.assertTrue(Math.abs(silo.readControl("JAMMED")) < 1e-9, "空仓未堵塞");
        helper.assertTrue(Math.abs(silo.readControl("CAPACITY") - silo.capacityItems()) < 1e-9,
                "CAPACITY 应与容量一致");
        helper.assertTrue(Math.abs(silo.readControl("UNKNOWN")) < 1e-9, "未知键为 0");

        helper.succeed();
    }
}
