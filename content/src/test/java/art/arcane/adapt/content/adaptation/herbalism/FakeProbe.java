package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockProbe;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeWorld;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Exact answers from a fake world, with a record of what was asked. */
final class FakeProbe implements BlockProbe {
  final List<BlockPos> asked = new ArrayList<>();
  int tested;
  private final FakeWorld world;
  private final Predicate<BlockStateRef> filter;

  FakeProbe(FakeWorld world, Predicate<BlockStateRef> filter) {
    this.world = world;
    this.filter = filter;
  }

  @Override
  public boolean sectionMayMatch(int chunkX, int sectionY, int chunkZ) {
    asked.add(new BlockPos(chunkX, sectionY, chunkZ));
    for (int i = 0; i < 4096; i++) {
      if (holds((chunkX << 4) + (i & 15), (sectionY << 4) + (i >> 8), (chunkZ << 4) + (i >> 4 & 15))) {
        return true;
      }
    }
    return false;
  }

  @Override
  public boolean matches(int x, int y, int z) {
    tested++;
    return holds(x, y, z);
  }

  private boolean holds(int x, int y, int z) {
    return filter.test(world.blockAt(x, y, z).state());
  }
}
