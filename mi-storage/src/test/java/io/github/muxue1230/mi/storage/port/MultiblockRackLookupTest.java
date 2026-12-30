package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.storage.data.McTestBase;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** {@link MultiblockRackLookup} 空值与边界安全契约。 */
class MultiblockRackLookupTest extends McTestBase {

    @Test
    void returnsNullWhenLevelOrPosIsNull() {
        assertNull(MultiblockRackLookup.rackLogicAt(null, null));
        assertNull(MultiblockRackLookup.rackLogicAt(null, BlockPos.ZERO));
        assertNull(MultiblockRackLookup.controllerPosAt(null, null));
        assertNull(MultiblockRackLookup.controllerPosAt(null, BlockPos.ZERO));
        assertNull(MultiblockRackLookup.hostAt(null, null));
        assertNull(MultiblockRackLookup.hostAt(null, BlockPos.ZERO));
    }

    @Test
    void extractAndInsertPalletAreSafeOnNullAndInvalidInputs() {
        assertNull(MultiblockRackLookup.extractPallet(null, null, 0));
        assertNull(MultiblockRackLookup.extractPallet(null, BlockPos.ZERO, 0));
        assertNull(MultiblockRackLookup.extractPallet(null, BlockPos.ZERO, -1));
        assertNull(MultiblockRackLookup.extractPallet(null, BlockPos.ZERO, 999));

        assertEquals(-1, MultiblockRackLookup.insertPallet(null, null, null));
        assertEquals(-1, MultiblockRackLookup.insertPallet(null, BlockPos.ZERO, null));

        PalletRecord missingId = new PalletRecord(null, Items.IRON_INGOT, 64, "", null);
        assertEquals(-1, MultiblockRackLookup.insertPallet(null, BlockPos.ZERO, missingId));

        PalletRecord valid = new PalletRecord(UUID.randomUUID(), Items.IRON_INGOT, 64, "", null);
        assertEquals(-1, MultiblockRackLookup.insertPallet(null, null, valid));
        assertEquals(-1, MultiblockRackLookup.insertPallet(null, BlockPos.ZERO, valid));
    }
}
