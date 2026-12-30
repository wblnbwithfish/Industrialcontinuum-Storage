package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * S2a：常压立式储罐 + 防火堤验收。
 *
 * <p>覆盖：FluidHandler 能力进出（单液、拒异液、抽出）；防火堤成环校验（同层与下一层、
 * 拆一块堤即失效、补回恢复）；无堤满罐溢流外泄落水、有堤被拦下不外泄；超压拒收；
 * ControlPoint 读控制点；存读档保留内容与围护状态。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class AtmTankGameTests {
    private static final String TEMPLATE = "empty";

    public AtmTankGameTests() {}

    private static AtmTankBlockEntity tankAt(GameTestHelper helper, BlockPos rel) {
        helper.setBlock(rel, MiStorageBlocks.ATM_TANK.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(helper.getLevel().getBlockEntity(abs) instanceof AtmTankBlockEntity,
                "常压罐方块实体应存在: " + abs);
        return (AtmTankBlockEntity) helper.getLevel().getBlockEntity(abs);
    }

    // ---------------- 1b. 桶交互（空桶装罐 / 流体桶倒入） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void atm_tank_bucket_interaction(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(3, 1, 3);
        AtmTankBlockEntity tank = tankAt(helper, rel);
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = level.getBlockState(abs);
        net.minecraft.world.entity.player.Player player =
                net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(abs),
                net.minecraft.core.Direction.UP, abs, false);

        // 水桶 → 倒入罐内 1000 mB，手里变空桶
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WATER_BUCKET));
        net.minecraft.world.ItemInteractionResult fill = state.useItemOn(
                player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND), level, player,
                net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(fill.consumesAction(), "水桶右键应触发桶交互");
        helper.assertTrue(player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND)
                .is(net.minecraft.world.item.Items.BUCKET), "水桶应变为空桶");
        helper.assertValueEqual(1000L, tank.tank().amount(), "罐内应进 1000 mB 水");
        helper.assertValueEqual(Fluids.WATER, tank.offer().fluid(), "罐内流体应为水");

        // 空桶 → 从罐内装回 1000 mB，手里变水桶
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BUCKET));
        net.minecraft.world.ItemInteractionResult drain = state.useItemOn(
                player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND), level, player,
                net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(drain.consumesAction(), "空桶右键应触发桶交互");
        helper.assertTrue(player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND)
                .is(net.minecraft.world.item.Items.WATER_BUCKET), "空桶应装成水桶");
        helper.assertValueEqual(0L, tank.tank().amount(), "罐内水应被抽出");

        // 非流体容器物品不拦截
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT));
        net.minecraft.world.ItemInteractionResult other = state.useItemOn(
                player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND), level, player,
                net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertFalse(other.consumesAction(), "非流体容器物品不应被桶交互拦截");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                net.minecraft.world.item.ItemStack.EMPTY);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void atm_tank_berm_overflow_and_capability(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // ---------- 1) 能力进出 / 单液 / 常压 / ControlPoint ----------
        BlockPos relTank = new BlockPos(3, 1, 3);
        AtmTankBlockEntity tank = tankAt(helper, relTank);
        BlockPos tankAbs = helper.absolutePos(relTank);
        long capacity = tank.tank().capacity();
        helper.assertTrue(capacity == 500_000L, "默认 500 m³ = 500000 mB，实际=" + capacity);
        helper.assertFalse(tank.tank().contained(), "无防火堤时不应判定围护");

        IFluidHandler handler = level.getCapability(Capabilities.FluidHandler.BLOCK, tankAbs, null);
        helper.assertTrue(handler != null, "应通过 Capabilities.FluidHandler.BLOCK 暴露流体能力");
        helper.assertValueEqual(1, handler.getTanks(), "单罐 1 个流体槽");
        helper.assertValueEqual((int) capacity, handler.getTankCapacity(0), "槽容量与罐容量一致");

        // 模拟填充不改状态
        int simulated = handler.fill(new FluidStack(Fluids.WATER, 4000), IFluidHandler.FluidAction.SIMULATE);
        helper.assertValueEqual(4000, simulated, "模拟填充应返回可收量");
        helper.assertValueEqual(0L, tank.tank().amount(), "模拟填充不改变存量");

        int filled = handler.fill(new FluidStack(Fluids.WATER, 4000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(4000, filled, "应注入 4000 mB 水");
        helper.assertValueEqual(4000L, tank.tank().amount(), "罐内存量 4000");
        helper.assertValueEqual(Fluids.WATER, handler.getFluidInTank(0).getFluid(), "槽内应为水");
        helper.assertValueEqual(4000, handler.getFluidInTank(0).getAmount(), "槽内 4000 mB");

        int lava = handler.fill(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(0, lava, "不同流体应拒收");
        helper.assertValueEqual(4000L, tank.tank().amount(), "拒收不改变存量");

        FluidStack drained = handler.drain(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(1000, drained.getAmount(), "应抽出 1000 mB 水");
        helper.assertValueEqual(Fluids.WATER, drained.getFluid(), "抽出的是水");
        helper.assertValueEqual(3000L, tank.tank().amount(), "抽出后剩 3000");
        helper.assertTrue(handler.drain(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE).isEmpty(),
                "抽不同流体应返回空");

        // 超压拒收（直接走 FluidEndpoint）
        long rating = tank.tank().pressureRatingPa();
        long over = tank.receive(new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT, rating + 1,
                TemperedFluid.DEFAULT_PURITY), false);
        helper.assertValueEqual(0L, over, "高于额定压力应拒收");
        helper.assertValueEqual(1L, tank.tank().overpressureRejects(), "应记一次超压");
        helper.assertValueEqual(3000L, tank.tank().amount(), "超压拒收不改变存量");

        // ControlPoint / 标签
        tank.setLabel("tank-a");
        helper.assertValueEqual("tank-a", tank.label(), "标签");
        helper.assertTrue(Math.abs(tank.readControl("AMOUNT") - 3000.0) < 1e-9, "AMOUNT=3000");
        helper.assertTrue(Math.abs(tank.readControl("CAPACITY") - capacity) < 1e-9, "CAPACITY=容量");
        helper.assertTrue(Math.abs(tank.readControl("CONTAINED")) < 1e-9, "无堤 CONTAINED=0");
        helper.assertTrue(Math.abs(tank.readControl("OVERPRESSURE") - 1.0) < 1e-9, "OVERPRESSURE=1");
        helper.assertTrue(tank.readControl("FILL") > 0.0, "FILL>0");

        // ---------- 2) 防火堤：同层成环 → 拆一块失效 → 补回恢复 ----------
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                helper.setBlock(relTank.offset(dx, 0, dz), MiStorageBlocks.BERM.get());
            }
        }
        helper.assertTrue(tank.tank().contained(), "同层 8 格堤环成环后应判定围护有效");
        helper.assertTrue(Math.abs(tank.readControl("CONTAINED") - 1.0) < 1e-9, "CONTAINED=1");

        BlockPos gapRel = relTank.offset(1, 0, 1);
        helper.setBlock(gapRel, Blocks.AIR.defaultBlockState());
        helper.assertFalse(tank.tank().contained(), "拆掉一块堤后围护应失效");
        helper.setBlock(gapRel, MiStorageBlocks.BERM.get());
        helper.assertTrue(tank.tank().contained(), "补回堤块后围护恢复");

        // ---------- 3) 有防火堤：满罐溢流被拦下，不外泄 ----------
        int overfilled = handler.fill(new FluidStack(Fluids.WATER, (int) capacity + 2000),
                IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual((int) capacity - 3000, overfilled, "剩余空间才收下");
        helper.assertValueEqual(capacity, tank.tank().amount(), "罐满");
        helper.assertValueEqual(5000L, tank.tank().overflowed(), "原有 3000 + 超量 2000 共溢流 5000");
        helper.assertValueEqual(0L, tank.tank().spilled(), "有防火堤不外泄");
        helper.assertValueEqual(5000L, tank.tank().containedSpills(), "溢流被防火堤拦下");

        // ---------- 4) 无防火堤：满罐溢流外泄到周围空气（放在 y=5，避免跨出 1..5 水平边界） ----------
        BlockPos relOpen = new BlockPos(3, 5, 3);
        AtmTankBlockEntity open = tankAt(helper, relOpen);
        BlockPos openAbs = helper.absolutePos(relOpen);
        IFluidHandler openHandler = level.getCapability(Capabilities.FluidHandler.BLOCK, openAbs, null);
        helper.assertTrue(openHandler != null, "无堤罐也应暴露流体能力");
        int acceptedOpen = openHandler.fill(new FluidStack(Fluids.WATER, (int) capacity + 2000),
                IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual((int) capacity, acceptedOpen, "无堤罐收满容量");
        helper.assertValueEqual(2000L, open.tank().overflowed(), "无堤溢流 2000");
        helper.assertValueEqual(0L, open.tank().spilled(), "外泄已落到世界后清账");
        helper.assertValueEqual(0L, open.tank().containedSpills(), "无堤不计拦截");

        int waterBlocks = 0;
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockState state = level.getBlockState(openAbs.offset(dx, dy, dz));
                    if (state.getFluidState().is(Fluids.WATER)) {
                        waterBlocks++;
                    }
                }
            }
        }
        helper.assertTrue(waterBlocks >= 1, "无防火堤溢流应把水落到罐周围空气中，实际水格=" + waterBlocks);

        // ---------- 5) 堤砌在下一层（y-1）也能识别（放在 y=10，避免与 y=1/5 碰撞） ----------
        BlockPos relLow = new BlockPos(3, 10, 3);
        AtmTankBlockEntity low = tankAt(helper, relLow);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                helper.setBlock(relLow.offset(dx, -1, dz), MiStorageBlocks.BERM.get());
            }
        }
        helper.assertTrue(low.tank().contained(), "堤砌在储罐下一层（地面）也应判定围护有效");

        // ---------- 6) 存读档保留内容 / 标签 / 围护状态 ----------
        CompoundTag saved = tank.saveWithFullMetadata(level.registryAccess());
        AtmTankBlockEntity copy = new AtmTankBlockEntity(tankAbs, MiStorageBlocks.ATM_TANK.get().defaultBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        helper.assertValueEqual("tank-a", copy.label(), "读档保留标签");
        helper.assertValueEqual(capacity, copy.tank().amount(), "读档保留存量");
        helper.assertValueEqual(Fluids.WATER, copy.tank().stored().fluid(), "读档保留流体种类");
        helper.assertTrue(copy.tank().contained(), "读档保留围护状态");
        helper.assertValueEqual(5000L, copy.tank().overflowed(), "读档保留溢流统计");

        // 存档存量超过当前容量（如配置调小）读档：保留全部存量、只出不进
        CompoundTag overTag = new CompoundTag();
        CompoundTag innerTank = new CompoundTag();
        innerTank.putString("fluid", "minecraft:water");
        innerTank.putLong("amount", capacity + 5000);
        overTag.put("tank", innerTank);
        AtmTankBlockEntity overTank = new AtmTankBlockEntity(tankAbs,
                MiStorageBlocks.ATM_TANK.get().defaultBlockState());
        overTank.loadWithComponents(overTag, level.registryAccess());
        helper.assertValueEqual(capacity + 5000, overTank.tank().amount(), "超容量存档读档保留全部存量");
        helper.assertValueEqual(0L, overTank.receive(new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                rating, TemperedFluid.DEFAULT_PURITY), false), "超容量期间拒收新料");
        helper.assertValueEqual(capacity + 5000, overTank.tank().drain(capacity + 5000, false).amount(),
                "超容量存量可全部抽出");

        // 清理罐内余液与外泄水源，避免区格回收时触发拆罐泄漏
        tank.tank().drain(capacity, false);
        open.tank().drain(capacity, false);
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos pRel = relOpen.offset(dx, dy, dz);
                    if (level.getBlockState(helper.absolutePos(pRel)).getFluidState().is(Fluids.WATER)) {
                        helper.setBlock(pRel, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void atm_tank_rejection_and_contained_overflow_mark_changed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos relTank = new BlockPos(2, 1, 2);
        AtmTankBlockEntity tank = tankAt(helper, relTank);
        BlockPos abs = helper.absolutePos(relTank);
        net.minecraft.world.level.chunk.ChunkAccess chunk = level.getChunkAt(abs);
        long rating = tank.tank().pressureRatingPa();

        // 超压拒收：接收量为 0 但超压计数变化，应置脏（否则计数不落盘）
        chunk.setUnsaved(false);
        helper.assertValueEqual(0L, tank.receive(new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                rating + 1, TemperedFluid.DEFAULT_PURITY), false), "超压拒收");
        helper.assertTrue(chunk.isUnsaved(), "超压拒收计数变化应标记区块待保存");

        // 有防火堤时满罐溢流：存量不变、spilled 为 0，但 overflowed/containedSpills 变化，应置脏
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                helper.setBlock(relTank.offset(dx, 0, dz), MiStorageBlocks.BERM.get());
            }
        }
        long capacity = tank.tank().capacity();
        helper.assertValueEqual(capacity, tank.receive(new TemperedFluid(Fluids.WATER, capacity,
                Temperature.AMBIENT, rating, TemperedFluid.DEFAULT_PURITY), false), "先灌满");
        chunk.setUnsaved(false);
        helper.assertValueEqual(0L, tank.receive(new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                rating, TemperedFluid.DEFAULT_PURITY), false), "满罐后溢流拒收");
        helper.assertValueEqual(1000L, tank.tank().containedSpills(), "溢流被防火堤拦下");
        helper.assertTrue(chunk.isUnsaved(), "满罐溢流计数变化应标记区块待保存");
        tank.tank().drain(capacity, false);
        helper.succeed();
    }
}
