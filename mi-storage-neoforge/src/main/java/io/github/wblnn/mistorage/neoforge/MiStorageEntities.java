package io.github.wblnn.mistorage.neoforge;

import io.github.wblnn.mistorage.MiStorageIds;
import io.github.wblnn.mistorage.neoforge.forklift.ForkliftEntity;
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

    private MiStorageEntities() {}
}