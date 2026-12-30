package io.github.muxue1230.mi.storage.neoforge.pallet;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 托盘方块实体：只持有 UUID，内容与批次都在 {@link PalletRegistry} 里。
 * 不存物品栈，所以「一托一物」由登记簿保证。
 */
public class PalletBlockEntity extends BlockEntity {
    private static final String TAG_PALLET_ID = "PalletId";
    private static final String TAG_DISPLAY_ITEM = "DisplayItem";
    private static final String TAG_DISPLAY_FILL = "DisplayFill";

    private UUID palletId;
    /** 掉落是否已经发生过（避免 playerWillDestroy 与 onRemove 双掉）。 */
    private boolean dropped;

    /** 仅客户端渲染用的瞬态显示字段（永不写入磁盘存档）。 */
    @Nullable
    private ResourceLocation displayItemId;
    private float displayFill;

    public PalletBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public boolean dropped() {
        return dropped;
    }

    /** 标记已掉落并返回本次是否应该真的掉。 */
    public boolean markDropped() {
        if (dropped) {
            return false;
        }
        dropped = true;
        return true;
    }

    public UUID palletId() {
        return palletId;
    }

    public void setPalletId(UUID id) {
        this.palletId = id;
        setChanged();
        syncToClient();
    }

    public void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Nullable
    public ResourceLocation displayItemId() {
        return displayItemId;
    }

    public float displayFill() {
        return displayFill;
    }

    /** 当前托盘记录；没有 UUID 或记录已被删除时为 null。 */
    public PalletRecord record() {
        if (palletId == null || !(level instanceof ServerLevel serverLevel)) {
            return null;
        }
        return PalletRegistry.get(serverLevel).get(palletId);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (palletId != null) {
            tag.putUUID(TAG_PALLET_ID, palletId);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        palletId = tag.hasUUID(TAG_PALLET_ID) ? tag.getUUID(TAG_PALLET_ID) : null;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt,
                             HolderLookup.Provider lookupProvider) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, lookupProvider);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (palletId != null) {
            tag.putUUID(TAG_PALLET_ID, palletId);
        }
        PalletRecord rec = record();
        if (rec != null && rec.count() > 0 && rec.item() != null && rec.item() != Items.AIR) {
            tag.putString(TAG_DISPLAY_ITEM, BuiltInRegistries.ITEM.getKey(rec.item()).toString());
            int cap = Math.max(1, rec.effectiveCapacityStacks()
                    * Math.max(1, new ItemStack(rec.item()).getMaxStackSize()));
            float fill = Math.min(1.0F, Math.max(0.0F, rec.count() / (float) cap));
            tag.putFloat(TAG_DISPLAY_FILL, fill);
        } else {
            tag.putFloat(TAG_DISPLAY_FILL, 0.0F);
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        palletId = tag.hasUUID(TAG_PALLET_ID) ? tag.getUUID(TAG_PALLET_ID) : null;
        displayItemId = tag.contains(TAG_DISPLAY_ITEM)
                ? ResourceLocation.tryParse(tag.getString(TAG_DISPLAY_ITEM))
                : null;
        displayFill = tag.contains(TAG_DISPLAY_FILL)
                ? Math.min(1.0F, Math.max(0.0F, tag.getFloat(TAG_DISPLAY_FILL)))
                : 0.0F;
    }
}