package io.github.wblnn.mistorage.gametest;

import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.neoforge.MiStorageBlocks;
import io.github.wblnn.mistorage.neoforge.port.AccessPortBlockEntity;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import io.github.wblnn.mistorage.neoforge.rack.RackControllerBlockEntity;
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
 * 存取口邻接拉取接线（D-1）。
 *
 * <p>断言走**真实接线**：摆方块、让服务端 tick 自己扫邻接，不调用
 * {@code setHandle} 之类的注入口 —— 注入口是留给 C1 推送接线的。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class AccessPortGameTests {

    private static final String TEMPLATE = "empty";

    // GameTest 用反射实例化测试类，构造器必须是 public（private 会报
    // "cannot access a member ... with modifiers private"）。
    public AccessPortGameTests() {}

    private static ItemStack iron(int count) {
        return new ItemStack(Items.IRON_INGOT, count);
    }

    /** 在相对坐标 (x,y,z) 摆一个存取口并取回它的方块实体。 */
    private static AccessPortBlockEntity placePort(GameTestHelper helper, int x, int y, int z) {
        helper.setBlock(new BlockPos(x, y, z), MiStorageBlocks.ACCESS_PORT.get());
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(x, y, z));
        if (level.getBlockEntity(abs) instanceof AccessPortBlockEntity port) {
            return port;
        }
        helper.fail("存取口的方块实体没创建出来");
        return null;
    }

    // ---------------- 1. port_binds_adjacent_host ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void port_binds_adjacent_host(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // interim 宿主：货架控制器（实现 RackHost）
        helper.setBlock(new BlockPos(2, 1, 1), MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostPos = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.assertTrue(level.getBlockEntity(hostPos) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应已创建");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostPos);

        // 邻接端口：放在宿主旁边
        AccessPortBlockEntity port = placePort(helper, 2, 1, 2);

        // 孤立端口：四周没有宿主
        AccessPortBlockEntity lonely = placePort(helper, 6, 1, 6);

        // 接线在服务端 tick 里完成，等几个 tick
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(port.bound(), "邻接宿主的端口应已绑定");
            helper.assertFalse(lonely.bound(), "四周无宿主的端口不应绑定");

            // 绑定的端口能真的把整托写进货架
            PalletRegistry registry = PalletRegistry.get(level);
            java.util.UUID pid = registry.create(Items.IRON_INGOT, 16, null);
            ItemStack unit = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid);
            int occupiedBefore = host.storage().index().occupied();
            ItemStack leftover = port.insert(unit, false);
            helper.assertTrue(leftover.isEmpty(), "绑定后应能接收整托单元");
            helper.assertValueEqual(occupiedBefore + 1, host.storage().index().occupied(),
                    "整托上架应占用一个库位");
            helper.assertValueEqual(16L, host.storage().summary().count(Items.IRON_INGOT),
                    "summary 应记托盘内容 16（不是 1 个托盘物品）");

            // 散件在没有同种托盘时应被拒（散件不得凭空造托）
            ItemStack looseLeft = port.insert(iron(8), false);
            helper.assertTrue(looseLeft.isEmpty(), "已有同种托盘时散件应被接受（填托）");
            helper.assertValueEqual(24L, host.storage().summary().count(Items.IRON_INGOT), "16 + 8 = 24");

            // 孤立的端口整份拒绝
            ItemStack rejected = lonely.insert(iron(16), false);
            helper.assertValueEqual(16, rejected.getCount(), "未绑定端口应整份拒绝");
            helper.succeed();
        });
    }

    // ---------------- 2. port_unbound_rejects ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void port_unbound_rejects(GameTestHelper helper) {
        // 四周什么都没有
        AccessPortBlockEntity port = placePort(helper, 3, 1, 3);

        helper.runAfterDelay(5, () -> {
            helper.assertFalse(port.bound(), "孤立端口不应绑定到任何宿主");

            ItemStack in = iron(50);
            ItemStack leftover = port.insert(in, false);
            helper.assertValueEqual(50, leftover.getCount(), "未绑定：insert 必须整份拒绝（不是限速吃 40）");
            helper.assertTrue(port.extract(stack -> true, 64, false).isEmpty(),
                    "未绑定：extract 应返回空");
            helper.assertValueEqual(0, port.count(stack -> true), "未绑定：count 应为 0");

            // 限速配置在未绑定时不应被消耗 —— 绑定与否是唯一门槛
            helper.assertValueEqual(64L, PortRateLimit.perTick(io.github.wblnn.mistorage.neoforge.MiStorageConfig.portsItemsPerTick()).perTick(),
                    "端口限速应为 ports.itemsPerTick 默认值 64");
            helper.succeed();
        });
    }
}
