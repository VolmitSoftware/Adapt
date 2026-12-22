package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Blocking, third ability: Bone Riposte returns a cancelled hit on the next blow and heals. */
class BoneRiposteTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;
  private BoneRiposte riposte;
  private CrimsonTide tide;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBlocking.class, "blocking");
    hits.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    hits.bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  private void learn(int level) {
    hits.learn(AbilitySlot.THIRD, level);
    hits.bench.upgrade("blocking", MirrorGuard.class, 1);
    tide = hits.tide(1);
    riposte = (BoneRiposte) hits.bench.kit.adaptation("tragoul", "blocking", AbilitySlot.THIRD).getSignature();
  }

  private void guard(FakeLiving attacker, double damage) {
    hits.bench.adapt.post(new PlayerInteractEvent(hits.bench.player, InteractAction.RIGHT_CLICK_AIR, null,
        hits.bench.player.inventory().offHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    hits.struckFlat(attacker, damage);
  }

  /** What Crimson Tide's own siphon heals for the player's 4 damage hit, which the counter does not replace. */
  private double siphoned() {
    return 4D * tide.getHealPercent(1);
  }

  /** The extra damage the player's next hit on {@code target} deals. */
  private double counter(FakeLiving target) {
    double before = target.damageTaken();
    hits.bench.kit.hit(hits.bench.player, target, 4D, false);
    hits.bench.advance(2);
    return target.damageTaken() - before;
  }

  @Test
  void theNextHitAfterAPerfectGuardDealsTheCancelledDamageAgain() {
    learn(1);
    FakeLiving attacker = hits.zombie(2.5D);

    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      guard(attacker, 6D);
      assertThat(spy.named("bone_riposte")).hasSize(1);
      assertThat(spy.named("bone_riposte").get(0).args().integer("phase", -1)).isZero();

      assertThat(counter(attacker)).isCloseTo(6D, within(1.0E-9D));
      assertThat(spy.named("bone_riposte")).hasSize(2);
      assertThat(spy.named("bone_riposte").get(1).args().integer("phase", -1)).isEqualTo(1);
    }
  }

  @Test
  void theTopLevelReturnsTwiceTheHit() {
    learn(3);
    FakeLiving attacker = hits.zombie(2.5D);

    guard(attacker, 6D);

    assertThat(counter(attacker)).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void theCounterStopsAtTwentyForAMob() {
    learn(3);
    FakeLiving attacker = hits.zombie(2.5D);

    guard(attacker, 15D);

    assertThat(counter(attacker)).isCloseTo(20D, within(1.0E-9D));
  }

  @Test
  void theCounterStopsAtEightForAPlayer() {
    learn(3);
    FakePlayer rival = hits.bench.platform.player("Rival", 0.5D, art.arcane.adapt.content.mutation.signature.SignatureBench.Y, 2.5D);

    guard(rival, 10D);

    assertThat(counter(rival)).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void theCounterHealsThePlayerForWhatItDealt() {
    learn(1);
    FakeLiving attacker = hits.zombie(2.5D);
    guard(attacker, 6D);
    hits.bench.player.setHealth(5D);

    counter(attacker);

    assertThat(hits.bench.player.health()).isCloseTo(5D + 6D + siphoned(), within(1.0E-9D));
  }

  @Test
  void aFarmedMobTakesTheCounterButHealsNothing() {
    learn(1);
    FakeLiving attacker = hits.zombie(2.5D);
    MobOrigin.record(attacker, CreatureSpawnEvent.Reason.SPAWNER);
    guard(attacker, 6D);
    hits.bench.player.setHealth(5D);

    double dealt = counter(attacker);

    assertThat(dealt).isGreaterThan(0D);
    assertThat(hits.bench.player.health()).isCloseTo(5D + siphoned(), within(1.0E-9D));
  }

  @Test
  void withoutAGuardCancelThereIsNoCounter() {
    learn(1);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struckFlat(attacker, 6D);

    assertThat(counter(attacker)).isZero();
  }

  @Test
  void aDifferentMobGetsNoCounterAndTheChargeStays() {
    learn(1);
    FakeLiving attacker = hits.zombie(2.5D);
    FakeLiving bystander = hits.zombie(-2.5D);
    guard(attacker, 6D);

    assertThat(counter(bystander)).isZero();
    assertThat(counter(attacker)).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theChargeIsSpentByTheFirstHit() {
    learn(1);
    FakeLiving attacker = hits.zombie(2.5D);
    guard(attacker, 6D);
    counter(attacker);

    assertThat(counter(attacker)).isZero();
  }

  @Test
  void aHitAfterTheWindowGetsNothing() throws InterruptedException {
    learn(1);
    riposte.getConfig().windowMillis = 1L;
    FakeLiving attacker = hits.zombie(2.5D);
    guard(attacker, 6D);
    Thread.sleep(10L);

    assertThat(counter(attacker)).isZero();
  }
}
