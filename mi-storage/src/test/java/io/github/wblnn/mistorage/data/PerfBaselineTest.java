package io.github.wblnn.mistorage.data;

import io.github.wblnn.mistorage.TestPalletStore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * G3 基线：2 万库位的存档体积与加载耗时，以及 {@link RackStorage} 单次取放的代理耗时，
 * 写进 docs/perf-baseline.md。
 */
class PerfBaselineTest extends McTestBase {
    private static final int SLOTS = 20_000;
    private static final int ROUNDS = 5;

    /** 128 库位（interim 宿主容量）与 2 万库位（G3 目标）两组代理基准。 */
    private static final int[] RACK_SLOTS = {128, 20_000};

    private record RackBench(int slots, int occupied, long extractNanos, long insertNanos, int rounds) {}

    private static RackBench benchRack(int slots) {
        TestPalletStore store = new TestPalletStore();
        RackStorage rack = new RackStorage(slots, store);
        // 一半库位放满托（一托 16 堆 = 1024 个），一半留空：
        // insert 要走 firstFree 扫到空位，extract 要命中第一个满托。
        int target = Math.max(1, slots / 2);
        for (int i = 0; i < target; i++) {
            UUID id = store.create(Items.IRON_INGOT, 16 * 64, null);
            rack.insertPallet(store.get(id));
        }
        int rounds = slots <= 128 ? 2_000 : 200;

        long t0 = System.nanoTime();
        for (int i = 0; i < rounds; i++) {
            rack.extract(stack -> stack.is(Items.IRON_INGOT), 1, true);
        }
        long t1 = System.nanoTime();
        for (int i = 0; i < rounds; i++) {
            rack.insert(new ItemStack(Items.IRON_INGOT, 1), true);
        }
        long t2 = System.nanoTime();
        return new RackBench(slots, rack.index().occupied(),
                (t1 - t0) / rounds, (t2 - t1) / rounds, rounds);
    }

    @Test
    void twentyThousandSlotsBaseline() throws IOException {
        LocationIndex index = new LocationIndex(SLOTS);
        Random random = new Random(20261210L);
        List<UUID> pool = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            pool.add(UUID.randomUUID());
        }
        for (int loc = 0; loc < SLOTS; loc++) {
            if (random.nextInt(4) != 0) {
                index.set(loc, pool.get(random.nextInt(pool.size())));
            }
        }

        CompoundTag tag = index.save();
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, raw);
        byte[] compressed = raw.toByteArray();

        long bestNanos = Long.MAX_VALUE;
        long totalNanos = 0;
        for (int round = 0; round < ROUNDS; round++) {
            long start = System.nanoTime();
            CompoundTag read = NbtIo.readCompressed(new ByteArrayInputStream(compressed), NbtAccounter.unlimitedHeap());
            LocationIndex restored = new LocationIndex(SLOTS);
            restored.load(read);
            long elapsed = System.nanoTime() - start;
            totalNanos += elapsed;
            bestNanos = Math.min(bestNanos, elapsed);
            assertEquals(index.occupied(), restored.occupied());
        }

        double avgMs = totalNanos / (double) ROUNDS / 1_000_000.0;
        double bestMs = bestNanos / 1_000_000.0;
        assertTrue(compressed.length > 0);

        List<RackBench> benches = new ArrayList<>();
        for (int slots : RACK_SLOTS) {
            benches.add(benchRack(slots));
        }

        StringBuilder rackTable = new StringBuilder();
        rackTable.append("| 库位数 | 占用库位 | 单次 extract 模拟 | 单次 insert 模拟 | 每档轮次 |\n");
        rackTable.append("|---|---|---|---|---|\n");
        for (RackBench b : benches) {
            rackTable.append("| %d | %d | %.2f µs | %.2f µs | %d |\n".formatted(
                    b.slots(), b.occupied(), b.extractNanos() / 1000.0, b.insertNanos() / 1000.0, b.rounds()));
        }

        Path out = Path.of("..", "docs", "perf-baseline.md");
        String md = """
                # 性能基线（G3）

                > 由 `:mi-storage:test` 的 `PerfBaselineTest` 自动生成。

                ## LocationIndex · 2 万库位

                | 指标 | 值 |
                |---|---|
                | 库位数 | %d |
                | 占用库位 | %d |
                | 调色板条目 | %d |
                | 序列化后 gzip 字节数 | %d |
                | 每库位平均字节 | %.2f |
                | 反序列化耗时（平均 / %d 次） | %.2f ms |
                | 反序列化耗时（最快） | %.2f ms |

                说明：槽位用变长整型编码，占用越稀疏体积越小；上表是 75%% 占用下的实测值。
                机器为开发机，绝对值只用于同一台机器上的回归比较。

                ## RackStorage · 取放单次耗时

                %s
                > **代理指标**：以上是纯逻辑层 `simulate=true` 的单次调用耗时（不落盘、
                > 不过网络、不碰方块实体）。真实的 in-world 每 tick 增量与端口吞吐
                > 要等 C1 接上多方块成型后才能测，届时替换本节。

                """.formatted(
                SLOTS,
                index.occupied(),
                index.palette().size(),
                compressed.length,
                compressed.length / (double) SLOTS,
                ROUNDS,
                avgMs,
                bestMs,
                rackTable.toString());

        Files.createDirectories(out.getParent());
        Files.writeString(out, md, StandardCharsets.UTF_8);
        System.out.printf("[perf] slots=%d occupied=%d gz=%d bytes avg=%.2fms best=%.2fms%n",
                SLOTS, index.occupied(), compressed.length, avgMs, bestMs);
        for (RackBench b : benches) {
            System.out.printf("[perf-rack] slots=%d occupied=%d extract=%.2fus insert=%.2fus rounds=%d%n",
                    b.slots(), b.occupied(), b.extractNanos() / 1000.0, b.insertNanos() / 1000.0, b.rounds());
        }
    }
}
