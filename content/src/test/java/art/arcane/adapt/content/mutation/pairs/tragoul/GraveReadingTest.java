package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Discovery, first ability: Grave Reading rewards the first kill of a species. */
class GraveReadingTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillDiscovery.class));
    parents = LanceTestKit.parents(Map.of(DiscoveryFieldNotes.ID, 1));
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void theFirstKillOfASpeciesBanksHalfABountyMoreAndOnlyOnce() {
    bench.ability("tragoul", "discovery", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "discovery", AbilitySlot.FIRST, GraveReading.class)).isNotNull();

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);
    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(banked()).isCloseTo(0.075D, within(1.0E-9D));
    assertThat(globes()).isZero();
  }

  @Test
  void theTopLevelDoublesTheBountyAndDropsAGlobe() {
    bench.ability("tragoul", "discovery", AbilitySlot.FIRST, 3);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(banked()).isCloseTo(0.15D, within(1.0E-9D));
    assertThat(globes()).isEqualTo(1);
  }

  @Test
  void withoutFieldNotesNothingIsBanked() {
    parents.close();
    parents = LanceTestKit.parents(Map.of());
    bench.ability("tragoul", "discovery", AbilitySlot.FIRST, 3);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(banked()).isZero();
  }

  private double banked() {
    return SpeciesNotes.bankedBonus(bench.handler("tragoul", "discovery", AbilitySlot.FIRST, GraveReading.class)
        .getPlayer(bench.player), ZOMBIE, 100D);
  }

  private long globes() {
    return bench.world.items().stream().filter(FakeItemEntity::isValid).count();
  }
}
