package io.github.muxue1230.mi.storage.neoforge.tank;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.logic.AtmosphericTank;
import io.github.muxue1230.mi.storage.logic.CryoTank;
import io.github.muxue1230.mi.storage.logic.GasHolder;
import io.github.muxue1230.mi.storage.logic.SphereTank;
import io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 储罐类方块（常压罐 / 气柜 / 低温罐 / 球罐）空手右键状态读数辅助：
 * 在服务端向玩家 action bar 发送可本地化状态文本（流体名、存量/容量、液位百分比、温度、压力，或未成型/损毁/空罐提示）。
 */
public final class TankStatusHelper {
    public static final String KEY_EMPTY = "message.mi_storage.tank.empty";
    public static final String KEY_STATUS = "message.mi_storage.tank.status";
    public static final String KEY_UNFORMED = "message.mi_storage.tank.unformed";
    public static final String KEY_RUPTURED = "message.mi_storage.tank.ruptured";

    private TankStatusHelper() {}

    public static InteractionResult useWithoutItem(Level level, BlockPos pos, @Nullable Player player) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player != null) {
            Component msg = statusComponent(level.getBlockEntity(pos));
            if (msg != null) {
                player.displayClientMessage(msg, true);
            }
        }
        return InteractionResult.CONSUME;
    }

    public static @Nullable Component statusComponent(@Nullable BlockEntity be) {
        if (be instanceof AtmTankBlockEntity atm) {
            AtmosphericTank tank = atm.tank();
            return formatTank(tank.stored(), tank.amount(), tank.capacity(),
                    tank.fillPercent(), tank.temperature(), Units.ATMOSPHERE_PA);
        }
        if (be instanceof GasHolderBlockEntity gas) {
            GasHolder holder = gas.holder();
            return formatTank(holder.stored(), holder.amount(), holder.capacity(),
                    holder.fillPercent(), holder.temperature(), holder.holderPressurePa());
        }
        if (be instanceof CryoTankBlockEntity cryo) {
            CryoTank tank = cryo.tank();
            return formatTank(tank.stored(), tank.amount(), tank.capacity(),
                    tank.fillPercent(), tank.temperature(), Units.ATMOSPHERE_PA);
        }
        if (be instanceof SphereTankBlockEntity sphere) {
            if (sphere.ruptured()) {
                return Component.translatable(KEY_RUPTURED);
            }
            if (!sphere.formed()) {
                return Component.translatable(KEY_UNFORMED);
            }
            SphereTank inner = sphere.tank();
            if (inner == null || inner.isEmpty()) {
                return Component.translatable(KEY_EMPTY, String.valueOf(sphere.capacityMb()));
            }
            return formatTank(inner.stored(), inner.amount(), sphere.capacityMb(),
                    inner.fillPercent(), inner.temperature(), inner.pressurePa());
        }
        return null;
    }

    private static Component formatTank(TemperedFluid stored, long amountMb, long capacityMb,
                                        double fillPercent, int temperature, long pressurePa) {
        if (stored == null || stored.isEmpty() || amountMb <= 0L) {
            return Component.translatable(KEY_EMPTY, String.valueOf(capacityMb));
        }
        Component fluidName = stored.fluid().getFluidType().getDescription();
        return Component.translatable(KEY_STATUS,
                fluidName,
                String.valueOf(amountMb),
                String.valueOf(capacityMb),
                String.format(Locale.ROOT, "%.1f", fillPercent),
                String.format(Locale.ROOT, "%.1f", Temperature.toCelsius(temperature)),
                String.format(Locale.ROOT, "%.2f", Units.toBar(pressurePa)));
    }
}
