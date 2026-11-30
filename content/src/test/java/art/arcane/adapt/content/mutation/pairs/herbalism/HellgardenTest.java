package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Herbalism leading Nether, first ability: Hellgarden grows fungus on nylium into a huge fungus. The test world plans
 * no trees, so these tests cover when it tries and when it must not.
 */
class HellgardenTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Hellgarden garden;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFungusTheWorldCannotGrowStaysAFungus() {
    learn(3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    fungus("crimson_fungus", "crimson_nylium");

    garden.onTick();

    assertThat(bench.world.blockAt(1, SignatureBench.Y, 0).type()).isEqualTo(Id.minecraft("crimson_fungus"));
    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void withoutWildgrowthItDoesNothing() {
    learn(3);
    fungus("warped_fungus", "warped_nylium");

    garden.onTick();

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void itsStatsShowMoreFungiAtTheTopLevel() {
    learn(1);

    assertThat(garden.getConfig().fungiPerWindowByLevel[2]).isGreaterThan(garden.getConfig().fungiPerWindowByLevel[0]);
  }

  private void learn(int level) {
    bench.ability("herbalism", "nether", AbilitySlot.FIRST, level);
    garden = bench.handler("herbalism", "nether", AbilitySlot.FIRST, Hellgarden.class);
  }

  private void fungus(String type, String ground) {
    bench.world.set(new BlockPos(1, SignatureBench.Y - 1, 0), FakeBlockState.of(ground));
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of(type));
  }
}
