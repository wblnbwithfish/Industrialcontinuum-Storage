package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** WP4 Step0：托盘掉落语义（创造不掉、生存掉一次、爆炸掉一次，UUID 保持一致）。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class PalletGameTests {
    private static final String TEMPLATE = "empty";

    /** 放置托盘方块并通过 PalletRegistry 播种一个真实记录（不是手写 UUID）。 */
    private static UUID seedPallet(GameTestHelper helper, BlockPos pos) {
        ServerLevel level = helper.getLevel();
        // 跨运行持久化的旧托盘方块实体可能已带 dropped=true：先清成空气再放，确保拿到全新的 BE
        helper.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.setBlock(pos, MiStorageBlocks.PALLET.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(pos);

        PalletBlockEntity be = level.getBlockEntity(abs) instanceof PalletBlockEntity p ? p : null;
        helper.assertTrue(be != null, "托盘方块实体应存在");
        helper.assertTrue(be.palletId() == null, "刚放置的托盘还不应有 palletId");

        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 64, null);
        be.setPalletId(id);
        helper.assertTrue(be.palletId() != null, "BE 应已播种 palletId");
        helper.assertValueEqual(id, be.palletId(), "播种的 UUID 应一致");
        return id;
    }

    private static List<ItemEntity> palletsNear(GameTestHelper helper, BlockPos relative) {
        AABB box = new AABB(helper.absolutePos(relative)).inflate(4.0);
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, box,
                e -> e.getItem().is(MiStorageBlocks.PALLET_ITEM.get()));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void pallet_creative_no_drop(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        UUID id = seedPallet(helper, pos);

        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(pos);
        BlockState state = level.getBlockState(abs);
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        player.getAbilities().instabuild = true;
        helper.assertTrue(player.isCreative(), "mock 玩家应为创造模式");

        state.getBlock().playerWillDestroy(level, abs, state, player);
        level.removeBlock(abs, false);

        helper.assertValueEqual(0, palletsNear(helper, pos).size(), "创造模式破坏不应掉出托盘");
        helper.assertTrue(PalletRegistry.get(level).get(id) != null,
                "创造破坏不应删除登记簿记录");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void survival_one_drop_same_uuid(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        UUID id = seedPallet(helper, pos);

        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(pos);
        BlockState state = level.getBlockState(abs);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.getAbilities().instabuild = false;
        helper.assertFalse(player.isCreative(), "mock 玩家不应是创造模式");

        state.getBlock().playerWillDestroy(level, abs, state, player);
        level.removeBlock(abs, false);

        List<ItemEntity> drops = palletsNear(helper, pos);
        helper.assertValueEqual(1, drops.size(), "生存破坏应恰好掉出 1 个托盘");
        helper.assertValueEqual(id, PalletItem.palletId(drops.get(0).getItem()),
                "掉落托盘必须保留同一个 pallet_id");
        // 用例自己清掉掉落物：GameTest 世界跨运行持久化，残留实体下次运行会干扰 4 格范围计数
        drops.forEach(ItemEntity::discard);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void explosion_one_drop(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        UUID id = seedPallet(helper, pos);

        ServerLevel level = helper.getLevel();
        var absolute = helper.absolutePos(pos);
        level.explode(null, absolute.getX() + 0.5, absolute.getY() + 0.5, absolute.getZ() + 0.5,
                1.0f, net.minecraft.world.level.Level.ExplosionInteraction.MOB);

        List<ItemEntity> drops = palletsNear(helper, pos);
        helper.assertValueEqual(1, drops.size(), "爆炸应当只掉出 1 个托盘（不双掉）");
        helper.assertValueEqual(id, PalletItem.palletId(drops.get(0).getItem()),
                "爆炸掉落也要保留 pallet_id");
        drops.forEach(ItemEntity::discard);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void full_pallet_item_is_unstackable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 64, null);
        ItemStack full = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
        helper.assertValueEqual(1, full.getMaxStackSize(), "满托单件不可堆叠");
        helper.assertValueEqual(64, new ItemStack(MiStorageBlocks.PALLET_ITEM.get()).getMaxStackSize(),
                "空托仍按 64 堆叠");
        helper.succeed();
    }

    /** /setblock 摆出来的托盘没有 palletId，破坏时必须掉回一个空托，不能吞方块物品。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void setblock_pallet_drops_empty(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        ServerLevel level = helper.getLevel();
        helper.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.setBlock(pos, MiStorageBlocks.PALLET.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(pos);
        helper.assertTrue(level.getBlockEntity(abs) instanceof PalletBlockEntity,
                "托盘方块实体应存在");
        helper.assertTrue(((PalletBlockEntity) level.getBlockEntity(abs)).palletId() == null,
                "setblock 摆的托盘没有 palletId");

        level.destroyBlock(abs, false);

        List<ItemEntity> drops = palletsNear(helper, pos);
        helper.assertValueEqual(1, drops.size(), "空托盘破坏应掉出 1 个空托");
        helper.assertTrue(PalletItem.palletId(drops.get(0).getItem()) == null,
                "掉落的应是空托（无 pallet_id）");
        drops.forEach(ItemEntity::discard);
        helper.succeed();
    }

    /** 地面物料笼方块存读档：pallet_id 与登记簿记录（件数 / 27 堆容量）都应保留。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void pallet_block_save_load_keeps_id_and_record(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(1, 1, 1);
        helper.setBlock(rel, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.setBlock(rel, MiStorageBlocks.CAGE.get().defaultBlockState());
        PalletBlockEntity be = helper.getBlockEntity(rel);
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 1728, null,
                MiStorageBlocks.CAGE_ITEM.get(), 27);
        be.setPalletId(id);

        CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
        PalletBlockEntity restored = new PalletBlockEntity(MiStorageBlockEntities.PALLET.get(),
                helper.absolutePos(rel), MiStorageBlocks.CAGE.get().defaultBlockState());
        restored.loadCustomOnly(saved, level.registryAccess());
        helper.assertTrue(id.equals(restored.palletId()), "存读档后应保留 pallet_id");
        var record = PalletRegistry.get(level).get(restored.palletId());
        helper.assertTrue(record != null, "登记簿记录应仍在");
        helper.assertValueEqual(1728, record.count(), "记录件数应保留 1728");
        helper.assertValueEqual(27, record.effectiveCapacityStacks(), "物料笼容量应保留 27 堆");
        helper.succeed();
    }

    private static Component findTranslatable(List<Component> lines, String key) {
        for (Component line : lines) {
            if (line.getContents() instanceof TranslatableContents tc && key.equals(tc.getKey())) {
                return line;
            }
        }
        return null;
    }

    /** 托盘/物料笼 tooltip：空托显示容量，满托额外提示已装载（不可堆叠）。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void pallet_tooltip_shows_capacity_and_loaded(GameTestHelper helper) {
        Item.TooltipContext context = Item.TooltipContext.of(helper.getLevel());
        Player player = helper.makeMockPlayer(GameType.CREATIVE);

        ItemStack empty = new ItemStack(MiStorageBlocks.PALLET_ITEM.get());
        Component emptyCapacity = findTranslatable(
                empty.getTooltipLines(context, player, TooltipFlag.NORMAL), "tooltip.mi_storage.pallet.capacity");
        helper.assertTrue(emptyCapacity != null, "空托 tooltip 应显示容量行");
        Object[] emptyArgs = ((TranslatableContents) emptyCapacity.getContents()).getArgs();
        helper.assertValueEqual(16, emptyArgs[0], "托盘容量应为 16 堆");
        helper.assertValueEqual(16 * 64, emptyArgs[1], "托盘容量应为 1024 个");
        helper.assertTrue(findTranslatable(
                empty.getTooltipLines(context, player, TooltipFlag.NORMAL), "tooltip.mi_storage.pallet.loaded") == null,
                "空托不应提示已装载");

        UUID id = PalletRegistry.get(helper.getLevel()).create(Items.IRON_INGOT, 64, null);
        ItemStack loaded = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
        List<Component> loadedLines = loaded.getTooltipLines(context, player, TooltipFlag.NORMAL);
        helper.assertTrue(findTranslatable(loadedLines, "tooltip.mi_storage.pallet.capacity") != null,
                "满托 tooltip 仍应显示容量行");
        Component loadedLine = findTranslatable(loadedLines, "tooltip.mi_storage.pallet.loaded");
        helper.assertTrue(loadedLine != null, "满托 tooltip 应提示已装载");
        helper.assertValueEqual(net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.GOLD),
                loadedLine.getStyle().getColor(), "已装载行应为金色提示");

        ItemStack cage = new ItemStack(MiStorageBlocks.CAGE_ITEM.get());
        Component cageCapacity = findTranslatable(
                cage.getTooltipLines(context, player, TooltipFlag.NORMAL), "tooltip.mi_storage.pallet.capacity");
        helper.assertTrue(cageCapacity != null, "物料笼 tooltip 应显示容量行");
        Object[] cageArgs = ((TranslatableContents) cageCapacity.getContents()).getArgs();
        helper.assertValueEqual(27, cageArgs[0], "物料笼容量应为 27 堆");
        helper.assertValueEqual(27 * 64, cageArgs[1], "物料笼容量应为 1728 个");

        for (String lang : List.of("en_us", "zh_cn")) {
            try (InputStream in = PalletGameTests.class.getClassLoader()
                    .getResourceAsStream("assets/mi_storage/lang/" + lang + ".json")) {
                helper.assertTrue(in != null, "缺少语言文件 " + lang);
                String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                helper.assertTrue(json.contains("tooltip.mi_storage.pallet.capacity"), lang + " 缺容量键");
                helper.assertTrue(json.contains("tooltip.mi_storage.pallet.loaded"), lang + " 缺已装载键");
            } catch (IOException e) {
                helper.fail("读取语言文件失败：" + e);
            }
        }
        helper.succeed();
    }
}
