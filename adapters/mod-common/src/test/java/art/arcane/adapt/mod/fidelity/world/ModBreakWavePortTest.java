package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModBreakWavePortTest {
    private static final Id DIAMOND_ORE = Id.minecraft("diamond_ore");
    private static final Id COBBLESTONE = Id.minecraft("cobblestone");

    @Test
    void aBlockSwappedBeforeItsStepIsLeftAlone() {
        List<BlockRef> broken = new ArrayList<>();
        BreakWaveSpec spec = new BreakWaveSpec(1, 10, broken::add, null);

        ModBreakWavePort.breakOne(null, block(COBBLESTONE), DIAMOND_ORE, spec);

        assertTrue(broken.isEmpty());
    }

    @Test
    void theClaimedBlockBreaksOnItsStep() {
        List<BlockRef> broken = new ArrayList<>();
        BreakWaveSpec spec = new BreakWaveSpec(1, 10, broken::add, null);
        BlockRef ore = block(DIAMOND_ORE);

        ModBreakWavePort.breakOne(null, ore, DIAMOND_ORE, spec);

        assertEquals(List.of(ore), broken);
    }

    private static BlockRef block(Id type) {
        return (BlockRef) Proxy.newProxyInstance(BlockRef.class.getClassLoader(), new Class<?>[]{BlockRef.class},
            (Object proxy, Method method, Object[] args) -> switch (method.getName()) {
                case "type" -> type;
                case "isAir" -> false;
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                default -> null;
            });
    }
}
