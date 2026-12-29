package io.github.muxue1230.mi.storage.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

import java.util.function.BooleanSupplier;

/**
 * 条件式等待助手。
 *
 * <p>原来的用例是「固定 runAfterDelay(N) 之后断言精确值」——负载一高就抖
 * （实测出现过 progress 0.85 vs 1.0、以及 30 tick 内没走完路由）。
 * 这里改成「轮询到条件成立再断言」，**断言值一个不变**，只换等待方式。</p>
 */
final class GametestWait {
    private GametestWait() {}

    /** 每 tick 轮询一次，条件成立后执行 then；超过 timeout tick 才 fail。 */
    static void waitUntil(GameTestHelper helper, BooleanSupplier condition, int timeout, Runnable then) {
        poll(helper, condition, timeout, 0, then);
    }

    private static void poll(GameTestHelper helper, BooleanSupplier condition,
                             int timeout, int used, Runnable then) {
        if (condition.getAsBoolean()) {
            then.run();
            return;
        }
        if (used >= timeout) {
            helper.fail("条件等待超时（" + used + " tick）");
            return;
        }
        helper.runAfterDelay(1, () -> poll(helper, condition, timeout, used + 1, then));
    }
}