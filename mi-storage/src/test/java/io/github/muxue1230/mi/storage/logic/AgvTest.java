package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgvTest extends McTestBase {
    private static List<int[]> route(int[]... points) {
        return List.of(points);
    }

    @Test
    void lShapedRouteMovesOneCellPerTickAndFinishesIdle() {
        Agv agv = new Agv(0, 0);
        agv.assignRoute(route(new int[]{0, 2}, new int[]{3, 2}));
        assertTrue(agv.moving(), "下达路线后进入 MOVING");
        assertEquals(2, agv.stepsRemaining(), "到首航点 (0,2) 剩余 2 步");

        assertTrue(agv.tick());
        assertEquals(0, agv.x());
        assertEquals(1, agv.z(), "先沿 z 走到 (0,1)");
        assertEquals(1, agv.stepsRemaining(), "到首航点 (0,2) 还剩 1 步");

        agv.tick(); // (0,2) 到达首航点 → 切下一航点 (3,2)，剩余 3
        assertEquals(0, agv.x());
        assertEquals(2, agv.z());
        assertEquals(1, agv.routeIndex(), "到达首航点后切到下一航点");
        assertEquals(3, agv.stepsRemaining());

        for (int i = 0; i < 3; i++) {
            assertTrue(agv.tick());
        }
        assertEquals(3, agv.x(), "沿 x 到 (3,2)");
        assertEquals(2, agv.z());
        assertFalse(agv.moving(), "走完路线回到 IDLE");
        assertEquals(0, agv.routeSize(), "完成后清空路线");
        assertFalse(agv.tick(), "IDLE 时 tick 不移动");
    }

    @Test
    void routeValidationRejectsEmptyDiagonalAndUnalignedStart() {
        Agv agv = new Agv(0, 0);
        assertThrows(IllegalArgumentException.class, () -> agv.assignRoute(route()), "空路线拒绝");
        assertThrows(IllegalArgumentException.class, () -> agv.assignRoute(null), "null 路线拒绝");
        assertThrows(IllegalArgumentException.class,
                () -> agv.assignRoute(route(new int[]{1, 1})), "首航点既不共 x 也不共 z 拒绝");
        assertThrows(IllegalArgumentException.class,
                () -> agv.assignRoute(route(new int[]{0, 2}, new int[]{3, 5})), "斜向段拒绝");
        assertFalse(agv.moving(), "拒绝后保持 IDLE");
    }

    @Test
    void routeStartingAtCurrentPositionAdvancesToNextWaypoint() {
        Agv agv = new Agv(2, 2);
        agv.assignRoute(route(new int[]{2, 2}, new int[]{2, 5}));
        assertTrue(agv.moving());
        assertEquals(1, agv.routeIndex(), "起点航点零距离 → 直接切到下一航点");
        assertEquals(3, agv.stepsRemaining());
        for (int i = 0; i < 3; i++) {
            agv.tick();
        }
        assertEquals(5, agv.z());
        assertFalse(agv.moving());
    }

    @Test
    void reassignRouteMidwayOverridesOldRoute() {
        Agv agv = new Agv(0, 0);
        agv.assignRoute(route(new int[]{10, 0}));
        agv.tick();
        agv.tick();
        assertEquals(2, agv.x());
        agv.assignRoute(route(new int[]{2, 4}));
        assertEquals(4, agv.stepsRemaining(), "新路线从当前位置 (2,0) 到 (2,4)");
        for (int i = 0; i < 4; i++) {
            agv.tick();
        }
        assertEquals(2, agv.x());
        assertEquals(4, agv.z());
        assertFalse(agv.moving());
    }

    @Test
    void cargoOnlyTransfersWhenIdleAndRespectsCapacity() {
        Agv agv = new Agv(0, 0);
        assertTrue(agv.load(new ItemStack(Items.SAND, 10), false).isEmpty(), "停稳可装货");
        assertEquals(10, agv.cargo().getCount());

        agv.assignRoute(route(new int[]{5, 0}));
        agv.tick();
        assertEquals(5, agv.load(new ItemStack(Items.GRAVEL, 5), false).getCount(),
                "行驶中拒装（返回原堆 5）");
        assertTrue(agv.unload(5, false).isEmpty(), "行驶中拒卸");
        assertEquals(10, agv.cargo().getCount());

        // 走完路线停稳
        for (int i = 0; i < 10; i++) {
            agv.tick();
        }
        assertFalse(agv.moving());
        assertEquals(5, agv.load(new ItemStack(Items.GRAVEL, 5), false).getCount(),
                "载货单堆单物品：异种物品拒装");
        ItemStack leftover = agv.load(new ItemStack(Items.SAND, 60), false);
        assertEquals(6, leftover.getCount(), "容量 64：已有 10，再装 54，剩 6");
        assertEquals(64, agv.cargo().getCount());

        ItemStack preview = agv.unload(10, true);
        assertEquals(10, preview.getCount(), "模拟卸货");
        assertEquals(64, agv.cargo().getCount());
        assertEquals(20, agv.unload(20, false).getCount());
        assertEquals(44, agv.cargo().getCount());
        assertEquals(44, agv.unload(100, false).getCount());
        assertTrue(agv.cargoEmpty());
    }

    @Test
    void cargoRespectsItemMaxStackForNon64Items() {
        Agv agv = new Agv(0, 0);
        ItemStack leftover = agv.load(new ItemStack(Items.ENDER_PEARL, 64), false);
        assertEquals(48, leftover.getCount(), "末影珍珠单堆上限 16，只能装 16 剩 48");
        assertEquals(16, agv.cargo().getCount());
        assertEquals(16, agv.unload(64, false).getCount(), "卸货不超过物品单堆上限");
        assertTrue(agv.cargoEmpty());

        HolderLookup.Provider registries = net.minecraft.core.RegistryAccess.EMPTY;
        CompoundTag saved = new CompoundTag();
        saved.put("cargo", new ItemStack(Items.ENDER_PEARL, 64).save(registries));
        Agv loaded = new Agv(0, 0);
        loaded.load(saved, registries);
        assertEquals(16, loaded.cargo().getCount(), "读档超堆按物品堆叠上限截断");
    }

    @Test
    void saveLoadRoundTripsMidRouteWithCargo() {
        Agv agv = new Agv(1, 3);
        agv.load(new ItemStack(Items.IRON_INGOT, 12), false);
        agv.assignRoute(route(new int[]{1, 6}, new int[]{4, 6}));
        agv.tick();
        agv.tick();
        agv.tick();
        assertEquals(1, agv.x());
        assertEquals(6, agv.z());
        assertEquals(1, agv.routeIndex());
        assertEquals(3, agv.stepsRemaining());

        HolderLookup.Provider registries = net.minecraft.core.RegistryAccess.EMPTY;
        CompoundTag saved = agv.save(registries);
        Agv loaded = new Agv(0, 0);
        loaded.load(saved, registries);
        assertEquals(1, loaded.x());
        assertEquals(6, loaded.z());
        assertTrue(loaded.moving(), "读档恢复 MOVING");
        assertEquals(1, loaded.routeIndex());
        assertEquals(3, loaded.stepsRemaining());
        assertEquals(12, loaded.cargo().getCount(), "读档保留载货");
        assertEquals(Items.IRON_INGOT, loaded.cargo().getItem());

        for (int i = 0; i < 3; i++) {
            loaded.tick();
        }
        assertEquals(4, loaded.x());
        assertEquals(6, loaded.z());
        assertFalse(loaded.moving());
    }

    @Test
    void positionResetClearsRouteKeepsCargo() {
        Agv agv = new Agv(0, 0);
        agv.load(new ItemStack(Items.DIRT, 3), false);
        agv.assignRoute(route(new int[]{5, 0}));
        agv.tick();
        agv.setPosition(10, 10);
        assertFalse(agv.moving());
        assertEquals(0, agv.routeSize());
        assertEquals(10, agv.x());
        assertEquals(10, agv.z());
        assertEquals(3, agv.cargo().getCount(), "定位保留载货");
    }

    @Test
    void drainCargoForDropConservesCargoEvenWhileMoving() {
        Agv agv = new Agv(0, 0);
        assertTrue(agv.drainCargoForDrop().isEmpty(), "空车排空返回 EMPTY");
        agv.load(new ItemStack(Items.IRON_INGOT, 24), false);
        agv.assignRoute(route(new int[]{5, 0}));
        agv.tick();
        assertTrue(agv.moving(), "处于行驶中");
        assertTrue(agv.unload(64, false).isEmpty(), "普通卸货在行驶中仍被拒绝");

        ItemStack dropped = agv.drainCargoForDrop();
        assertEquals(24, dropped.getCount(), "拆除排空在行驶中仍应守恒取出全部载货");
        assertEquals(Items.IRON_INGOT, dropped.getItem());
        assertTrue(agv.cargoEmpty(), "排空后载货清零");
        assertTrue(agv.drainCargoForDrop().isEmpty(), "重复排空不再返回物品");
    }
}
