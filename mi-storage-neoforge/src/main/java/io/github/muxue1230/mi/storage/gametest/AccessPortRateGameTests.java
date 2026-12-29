package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 存取口 BE 的限速绑定（S1-1c）。
 *
 * <p>注入 {@code perTick(2)} 让 burst 恰好是 40（perTick(n) 的 burst = n*20），
 * 这样数字断言确定，不受机器/配置影响。散件只填**已有同种托盘**。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class AccessPortRateGameTests {

    private static final String TEMPLATE = "empty";

    public AccessPortRateGameTests() {}

    private static ItemStack iron(int count) {
        return new ItemStack(Items.IRON_INGOT, count);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void access_port_be_rate_limit_injected(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 宿主 + 邻接存取口
        helper.setBlock(new BlockPos(2, 1, 1), MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostPos = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.assertTrue(level.getBlockEntity(hostPos) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应已创建");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostPos);
        RackStorage storage = host.storage();

        helper.setBlock(new BlockPos(2, 1, 2), MiStorageBlocks.ACCESS_PORT.get());
        BlockPos portPos = helper.absolutePos(new BlockPos(2, 1, 2));
        helper.assertTrue(level.getBlockEntity(portPos) instanceof AccessPortBlockEntity,
                "存取口方块实体应已创建");
        AccessPortBlockEntity port = (AccessPortBlockEntity) level.getBlockEntity(portPos);

        // 预置一个还有空位的铁托盘（容量 1024，现有 100 → 余 924）
        PalletRegistry registry = PalletRegistry.get(level);
        registry.create(Items.IRON_INGOT, 100, null);
        storage.insert(new ItemStack(Items.IRON_INGOT, 100), false);
        helper.assertValueEqual(100L, storage.summary().count(Items.IRON_INGOT), "预置 100 个铁");

        helper.runAfterDelay(5, () -> {
            helper.assertTrue(port.bound(), "存取口应已绑定邻接货架");

            // 注入确定性速率：散件 perTick(2)→burst 40；整托 perTick(1)
            port.setRateLimit(PortRateLimit.perTick(2), PortRateLimit.perTick(1));
            helper.assertValueEqual(2L, port.itemsRateLimit().perTick(), "散件速率应为 2/tick");
            helper.assertValueEqual(40L, port.itemsRateLimit().burst(), "perTick(2) 的 burst 应为 40");
            helper.assertValueEqual(1L, port.palletsRateLimit().perTick(), "整托速率应为 1/tick");

            // 满桶 40：投 50 只能吃 40，退 10
            ItemStack first = port.insert(iron(50), false);
            helper.assertValueEqual(10, first.getCount(), "满桶 40，投入 50 应退回 10");
            helper.assertValueEqual(140L, storage.summary().count(Items.IRON_INGOT), "100 + 40 = 140");

            // 推进 3 tick，只补 2*3=6；投 10 应吃 6 退 4
            helper.runAfterDelay(3, () -> {
                ItemStack second = port.insert(iron(10), false);
                helper.assertValueEqual(4, second.getCount(), "3 tick 只补 6，10 个只能进 6");
                helper.assertValueEqual(146L, storage.summary().count(Items.IRON_INGOT),
                        "累计 100 + 40 + 6 = 146");
                helper.succeed();
            });
        });
    }
}
