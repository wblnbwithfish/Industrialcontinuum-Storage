package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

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
}
