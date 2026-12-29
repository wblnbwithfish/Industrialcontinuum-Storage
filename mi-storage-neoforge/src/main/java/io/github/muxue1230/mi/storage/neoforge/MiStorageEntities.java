package io.github.muxue1230.mi.storage.neoforge;

import io.github.muxue1230.mi.storage.MiStorageIds;
import io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 实体类型注册（S1 收尾：托盘叉车）。 */
public final class MiStorageEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MiStorageIds.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<ForkliftEntity>> FORKLIFT =
            ENTITIES.register("forklift", () -> EntityType.Builder
                    .<ForkliftEntity>of(ForkliftEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.2F)
                    .clientTrackingRange(8)
                    .build("forklift"));

    /** AGV（S3）：地面导引标记 + PLC 路线任务。 */
    public static final DeferredHolder<EntityType<?>, EntityType<io.github.muxue1230.mi.storage.neoforge.agv.AgvEntity>> AGV =
            ENTITIES.register("agv", () -> EntityType.Builder
                    .<io.github.muxue1230.mi.storage.neoforge.agv.AgvEntity>of(
                            io.github.muxue1230.mi.storage.neoforge.agv.AgvEntity::new, MobCategory.MISC)
                    .sized(0.8F, 0.5F)
                    .clientTrackingRange(8)
                    .build("agv"));

    private MiStorageEntities() {}
}