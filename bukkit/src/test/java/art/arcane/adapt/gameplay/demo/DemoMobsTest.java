package art.arcane.adapt.gameplay.demo;

import org.bukkit.entity.Cow;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DemoMobsTest {
    @Test
    void aDefaultSparringSpawnKeepsItsAi() {
        DemoSet.Sparring spawn = new DemoSet.Sparring("COW", 0.5, 0, -3.5);
        Cow cow = mock(Cow.class);

        DemoMobs.prepareSparring(cow, spawn.still());

        assertThat(spawn.still()).isFalse();
        verify(cow, never()).setAI(false);
        verify(cow).setRemoveWhenFarAway(false);
    }

    @Test
    void aStillSparringSpawnStandsOnItsMark() {
        DemoSet.Sparring spawn = DemoSet.Sparring.still("COW", 0.5, 0, -3.5);
        Cow cow = mock(Cow.class);

        DemoMobs.prepareSparring(cow, spawn.still());

        assertThat(spawn.still()).isTrue();
        verify(cow).setAI(false);
    }
}
