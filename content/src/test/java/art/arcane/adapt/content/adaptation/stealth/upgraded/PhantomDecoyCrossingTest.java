package art.arcane.adapt.content.adaptation.stealth.upgraded;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

class PhantomDecoyCrossingTest {
  @TempDir
  Path data;

  @Test
  void aThroughStepOnlyCrossesTheBlocksThePredicateAcceptsUpToTheLimit() {
    FakeWorld world = TestPlatform.builder(data).build().world();
    Loc from = new Loc(world, 0.5D, 62D, 0.5D);
    Loc to = new Loc(world, 5.5D, 62D, 0.5D);
    world.set(2, 62, 0, "glass");
    world.set(3, 62, 0, "glass");
    Predicate<BlockRef> glass = (BlockRef block) -> block.type().equals(Id.minecraft("glass"));

    assertThat(PhantomDecoy.crossable(from, to, glass, 2)).isTrue();
    assertThat(PhantomDecoy.crossable(from, to, glass, 1)).isFalse();
    assertThat(PhantomDecoy.crossable(from, to, (BlockRef block) -> false, 5)).isFalse();
  }
}
