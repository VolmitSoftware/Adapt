package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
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

/** TragOul leading Ranged, first ability: Corpse Archer shoots one of your arrows out of the corpse. */
class CorpseArcherTest {
  private static final Id ARROW = Id.minecraft("arrow");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillRanged.class));
    parents = LanceTestKit.parents(Map.of(TragoulLance.ID, 1));
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void aKillSpendsAnArrowAndShootsItFromTheCorpseAtTheTarget() {
    bench.ability("tragoul", "ranged", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "ranged", AbilitySlot.FIRST, CorpseArcher.class)).isNotNull();
    bench.player.inventory().addItem(FakeItem.of("arrow").copyWithAmount(2));
    FakeLiving corpse = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    MutationKit.zombie(bench.world, 7.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, corpse, 2D);
    bench.advance(3);

    assertThat(bench.count(ARROW)).isEqualTo(1);
    FakeProjectile shot = bench.player.launched().get(0);
    assertThat(shot.location().x()).isCloseTo(3.5D, within(1.0E-6D));
    assertThat(shot.velocity().x()).isPositive();
    assertThat(shot.damage() * 2D).isCloseTo(2D * 3D * 0.75D, within(1.0E-9D));
  }

  @Test
  void theTopLevelShootsAtTheFullLanceDamage() {
    bench.ability("tragoul", "ranged", AbilitySlot.FIRST, 3);
    bench.player.inventory().addItem(FakeItem.of("arrow"));
    FakeLiving corpse = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    MutationKit.zombie(bench.world, 7.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, corpse, 2D);

    assertThat(bench.player.launched().get(0).damage() * 2D).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void withoutArrowsNothingIsShot() {
    bench.ability("tragoul", "ranged", AbilitySlot.FIRST, 3);
    FakeLiving corpse = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    MutationKit.zombie(bench.world, 7.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, corpse, 2D);

    assertThat(bench.player.launched()).isEmpty();
  }
}
