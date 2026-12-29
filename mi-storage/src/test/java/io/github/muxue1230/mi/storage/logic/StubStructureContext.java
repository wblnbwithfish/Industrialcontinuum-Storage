package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.capability.CapabilitySet;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.machine.ReasonCode;
import io.github.muxue1230.mi.api.multiblock.PortInfo;
import io.github.muxue1230.mi.api.multiblock.PortRole;
import io.github.muxue1230.mi.api.multiblock.PortType;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * {@link StructureContext} 桩：只记状态机，不碰世界。
 *
 * <p>{@link #level()} 故意返回 {@code null} —— 单测里 {@link RackLogic} 走的是注入的
 * {@code PalletStore}，不需要真实维度；一旦实现不小心去拿世界，这里会立刻炸出来，
 * 而不是悄悄依赖测试环境。</p>
 */
public final class StubStructureContext implements StructureContext {
    private final CompoundTag parameters = new CompoundTag();
    private final int segments;
    private long gameTime;
    private MachineStatus status = MachineStatus.OFF;
    private ReasonCode reason = ReasonCode.NONE;
    private boolean active;
    private int dirtyCount;

    public StubStructureContext(int segments) {
        this.segments = segments;
        this.parameters.putInt("slots_per_segment", 8);
    }

    public boolean active() {
        return active;
    }

    public int dirtyCount() {
        return dirtyCount;
    }

    public void advance(long ticks) {
        gameTime += ticks;
    }

    @Override public ServerLevel level() { return null; }
    @Override public BlockPos controllerPos() { return BlockPos.ZERO; }
    @Override public ResourceLocation structureId() { return ResourceLocation.parse("mi_storage:rack"); }
    @Override public int segmentCount() { return segments; }
    @Override public CapabilitySet capabilities() { return CapabilitySet.EMPTY; }
    @Override public CompoundTag parameters() { return parameters; }
    @Override public List<PortInfo> ports() { return List.of(); }
    @Override public List<PortInfo> ports(PortType type, PortRole role) { return List.of(); }
    @Override public long gameTime() { return gameTime; }
    @Override public MachineStatus status() { return status; }
    @Override public ReasonCode reason() { return reason; }
    @Override public void running() { status = MachineStatus.RUNNING; }
    @Override public void idle() { status = MachineStatus.IDLE; }
    @Override public void blocked(ReasonCode code) { status = MachineStatus.BLOCKED; reason = code; }
    @Override public void fault(ReasonCode code) { status = MachineStatus.FAULT; reason = code; }
    @Override public void clearFault() { reason = ReasonCode.NONE; }
    @Override public void setActive(boolean value) { active = value; }
    @Override public void markDirty() { dirtyCount++; }
}
