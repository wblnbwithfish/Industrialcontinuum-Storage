package io.github.muxue1230.mi.storage.neoforge;

import com.mojang.serialization.Codec;
import io.github.muxue1230.mi.storage.MiStorageIds;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.UUID;

/** 数据组件：满托物品携带 mi_storage:pallet_id，指向 PalletRegistry 里的记录。 */
public final class MiStorageDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MiStorageIds.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> PALLET_ID =
            DATA_COMPONENTS.registerComponentType("pallet_id",
                    builder -> builder.persistent(Codec.STRING.xmap(UUID::fromString, UUID::toString)));

    /** 标签物品携带的文本（为空时退回物品自定义名，再退回空串）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> LABEL_TEXT =
            DATA_COMPONENTS.registerComponentType("label_text",
                    builder -> builder.persistent(Codec.STRING));

    private MiStorageDataComponents() {}
}