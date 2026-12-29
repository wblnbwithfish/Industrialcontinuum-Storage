package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContainerInventoryHandleTest extends McTestBase {
    @Test
    void insertMergesIntoExistingStacksThenEmptySlots() {
        SimpleContainer container = new SimpleContainer(2);
        container.setItem(0, new ItemStack(Items.IRON_INGOT, 60));
        ContainerInventoryHandle handle = new ContainerInventoryHandle(container);

        ItemStack leftover = handle.insert(new ItemStack(Items.IRON_INGOT, 10), false);
        assertTrue(leftover.isEmpty(), "60 + 10 应全部放入");
        assertEquals(64, container.getItem(0).getCount(), "先并满同类堆到 64");
        assertEquals(6, container.getItem(1).getCount(), "余下 6 进空槽");

        ItemStack full = handle.insert(new ItemStack(Items.GOLD_INGOT, 1), false);
        assertEquals(1, full.getCount(), "容器已满应退回");
    }

    @Test
    void simulateDoesNotMutateContainer() {
        SimpleContainer container = new SimpleContainer(1);
        ContainerInventoryHandle handle = new ContainerInventoryHandle(container);
        ItemStack preview = handle.insert(new ItemStack(Items.SAND, 32), true);
        assertTrue(preview.isEmpty(), "模拟入库成功");
        assertTrue(container.isEmpty(), "模拟不改容器");
        assertTrue(handle.extract(s -> s.is(Items.SAND), 16, true).isEmpty(), "空容器模拟取货为空");
    }

    @Test
    void extractRespectsFilterAndMaxCount() {
        SimpleContainer container = new SimpleContainer(3);
        container.setItem(0, new ItemStack(Items.SAND, 20));
        container.setItem(1, new ItemStack(Items.GRAVEL, 5));
        container.setItem(2, new ItemStack(Items.SAND, 20));
        ContainerInventoryHandle handle = new ContainerInventoryHandle(container);

        ItemStack first = handle.extract(s -> s.is(Items.GRAVEL), 64, false);
        assertEquals(Items.GRAVEL, first.getItem(), "过滤只取砾石");
        assertEquals(5, first.getCount(), "整堆取出 5");
        assertTrue(container.getItem(1).isEmpty(), "砾石槽已清空");

        ItemStack sand = handle.extract(s -> s.is(Items.SAND), 25, false);
        assertEquals(Items.SAND, sand.getItem());
        assertEquals(25, sand.getCount(), "取满上限 25");
        assertEquals(15, container.getItem(0).getCount() + container.getItem(2).getCount(), "剩余 15 沙");
    }

    @Test
    void extractReturnsEmptyWhenFilterDoesNotMatch() {
        SimpleContainer container = new SimpleContainer(1);
        container.setItem(0, new ItemStack(Items.DIRT, 4));
        ContainerInventoryHandle handle = new ContainerInventoryHandle(container);
        assertTrue(handle.extract(s -> s.is(Items.SAND), 4, false).isEmpty(), "无匹配返回空");
        assertEquals(4, container.getItem(0).getCount(), "未匹配不改变容器");
    }

    @Test
    void insertRespectsItemMaxStackInEmptySlots() {
        SimpleContainer container = new SimpleContainer(2);
        ContainerInventoryHandle handle = new ContainerInventoryHandle(container);
        ItemStack leftover = handle.insert(new ItemStack(Items.ENDER_PEARL, 20), false);
        assertTrue(leftover.isEmpty(), "20 末影珍珠应放进 2 个空槽");
        assertEquals(16, container.getItem(0).getCount(), "空槽按物品上限 16 截断");
        assertEquals(4, container.getItem(1).getCount(), "余下 4 进第二槽");

        SimpleContainer preview = new SimpleContainer(1);
        ContainerInventoryHandle previewHandle = new ContainerInventoryHandle(preview);
        ItemStack left = previewHandle.insert(new ItemStack(Items.ENDER_PEARL, 20), true);
        assertEquals(4, left.getCount(), "模拟也应只算 16 容量");
        assertTrue(preview.isEmpty(), "模拟不改容器");
    }
}
