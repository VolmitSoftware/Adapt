package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Blocking, second ability: Spread Counter lashes mobs near a countered attacker. */
class SpreadCounterTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBlocking.class, "blocking");
    hits.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void aCounteredHitLashesOneMobNearTheAttackerAtHalfTheCounter() {
    hits.learn(AbilitySlot.SECOND, 1);
    MirrorGuard guard = hits.bench.upgrade("blocking", MirrorGuard.class, 1);
    FakeLiving attacker = hits.zombie(2.5D);
    FakeLiving near = hits.zombie(4.5D);
    FakeLiving other = hits.zombie(5.5D);

    raiseShield();
    hits.struckFlat(attacker, 6D);

    double lashed = near.damageTaken() + other.damageTaken();
    assertThat(lashed).isCloseTo(6D * guard.getReflectShare(1) * 0.5D, within(1.0E-9D));
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void theTopLevelLashesMoreMobsAtTheFullCounter() {
    hits.learn(AbilitySlot.SECOND, 3);
    MirrorGuard guard = hits.bench.upgrade("blocking", MirrorGuard.class, 1);
    FakeLiving attacker = hits.zombie(2.5D);
    FakeLiving near = hits.zombie(4.5D);
    FakeLiving other = hits.zombie(5.5D);

    raiseShield();
    hits.struckFlat(attacker, 6D);

    assertThat(near.damageTaken()).isCloseTo(6D * guard.getReflectShare(1), within(1.0E-9D));
    assertThat(other.damageTaken()).isCloseTo(6D * guard.getReflectShare(1), within(1.0E-9D));
  }

  @Test
  void theLashTakesTheWholeCounterWhileGlobeOfPainSplitsIt() {
    hits.learn(AbilitySlot.SECOND, 1);
    MirrorGuard guard = hits.bench.upgrade("blocking", MirrorGuard.class, 1);
    FakeLiving attacker = hits.postingZombie(2.5D);
    FakeLiving near = hits.zombie(4.5D);

    raiseShield();
    hits.struckFlat(attacker, 6D);

    double counter = 6D * guard.getReflectShare(1);
    assertThat(attacker.damageTaken()).isLessThan(counter);
    assertThat(near.damageTaken()).isCloseTo(attacker.damageTaken() + counter * 0.5D, within(1.0E-9D));
  }

  @Test
  void anUncounteredHitLashesNobody() {
    hits.learn(AbilitySlot.SECOND, 3);
    hits.bench.upgrade("blocking", MirrorGuard.class, 1);
    FakeLiving attacker = hits.zombie(2.5D);
    FakeLiving near = hits.zombie(4.5D);

    hits.struckFlat(attacker, 6D);

    assertThat(near.damageTaken()).isZero();
  }

  private void raiseShield() {
    hits.bench.adapt.post(new PlayerInteractEvent(hits.bench.player, InteractAction.RIGHT_CLICK_AIR, null,
        hits.bench.player.inventory().offHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
