package io.github.muxue1230.mi.storage.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.muxue1230.mi.storage.logic.PalletPacking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * 托盘记录：一托一物，内容登记在中央登记簿里，物品本身只带 UUID 组件。
 *
 * @param id              托盘 UUID
 * @param item            单一物品种类
 * @param count           数量
 * @param label           显示名（来自 {@code DataLabeled}）
 * @param batch           所属批次
 * @param container       承载容器物品（托盘 / 物料笼）；空表示按托盘处理
 * @param capacityStacks  承载容器堆数（托盘 16 / 物料笼 27）；≤0 表示按托盘 16 堆
 */
public record PalletRecord(UUID id, Item item, int count, String label, Batch batch,
                           @Nullable Item container, int capacityStacks) {
    public static final Codec<UUID> UUID_CODEC =
            Codec.STRING.xmap(UUID::fromString, UUID::toString);

    public static final Codec<PalletRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUID_CODEC.fieldOf("id").forGetter(PalletRecord::id),
            BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(PalletRecord::item),
            Codec.INT.fieldOf("count").forGetter(PalletRecord::count),
            Codec.STRING.optionalFieldOf("label", "").forGetter(PalletRecord::label),
            Batch.CODEC.fieldOf("batch").forGetter(PalletRecord::batch),
            BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("container")
                    .forGetter(r -> Optional.ofNullable(r.container())),
            Codec.INT.optionalFieldOf("capacity_stacks", 0).forGetter(PalletRecord::capacityStacks)
    ).apply(instance, (id, item, count, label, batch, container, capacityStacks) ->
            new PalletRecord(id, item, count, label, batch, container.orElse(null), capacityStacks)));

    /** 兼容旧调用：不指定承载容器，按托盘 16 堆处理。 */
    public PalletRecord(UUID id, Item item, int count, String label, Batch batch) {
        this(id, item, count, label, batch, null, 0);
    }

    /** 有效每托堆数：显式记录优先，否则按托盘 16 堆。 */
    public int effectiveCapacityStacks() {
        return capacityStacks > 0 ? capacityStacks : PalletPacking.PALLET_STACKS;
    }
}