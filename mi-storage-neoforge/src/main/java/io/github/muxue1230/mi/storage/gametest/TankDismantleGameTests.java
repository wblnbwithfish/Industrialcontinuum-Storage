package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.logic.SphereTank;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 四类储罐拆除清理验收（mi-api 0.9.0 {@code TankDropSink}）：
 * <ul>
 *   <li>液体罐（常压罐 / 低温罐 / 球罐含未成型 pending-NBT）生存拆除外泄至多 8 格流体源并清空；</li>
 *   <li>气柜生存拆除直接放散、不在世界放置液体方块；</li>
 *   <li>四类储罐创造拆除均不外泄流体。</li>
 * </ul>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class TankDismantleGameTests {
    private static final String TEMPLATE = "empty";

    public TankDismantleGameTests() {}

    private static void breakAsPlayer(GameTestHelper helper, BlockPos rel, Player player) {
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = level.getBlockState(abs);
        state.getBlock().playerWillDestroy(level, abs, state, player);
        level.removeBlock(abs, false);
    }

    private static int countWaterAround(ServerLevel level, BlockPos centerAbs) {
        int count = 0;
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockState state = level.getBlockState(centerAbs.offset(dx, dy, dz));
                    if (state.getFluidState().is(Fluids.WATER) && state.getFluidState().isSource()) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    private static void clearArea(GameTestHelper helper, BlockPos centerRel) {
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    helper.setBlock(centerRel.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static CompoundTag pendingSphereTag(ServerLevel level, long amountMb) {
        SphereTank temp = new SphereTank(Math.max(10_000L, amountMb));
        temp.receive(new TemperedFluid(Fluids.WATER, amountMb, Temperature.AMBIENT,
                Units.ATMOSPHERE_PA, TemperedFluid.DEFAULT_PURITY), false);
        CompoundTag root = new CompoundTag();
        root.put("tank", temp.save());
        return root;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void liquid_tanks_survival_break_spills_fluid_and_clears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(3, 2, 3);
        BlockPos abs = helper.absolutePos(rel);
        Player survival = helper.makeMockPlayer(GameType.SURVIVAL);
        survival.getAbilities().instabuild = false;
        helper.assertFalse(survival.isCreative(), "mock 玩家不应是创造模式");

        try {
            // 1. 常压储罐 3500 mB → 3 格水源并清空
            helper.setBlock(rel, MiStorageBlocks.ATM_TANK.get());
            AtmTankBlockEntity atm = (AtmTankBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(atm != null, "常压罐方块实体应存在");
            helper.assertValueEqual(3500L, atm.receive(new TemperedFluid(Fluids.WATER, 3500L,
                    Temperature.AMBIENT, Units.ATMOSPHERE_PA, TemperedFluid.DEFAULT_PURITY), false),
                    "常压罐入水 3500 mB");
            breakAsPlayer(helper, rel, survival);
            helper.assertTrue(atm.tank().isEmpty(), "拆罐后常压罐应清空");
            helper.assertValueEqual(3, countWaterAround(level, abs), "3500 mB 应外泄 3 格水源");
            helper.assertFalse(atm.dropContents(level, abs), "重复 dropContents 不得再次外泄");
            clearArea(helper, rel);

            // 2. 常压储罐 12000 mB → 上限 8 格水源
            helper.setBlock(rel, MiStorageBlocks.ATM_TANK.get());
            AtmTankBlockEntity atmCapped = (AtmTankBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(atmCapped != null, "常压罐方块实体应存在");
            atmCapped.receive(new TemperedFluid(Fluids.WATER, 12_000L,
                    Temperature.AMBIENT, Units.ATMOSPHERE_PA, TemperedFluid.DEFAULT_PURITY), false);
            breakAsPlayer(helper, rel, survival);
            helper.assertTrue(atmCapped.tank().isEmpty(), "拆罐后常压罐应清空");
            helper.assertValueEqual(8, countWaterAround(level, abs), "12000 mB 应封顶外泄 8 格水源");
            clearArea(helper, rel);

            // 3. 常压储罐不足 1000 mB（800 mB）→ 0 格水源但罐仍清空
            helper.setBlock(rel, MiStorageBlocks.ATM_TANK.get());
            AtmTankBlockEntity atmRemainder = (AtmTankBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(atmRemainder != null, "常压罐方块实体应存在");
            atmRemainder.receive(new TemperedFluid(Fluids.WATER, 800L,
                    Temperature.AMBIENT, Units.ATMOSPHERE_PA, TemperedFluid.DEFAULT_PURITY), false);
            breakAsPlayer(helper, rel, survival);
            helper.assertTrue(atmRemainder.tank().isEmpty(), "不足 1000 mB 拆罐后仍应清空");
            helper.assertValueEqual(0, countWaterAround(level, abs), "不足 1000 mB 余量不落水源方块");
            clearArea(helper, rel);

            // 4. 低温储罐 2500 mB → 2 格水源并清空
            helper.setBlock(rel, MiStorageBlocks.CRYO_TANK.get());
            CryoTankBlockEntity cryo = (CryoTankBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(cryo != null, "低温罐方块实体应存在");
            helper.assertValueEqual(2500L, cryo.receive(new TemperedFluid(Fluids.WATER, 2500L,
                    Temperature.ofCelsius(-196.0), Units.ATMOSPHERE_PA, TemperedFluid.DEFAULT_PURITY), false),
                    "低温罐入水 2500 mB");
            breakAsPlayer(helper, rel, survival);
            helper.assertTrue(cryo.tank().isEmpty(), "拆罐后低温罐应清空");
            helper.assertValueEqual(2, countWaterAround(level, abs), "2500 mB 应外泄 2 格水源");
            clearArea(helper, rel);

            // 5. 球罐未成型 pending-NBT（4200 mB）→ 4 格水源并清 pending
            helper.setBlock(rel, MiStorageBlocks.SPHERE_TANK.get());
            SphereTankBlockEntity sphere = (SphereTankBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(sphere != null, "球罐方块实体应存在");
            sphere.loadWithComponents(pendingSphereTag(level, 4200L), level.registryAccess());
            helper.assertFalse(sphere.formed(), "无球壳时不成型");
            helper.assertTrue(sphere.tank() == null, "未成型读档应处于 pending 状态");
            breakAsPlayer(helper, rel, survival);
            helper.assertValueEqual(4, countWaterAround(level, abs), "pending-NBT 4200 mB 应外泄 4 格水源");
            helper.assertFalse(sphere.dropContents(level, abs), "pending 已清，重复 dropContents 返回 false");
            CompoundTag afterBreak = sphere.saveWithoutMetadata(level.registryAccess());
            helper.assertFalse(afterBreak.contains("tank"), "拆罐后 pending NBT 应已被清除");
        } finally {
            clearArea(helper, rel);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void gas_holder_survival_break_vents_without_fluid_flood(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(3, 2, 3);
        BlockPos abs = helper.absolutePos(rel);
        Player survival = helper.makeMockPlayer(GameType.SURVIVAL);
        survival.getAbilities().instabuild = false;

        try {
            helper.setBlock(rel, MiStorageBlocks.GAS_HOLDER.get());
            GasHolderBlockEntity holder = (GasHolderBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(holder != null, "气柜方块实体应存在");
            long pressure = holder.holder().holderPressurePa();
            helper.assertValueEqual(5000L, holder.receive(new TemperedFluid(Fluids.WATER, 5000L,
                    Temperature.AMBIENT, pressure, TemperedFluid.DEFAULT_PURITY), false), "气柜入气 5000 mB");

            breakAsPlayer(helper, rel, survival);
            helper.assertTrue(holder.holder().isEmpty(), "拆气柜后存量应清空");
            helper.assertValueEqual(0, countWaterAround(level, abs), "气柜拆除不得在世界放液体方块");
        } finally {
            clearArea(helper, rel);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void creative_break_zero_spill_for_all_four_tanks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(3, 2, 3);
        BlockPos abs = helper.absolutePos(rel);
        Player creative = helper.makeMockPlayer(GameType.CREATIVE);
        creative.getAbilities().instabuild = true;
        helper.assertTrue(creative.isCreative(), "mock 玩家应为创造模式");

        try {
            // 1. 常压罐
            helper.setBlock(rel, MiStorageBlocks.ATM_TANK.get());
            AtmTankBlockEntity atm = (AtmTankBlockEntity) level.getBlockEntity(abs);
            atm.receive(new TemperedFluid(Fluids.WATER, 5000L, Temperature.AMBIENT,
                    Units.ATMOSPHERE_PA, TemperedFluid.DEFAULT_PURITY), false);
            breakAsPlayer(helper, rel, creative);
            helper.assertValueEqual(0, countWaterAround(level, abs), "创造破坏常压罐不得外泄");
            helper.assertFalse(atm.dropContents(level, abs), "创造破坏已标记 contentsDropped");
            clearArea(helper, rel);

            // 2. 低温罐
            helper.setBlock(rel, MiStorageBlocks.CRYO_TANK.get());
            CryoTankBlockEntity cryo = (CryoTankBlockEntity) level.getBlockEntity(abs);
            cryo.receive(new TemperedFluid(Fluids.WATER, 5000L, Temperature.ofCelsius(-196.0),
                    Units.ATMOSPHERE_PA, TemperedFluid.DEFAULT_PURITY), false);
            breakAsPlayer(helper, rel, creative);
            helper.assertValueEqual(0, countWaterAround(level, abs), "创造破坏低温罐不得外泄");
            helper.assertFalse(cryo.dropContents(level, abs), "创造破坏已标记 contentsDropped");
            clearArea(helper, rel);

            // 3. 气柜
            helper.setBlock(rel, MiStorageBlocks.GAS_HOLDER.get());
            GasHolderBlockEntity holder = (GasHolderBlockEntity) level.getBlockEntity(abs);
            holder.receive(new TemperedFluid(Fluids.WATER, 5000L, Temperature.AMBIENT,
                    holder.holder().holderPressurePa(), TemperedFluid.DEFAULT_PURITY), false);
            breakAsPlayer(helper, rel, creative);
            helper.assertValueEqual(0, countWaterAround(level, abs), "创造破坏气柜不得放液体");
            helper.assertFalse(holder.dropContents(level, abs), "创造破坏已标记 contentsDropped");
            clearArea(helper, rel);

            // 4. 球罐（pending-NBT）
            helper.setBlock(rel, MiStorageBlocks.SPHERE_TANK.get());
            SphereTankBlockEntity sphere = (SphereTankBlockEntity) level.getBlockEntity(abs);
            sphere.loadWithComponents(pendingSphereTag(level, 5000L), level.registryAccess());
            breakAsPlayer(helper, rel, creative);
            helper.assertValueEqual(0, countWaterAround(level, abs), "创造破坏球罐不得外泄");
            helper.assertFalse(sphere.dropContents(level, abs), "创造破坏已标记 contentsDropped");
        } finally {
            clearArea(helper, rel);
        }
        helper.succeed();
    }
}
