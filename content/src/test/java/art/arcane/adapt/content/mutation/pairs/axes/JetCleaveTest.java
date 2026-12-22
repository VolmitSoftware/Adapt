package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Seaborne, second ability: Jet Cleave turns the hit after a Hydro Jet into a full ring. */
class JetCleaveTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving front;
  private FakeLiving behind;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillSeaborne.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    front = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2D);
    behind = MutationKit.zombie(axes.bench.world, 0.5D, 61D, -2.0D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theHitAfterAJetStrikesTheMobBehindYou() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("seaborne", Maelstrom.class, 1);
    jet();

    axes.bench.kit.hit(axes.bench.player, front, 4D, false);

    assertThat(behind.damageTaken()).isEqualTo(2D);
  }

  @Test
  void theRingFiresOnceAndThenCoolsDown() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("seaborne", Maelstrom.class, 1);
    jet();
    axes.bench.kit.hit(axes.bench.player, front, 4D, false);
    jet();

    axes.bench.kit.hit(axes.bench.player, front, 4D, false);

    assertThat(behind.damageTaken()).isEqualTo(2D);
  }

  @Test
  void aJetTheClientPredictedArmsTheRing() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("seaborne", Maelstrom.class, 1);
    SeaborneHydroJet.jetted(axes.bench.player, new Vec3(0D, 0D, 1D));

    axes.bench.kit.hit(axes.bench.player, front, 4D, false);

    assertThat(behind.damageTaken()).isEqualTo(2D);
  }

  @Test
  void aHitWithoutAJetLeavesTheMobBehindAlone() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("seaborne", Maelstrom.class, 1);

    axes.bench.kit.hit(axes.bench.player, front, 4D, false);

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void aRealJetHitsEachMobOnceAndOrdinarySwimmingNeverDoes() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("seaborne", Maelstrom.class, 1);
    axes.bench.player.setVelocity(new Vec3(0D, 0D, 1D));
    axes.bench.advance(2);
    assertThat(front.damageTaken()).isZero();
    jet();
    axes.bench.advance(10);
    assertThat(front.damageTaken()).isEqualTo(AxeThrow.meleeBaseDamage(Id.minecraft("iron_axe")));
  }

  private void jet() {
    axes.bench.player.setSwimming(true);
    axes.bench.player.setVelocity(new Vec3(0D, 0D, 1D));
    SeaborneHydroJet.launched(axes.bench.player, new Vec3(0D, 0D, 1D));
  }
}
