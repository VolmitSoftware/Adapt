package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Chronos, third ability: Dragging Curse costs a cursed attacker swings and pays them to Second Chance. */
class DraggingCurseTest {
  private static final long CHARGE_MILLIS = 200_000L;

  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  private void learn(int level) {
    hits.learn(AbilitySlot.THIRD, level);
    hits.bench.upgrade("chronos", SecondChance.class, 1);
  }

  /** Spends Second Chance once so its charge is running, then returns the player to the dummy's reach. */
  private long spendCharge() {
    FakePlayer player = hits.bench.player;
    Loc here = player.location();
    hits.bench.adapt.post(new PlayerMoveEvent(player, here, here));
    pause();
    player.teleport(new Loc(hits.bench.world, 12.5D, 61D, 0.5D), TeleportCause.PLUGIN);
    player.setSneaking(true);
    hits.bench.adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().offHand(), player.inventory().mainHand()));
    hits.bench.advance(3);
    player.setSneaking(false);
    return charge();
  }

  private long charge() {
    return ChronosHourglassGuard.DEATH_SAVE.remaining(hits.bench.player, System.currentTimeMillis());
  }

  private static void pause() {
    try {
      Thread.sleep(5L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  /** Swings until {@code swings} have been made and returns how many fell short. */
  private int swing(FakeLiving attacker, int swings, double damage) {
    int lost = 0;
    for (int swing = 0; swing < swings; swing++) {
      EntityDamageByEntityEvent hit = hits.struckFlat(attacker, damage);
      lost += hit.isCancelled() ? 1 : 0;
    }
    return lost;
  }

  @Test
  void atTheTopLevelFourInTenSwingsOfACursedMobFallShort() {
    learn(3);
    FakeLiving attacker = hits.zombie(2.5D);
    hits.struck(attacker, 2D);

    int landed = 0;
    for (int swing = 0; swing < 10; swing++) {
      EntityDamageByEntityEvent hit = hits.struck(attacker, 2D);
      landed += hit.isCancelled() ? 0 : 1;
    }

    assertThat(landed).isEqualTo(6);
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void atLevelOneOneInFiveSwingsFallsShort() {
    learn(1);
    FakeLiving attacker = hits.zombie(2.5D);
    hits.struck(attacker, 2D);

    int lost = swing(attacker, 10, 2D);

    assertThat(lost).isEqualTo(2);
  }

  @Test
  void aCursedPlayerSwingsSlowerAndNeverWhiffs() {
    learn(3);
    FakePlayer rival = hits.bench.world.add(new FakePlayer("Rival", new Loc(hits.bench.world, 0.5D, 61D, 3.5D)));
    rival.setAttributeBase(Attributes.ATTACK_SPEED, 4D);
    hits.struck(rival, 2D);

    int lost = swing(rival, 10, 2D);

    assertThat(lost).isZero();
    assertThat(rival.attributeValue(Attributes.ATTACK_SPEED)).isLessThan(4D);
  }

  @Test
  void eachLostSwingTakesTimeOffSecondChancesRecharge() {
    learn(3);
    long full = spendCharge();
    assertThat(full).isGreaterThan(CHARGE_MILLIS - 5_000L);
    FakeLiving attacker = hits.zombie(2.5D);
    hits.struck(attacker, 2D);
    long before = charge();

    int lost = swing(attacker, 5, 2D);

    long taken = before - charge();
    assertThat(lost).isEqualTo(2);
    assertThat(taken).isGreaterThanOrEqualTo(lost * 4_000L).isLessThan(lost * 4_000L + 3_000L);
  }

  @Test
  void aHigherLevelRefundsMorePerLostSwing() {
    learn(1);
    spendCharge();
    FakeLiving attacker = hits.zombie(2.5D);
    hits.struck(attacker, 2D);
    long before = charge();

    int lost = swing(attacker, 5, 2D);

    long taken = before - charge();
    assertThat(lost).isEqualTo(1);
    assertThat(taken).isGreaterThanOrEqualTo(2_000L).isLessThan(5_000L);
  }

  @Test
  void refundsNeverLeaveLessThanHalfTheRecharge() {
    learn(3);
    spendCharge();
    FakeLiving attacker = hits.zombie(2.5D);
    hits.struck(attacker, 2D);

    swing(attacker, 120, 0.5D);

    assertThat(charge()).isGreaterThan(CHARGE_MILLIS / 2L - 5_000L).isLessThan(CHARGE_MILLIS / 2L + 5_000L);
  }

  @Test
  void aFarmedMobRefundsAndDrainsNothing() {
    learn(3);
    spendCharge();
    FakeLiving farmed = hits.zombie(2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    hits.struck(farmed, 2D);
    long before = charge();
    double health = farmed.damageTaken();

    int lost = swing(farmed, 5, 8D);

    assertThat(lost).isEqualTo(2);
    assertThat(before - charge()).isLessThan(1_000L);
    assertThat(farmed.damageTaken()).isEqualTo(health);
  }

  @Test
  void aLostSwingDrainsItsDamageFromTheMobIntoYouWithinTheSiphonCap() {
    learn(1);
    CrimsonTide tide = hits.tide(1);
    hits.bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    FakeLiving attacker = hits.zombie(2.5D);
    hits.struck(attacker, 2D);
    assertThat(swing(attacker, 4, 8D)).isZero();
    hits.bench.advance(25);
    hits.bench.player.setHealth(5D);
    double taken = attacker.damageTaken();

    EntityDamageByEntityEvent fifth = hits.struckFlat(attacker, 8D);

    assertThat(fifth.isCancelled()).isTrue();
    assertThat(attacker.damageTaken() - taken).isEqualTo(8D);
    double healed = hits.bench.player.health() - 5D;
    assertThat(healed).isGreaterThan(0D).isLessThanOrEqualTo(tide.getHealCapPerSecond(1) + 1.0E-6D);
  }

  @Test
  void withoutTheAbilityEverySwingLands() {
    hits.bench.kit.mutate("tragoul", "chronos");
    FakeLiving attacker = hits.zombie(2.5D);

    int landed = 0;
    for (int swing = 0; swing < 10; swing++) {
      landed += hits.struck(attacker, 2D).isCancelled() ? 0 : 1;
    }

    assertThat(landed).isEqualTo(10);
  }
}
