package io.github.muxue1230.mi.storage.neoforge.zone;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.room.Room;
import io.github.muxue1230.mi.api.room.RoomType;
import io.github.muxue1230.mi.storage.logic.EnclosedZone;
import io.github.muxue1230.mi.storage.logic.HazardRoom;
import io.github.muxue1230.mi.storage.logic.MiStorageRooms;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 危险品库方块实体（S3）：围护封闭空间（洪水填充 ≤16384 格）+ 危险品分类标记。
 *
 * <p>只在控制器放置/邻居变化、围护方块（{@code haz_wall}）增删时触发一次重算。</p>
 */
public class HazardStoreBlockEntity extends BlockEntity implements ControlPoint, DataPointProvider {
    private static final String TAG_LABEL = "label";
    private static final String TAG_ROOM = "room";

    private static final Set<HazardStoreBlockEntity> ACTIVE =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private final HazardRoom room = new HazardRoom();
    private String label = "";
    /** 上次洪水填充因邻接区块未加载中止：本次按未成型处理，待区块加载后按退避重试（20→…→400 tick）。 */
    private boolean awaitingChunks;
    /** 区块未加载时的重试退避（20→40→80→160→320→400 tick 封顶），避免开放世界每 20 tick 反复全量洪水填充。 */
    private int retryDelay = 10;
    private long nextRetryTick;
    /** 是否已向 Core RoomApi 发布房间（成型时发布、失效/移除时撤回）。 */
    private boolean published;
    private final Room roomView = new Room() {
        @Override
        public RoomType type() {
            return MiApi.rooms().type(MiStorageRooms.HAZARD_STORE).orElseThrow();
        }

        @Override
        public BlockPos controller() {
            return worldPosition;
        }

        @Override
        public int volume() {
            return room.volumeM3();
        }

        @Override
        public boolean contains(BlockPos pos) {
            EnclosedZone.Result z = room.zone();
            return z != null && z.contains(pos.getX(), pos.getY(), pos.getZ());
        }

        @Override
        public double property(ResourceLocation id) {
            return 0.0;
        }
    };

    public HazardStoreBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.HAZARD_STORE.get(), pos, state);
    }

    public HazardRoom room() {
        return room;
    }

    public static void notifyShellChanged(Level level, BlockPos pos) {
        if (level == null || level.isClientSide) {
            return;
        }
        List<HazardStoreBlockEntity> snapshot;
        synchronized (ACTIVE) {
            snapshot = new ArrayList<>(ACTIVE);
        }
        for (HazardStoreBlockEntity be : snapshot) {
            if (be.getLevel() == level && !be.isRemoved()) {
                be.revalidate();
            }
        }
    }

    public void revalidate() {
        if (isRemoved() || !(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        EnclosedZone.Outcome outcome = EnclosedZone.floodDetailed(
                worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                new EnclosedZone.View() {
                    @Override
                    public boolean isShell(int x, int y, int z) {
                        BlockPos p = new BlockPos(x, y, z);
                        return serverLevel.isLoaded(p)
                                && serverLevel.getBlockState(p).is(MiStorageBlocks.HAZ_WALL.get());
                    }

                    @Override
                    public boolean isLoaded(int x, int y, int z) {
                        return serverLevel.isLoaded(new BlockPos(x, y, z));
                    }
                });
        // 区块未加载时本次按未成型处理（洪水可能已从破口泄到未加载区块），记下待重试并指数退避；
        // 围护方块变化会立即触发重算，不必高频轮询
        awaitingChunks = outcome.unloaded();
        if (awaitingChunks) {
            retryDelay = Math.min(400, retryDelay * 2);
            nextRetryTick = serverLevel.getGameTime() + retryDelay;
        } else {
            retryDelay = 10;
        }
        EnclosedZone.Result result = outcome.result();
        boolean changed = !Objects.equals(room.zone(), result);
        room.setZone(result);
        if (changed) {
            setChanged();
        }
        syncPublished(serverLevel);
    }

    private void syncPublished(ServerLevel serverLevel) {
        if (room.formed()) {
            MiApi.rooms().publish(serverLevel, roomView);
            published = true;
        } else if (published) {
            MiApi.rooms().withdraw(serverLevel, worldPosition);
            published = false;
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HazardStoreBlockEntity be) {
        if (be.awaitingChunks && level.getGameTime() >= be.nextRetryTick) {
            be.revalidate();
        }
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level instanceof ServerLevel) {
            ACTIVE.add(this);
        } else {
            ACTIVE.remove(this);
        }
        revalidate();
    }

    @Override
    public void setRemoved() {
        ACTIVE.remove(this);
        if (published && getLevel() != null) {
            MiApi.rooms().withdraw(getLevel(), worldPosition);
            published = false;
        }
        super.setRemoved();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        if (getLevel() instanceof ServerLevel) {
            ACTIVE.add(this);
            revalidate();
        }
    }

    // ---------------- ControlPoint / DataPointProvider ----------------

    /** 设置危险品分类并同步客户端（更新包带完整存档标签，GUI 打开时能显示当前分类）。 */
    public void setHazardClass(String value) {
        String before = room.hazardClass();
        room.setHazardClass(value);
        if (!before.equals(room.hazardClass())) {
            setChanged();
        }
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String value) {
        this.label = value == null ? "" : value;
        setChanged();
    }

    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(Locale.ROOT);
        switch (name) {
            case "FORMED":
                return room.formed() ? 1.0 : 0.0;
            case "CELLS":
                return room.cells();
            case "VOLUME":
                return room.volumeM3();
            default:
                return 0.0;
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("formed", room.formed());
        sink.put("cells", room.cells());
        sink.put("volume", room.volumeM3());
        sink.put("hazard_class", room.hazardClass());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        tag.put(TAG_ROOM, room.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        room.load(tag.getCompound(TAG_ROOM));
        revalidate();
    }

    // ---------------- 客户端同步（分类标记供 GUI 显示） ----------------

    @Override
    public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }
}
