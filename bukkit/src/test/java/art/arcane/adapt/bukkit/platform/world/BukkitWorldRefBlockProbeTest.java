package art.arcane.adapt.bukkit.platform.world;

import art.arcane.adapt.platform.world.BlockProbe;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BukkitWorldRefBlockProbeTest {
  @Test
  void aServerWhoseSectionsCannotBeReadHasNoProbe() {
    World world = mock(World.class);
    when(world.getUID()).thenReturn(UUID.randomUUID());
    when(world.getName()).thenReturn("world");
    when(world.getKey()).thenReturn(NamespacedKey.minecraft("overworld"));
    BukkitWorldRef ref = new BukkitWorldRef(world);

    assertThat(BlockProbe.of(ref, (BlockStateRef state) -> true)).isNull();
    assertThat(BlockProbe.of(ref, (BlockStateRef state) -> true)).as("after the first failure").isNull();
  }
}
