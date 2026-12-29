package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * 战利品表：每个可放置方块破坏后都应掉出自身方块物品。
 *
 * <p>此前 data 下没有任何 loot_table JSON，方块默认战利品表键
 * {@code mi_storage:blocks/<name>} 查不到 → 除托盘/物料笼（PalletBlock.getDrops 自定义）外，
 * 挖掉任何机器/货架/输送线都**不掉落方块物品**（直接蒸发）。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class LootTableGameTests {
    private static final String TEMPLATE = "empty";

    public LootTableGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void all_storage_blocks_drop_themselves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // 选偏一点的格：1x1 模板并行间距 6，rel(2,2,2) 会撞上左侧邻居的 rel(8,2,2)，
        // rel(5,5,5) 对应邻居的 rel(11,5,5)/(-1,5,5)，几乎不会被其它用例占用
        BlockPos rel = new BlockPos(5, 5, 5);
        int checked = 0;
        for (var entry : MiStorageBlocks.BLOCKS.getEntries()) {
            Block block = entry.get();
            if (block == MiStorageBlocks.PALLET.get() || block == MiStorageBlocks.CAGE.get()) {
                continue; // 自定义掉落走 PalletBlock.getDrops，另有专门用例
            }
            helper.setBlock(rel, Blocks.AIR.defaultBlockState());
            helper.setBlock(rel, block.defaultBlockState());
            BlockPos abs = helper.absolutePos(rel);
            // 清掉该位置附近可能残留的掉落物，避免干扰断言
            level.getEntitiesOfClass(ItemEntity.class, new AABB(abs).inflate(2.0)).forEach(Entity::discard);

            helper.assertTrue(level.destroyBlock(abs, true), block + " 应能被破坏");
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                    new AABB(abs).inflate(2.0), Entity::isAlive);
            Item expected = block.asItem();
            boolean found = drops.stream().anyMatch(e -> e.getItem().is(expected));
            helper.assertTrue(found, block + " 破坏后应掉出自身方块物品（实际掉落: "
                    + drops.stream().map(e -> e.getItem().toString()).toList() + "）");
            drops.forEach(Entity::discard);
            checked++;
        }
        helper.assertTrue(checked >= 30, "应检查到全部模组方块（实际 " + checked + "）");
        helper.succeed();
    }

    /** 全部模组方块都带 mineable 标签，且对应工具确实获得挖掘提速（否则挖机器极慢）。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void all_storage_blocks_have_mining_tool_tag(GameTestHelper helper) {
        int checked = 0;
        for (var entry : MiStorageBlocks.BLOCKS.getEntries()) {
            Block block = entry.get();
            var state = block.defaultBlockState();
            boolean pickaxe = state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE);
            boolean axe = state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE);
            helper.assertTrue(pickaxe || axe, block + " 应带挖掘工具标签（mineable/pickaxe 或 mineable/axe）");
            ItemStack tool = new ItemStack(pickaxe ? Items.IRON_PICKAXE : Items.IRON_AXE);
            helper.assertTrue(tool.getDestroySpeed(state) > 1.0F,
                    block + " 用对应工具挖掘应提速（实际 " + tool.getDestroySpeed(state) + "）");
            checked++;
        }
        helper.assertTrue(checked >= 30, "应检查到全部模组方块（实际 " + checked + "）");
        helper.succeed();
    }
}
