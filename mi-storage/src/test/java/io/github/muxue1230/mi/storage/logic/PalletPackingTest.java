package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 码垛/拆垛纯逻辑（PalletPacking）单测：容量常量 / 散件判定 / 扣除与分配 / 守恒。 */
class PalletPackingTest extends McTestBase {

    private static List<ItemStack> slots(ItemStack... stacks) {
        return new ArrayList<>(Arrays.asList(stacks));
    }

    @Test
    void capacityIsSixteenStacks() {
        assertEquals(16, PalletPacking.PALLET_STACKS);
        assertEquals(64, PalletPacking.STACK_SIZE);
        assertEquals(1024, PalletPacking.PALLET_CAPACITY);
        assertFalse(PalletPacking.isFullPallet(1023));
        assertTrue(PalletPacking.isFullPallet(1024));
        assertTrue(PalletPacking.isFullPallet(1025));
    }

    @Test
    void onlyStandardStackableItemsAreLoose() {
        assertTrue(PalletPacking.isLooseStackable(new ItemStack(Items.IRON_INGOT, 64)));
        assertFalse(PalletPacking.isLooseStackable(ItemStack.EMPTY));
        assertFalse(PalletPacking.isLooseStackable(null));
        assertFalse(PalletPacking.isLooseStackable(new ItemStack(Items.IRON_SWORD)), "不可堆叠物品不能码垛");
        assertFalse(PalletPacking.isLooseStackable(new ItemStack(Items.ENDER_PEARL)), "16 堆叠物品不是标准 64 堆叠");
        ItemStack renamed = new ItemStack(Items.IRON_INGOT, 16);
        renamed.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("Custom"));
        assertFalse(PalletPacking.isLooseStackable(renamed), "带自定义组件的物品不能作为散件码垛（防组件丢失）");
    }

    @Test
    void looseItemAndCountsIgnoreEmptySlots() {
        List<ItemStack> slots = slots(
                ItemStack.EMPTY,
                new ItemStack(Items.GOLD_INGOT, 30),
                new ItemStack(Items.GOLD_INGOT, 64),
                new ItemStack(Items.COPPER_INGOT, 5));
        assertEquals(Items.GOLD_INGOT, PalletPacking.looseItem(slots));
        assertEquals(99L, PalletPacking.looseCount(slots));
        assertEquals(94L, PalletPacking.countOf(slots, Items.GOLD_INGOT));
        assertEquals(5L, PalletPacking.countOf(slots, Items.COPPER_INGOT));
        assertEquals(0L, PalletPacking.countOf(slots, Items.IRON_INGOT));
        assertNull(PalletPacking.looseItem(slots(ItemStack.EMPTY, ItemStack.EMPTY)));
    }

    @Test
    void consumeLooseTakesOnlyRequestedItemFromFront() {
        List<ItemStack> slots = slots(
                new ItemStack(Items.IRON_INGOT, 40),
                new ItemStack(Items.GOLD_INGOT, 64),
                new ItemStack(Items.IRON_INGOT, 64),
                new ItemStack(Items.IRON_INGOT, 64));
        int consumed = PalletPacking.consumeLoose(slots, Items.IRON_INGOT, 104);
        assertEquals(104, consumed, "40 + 64 = 104，跳过金锭");
        assertTrue(slots.get(0).isEmpty(), "第一槽被取空");
        assertEquals(64, slots.get(1).getCount(), "金锭不动");
        assertTrue(slots.get(2).isEmpty(), "第三槽被取空");
        assertEquals(64, slots.get(3).getCount(), "第四槽原样保留");

        assertEquals(0, PalletPacking.consumeLoose(slots, Items.DIAMOND, 10), "没有该物品时扣 0");
        assertEquals(0, PalletPacking.consumeLoose(slots, Items.IRON_INGOT, 0), "扣 0");
    }

    @Test
    void distributeLooseFillsExistingStacksThenEmptySlotsAndReportsActualMoved() {
        List<ItemStack> slots = slots(
                new ItemStack(Items.IRON_INGOT, 60),
                ItemStack.EMPTY,
                new ItemStack(Items.GOLD_INGOT, 10));
        int moved = PalletPacking.distributeLoose(slots, Items.IRON_INGOT, 200);
        assertEquals(68, moved, "只有槽0(补4)和槽1(64)可用，槽2是金锭不混装");
        assertEquals(64, slots.get(0).getCount(), "先补满同类堆：+4");
        assertEquals(64, slots.get(1).getCount(), "再填空槽：+64");
        assertEquals(10, slots.get(2).getCount(), "异种槽不动");
        assertEquals(132, 200 - moved, "剩余留在托盘记录里");
    }

    @Test
    void distributeLooseConservesAcrossSlots() {
        List<ItemStack> slots = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            slots.add(ItemStack.EMPTY);
        }
        int moved = PalletPacking.distributeLoose(slots, Items.GOLD_INGOT, 1024);
        assertEquals(1024, moved);
        assertEquals(1024L, PalletPacking.looseCount(slots), "分配后散件总数守恒");
        for (ItemStack stack : slots) {
            assertEquals(64, stack.getCount(), "16 槽各 64");
        }
        assertEquals(0, PalletPacking.distributeLoose(slots, Items.GOLD_INGOT, 10), "满槽放不下");
    }
}
