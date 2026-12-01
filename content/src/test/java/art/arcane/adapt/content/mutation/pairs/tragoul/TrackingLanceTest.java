package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeLiving;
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

/** TragOul leading Hunter, first ability: Tracking Lance flies at the mob your Blood Trail follows. */
class TrackingLanceTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;
  private FakeLiving near;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillHunter.class));
    parents = LanceTestKit.parents(Map.of(TragoulLance.ID, 1, HunterBloodTrail.ID, 1));
    near = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void theLanceSkipsTheNearestMobForTheTrailedOne() {
    bench.ability("tragoul", "hunter", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "hunter", AbilitySlot.FIRST, TrackingLance.class)).isNotNull();
    FakeLiving prey = trailed(14.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(prey.damageTaken()).isPositive();
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void aTrailBeyondReachLeavesTheLanceOnTheNearestMob() {
    bench.ability("tragoul", "hunter", AbilitySlot.FIRST, 1);
    FakeLiving prey = trailed(22.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(prey.damageTaken()).isZero();
    assertThat(near.damageTaken()).isPositive();
  }

  @Test
  void theTopLevelChasesTheTrailFurther() {
    bench.ability("tragoul", "hunter", AbilitySlot.FIRST, 3);
    FakeLiving prey = trailed(22.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(prey.damageTaken()).isPositive();
  }

  @Test
  void theLanceFollowsTheTrailStalkersTrailDraws() {
    bench.ability("tragoul", "hunter", AbilitySlot.FIRST, 1);
    StalkersTrail stalkers = bench.upgrade("hunter", StalkersTrail.class, 1);
    FakeLiving prey = MutationKit.zombie(bench.world, 14.5D, SignatureBench.Y, 0.5D);
    prey.setHealth(100D);
    bench.platform.host().track(prey);
    stalkers.wounds.mark(bench.player, prey, 400L, 64D, 64);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(prey.damageTaken()).isPositive();
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void aSwordHitThatStartsStalkersTrailAimsTheLance() {
    bench.ability("tragoul", "hunter", AbilitySlot.FIRST, 3);
    bench.upgrade("hunter", StalkersTrail.class, 3);
    FakeLiving prey = MutationKit.zombie(bench.world, 7.5D, SignatureBench.Y, 0.5D);
    prey.setHealth(15D);
    bench.platform.host().track(prey);
    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, prey, 12D, false);
    prey.setHealth(prey.health() - hit.finalDamage());
    // Globe, kept by the mutation, shares the sword hit with the near zombie.
    double nearBefore = near.damageTaken();

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(prey.damageTaken()).isPositive();
    assertThat(near.damageTaken()).isEqualTo(nearBefore);
  }

  @Test
  void aTrailOutOfTheCorpsesReachDoesNotHideOneInReach() {
    bench.ability("tragoul", "hunter", AbilitySlot.FIRST, 1);
    FakeLiving behind = trailed(-14.5D);
    FakeLiving ahead = trailed(18.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(ahead.damageTaken()).isPositive();
    assertThat(behind.damageTaken()).isZero();
    assertThat(near.damageTaken()).isZero();
  }

  private FakeLiving trailed(double x) {
    FakeLiving prey = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    prey.setHealth(100D);
    bench.platform.host().track(prey);
    PairAbility.owned(HunterBloodTrail.ID, HunterBloodTrail.class).wounds.mark(bench.player, prey, 400L, 64D, 64);
    return prey;
  }
}
