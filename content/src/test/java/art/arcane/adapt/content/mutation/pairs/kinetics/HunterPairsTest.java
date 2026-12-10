package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsDeadZone;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Hunter: Hunting Smash, Desperate Zone and Coiled Frame. */
class HunterPairsTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "hunter", SkillHunter.class);
    zombie = k.zombie(1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void huntingSmashMakesTheNextHitCountExtraFocusStacks() {
    k.learn(AbilitySlot.FIRST, 3, HuntingSmash.class);
    k.bench.upgrade("hunter", ApexPredator.class, 1);
    k.holdMace();
    k.smash(zombie, 4F);
    k.bench.player.holding(FakeItem.of("stick"));

    EntityDamageByEntityEvent hit = k.bench.kit.hit(k.bench.player, zombie, 10D, false);

    assertThat(hit.damage()).isGreaterThanOrEqualTo(10D * 1.21D - 1.0E-9D);
  }

  @Test
  void huntingSmashNeedsPredatorFocus() {
    k.learn(AbilitySlot.FIRST, 3, HuntingSmash.class);
    k.holdMace();
    k.smash(zombie, 4F);

    EntityDamageByEntityEvent hit = k.bench.kit.hit(k.bench.player, zombie, 10D, false);

    assertThat(hit.damage()).isEqualTo(10D);
  }

  @Test
  void desperateZoneShovesAnAttackerPastDeadZonesReachWhenHurt() {
    k.learn(AbilitySlot.SECOND, 3, DesperateZone.class);
    k.holdSpear();
    k.bench.player.setHealth(2D);
    FakeLiving far = k.zombie(0.5D, 3.3D);

    hitBy(far);

    assertThat(far.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void desperateZonesShoveOutlastsTheSlowdownOfTheAttackersOwnHit() {
    k.learn(AbilitySlot.SECOND, 3, DesperateZone.class);
    k.holdSpear();
    k.bench.player.setHealth(2D);
    FakeLiving far = k.zombie(0.5D, 3.3D);
    KineticsDeadZone zone = PairAbility.owned(KineticsDeadZone.ID, KineticsDeadZone.class);
    double force = zone.getShoveForce(KineticsKit.learned(KineticsDeadZone.ID, k.bench.player));

    k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, far, far, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    // A melee hit with knockback slows its attacker straight after the damage event, to 60% of its ground speed.
    Vec3 hitting = far.velocity();
    far.setVelocity(new Vec3(hitting.x() * 0.6D, hitting.y(), hitting.z() * 0.6D));
    k.bench.advance(1);

    assertThat(far.velocity().z()).isCloseTo(force, within(1.0E-9D));
  }

  @Test
  void desperateZoneDoesNothingAtFullHealth() {
    k.learn(AbilitySlot.SECOND, 3, DesperateZone.class);
    k.holdSpear();
    k.bench.player.setHealth(k.bench.player.maxHealth());
    FakeLiving far = k.zombie(0.5D, 3.3D);

    hitBy(far);

    assertThat(far.velocity().z()).isZero();
  }

  @Test
  void coiledFrameSpendsStoredHitsOnTheNextSmash() {
    k.learn(AbilitySlot.THIRD, 2, CoiledFrame.class);
    k.bench.upgrade("hunter", BloodFrenzy.class, 1);
    k.holdMace();
    k.brace();
    for (int i = 0; i < 3; i++) {
      k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
          FinalDamage.IDENTITY));
    }

    k.smash(zombie, 4F);
    EntityDamageByEntityEvent hit = k.bench.kit.hit(k.bench.player, zombie, 6D, false);

    assertThat(hit.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void coiledFrameStoresNothingUnbraced() {
    k.learn(AbilitySlot.THIRD, 2, CoiledFrame.class);
    k.bench.upgrade("hunter", BloodFrenzy.class, 1);
    k.holdMace();
    k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
        FinalDamage.IDENTITY));

    k.smash(zombie, 4F);
    EntityDamageByEntityEvent hit = k.bench.kit.hit(k.bench.player, zombie, 6D, false);

    assertThat(hit.damage()).isEqualTo(6D);
  }

  @Test
  void coiledFrameSpendsStoredHitsOnlyOnAnUncancelledBukkitSmash() {
    k.learn(AbilitySlot.THIRD, 2, CoiledFrame.class);
    k.bench.upgrade("hunter", BloodFrenzy.class, 1);
    k.holdMace();
    k.brace();
    for (int i = 0; i < 3; i++) {
      k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
          FinalDamage.IDENTITY));
    }
    try (var platform = k.bukkit()) {
      var cancelled = k.damage(zombie, "mace_smash", 6D);
      cancelled.setCancelled(true);
      assertThat(k.bench.adapt.post(cancelled).damage()).isEqualTo(6D);
      assertThat(k.bench.adapt.post(k.damage(zombie, "player_attack", 6D)).damage()).isEqualTo(6D);

      var hit = k.bench.adapt.post(k.damage(zombie, "mace_smash", 6D));
      k.bench.adapt.post(hit);
      k.smash(zombie, 4F);
      assertThat(hit.damage()).isEqualTo(10D);
      assertThat(k.bench.adapt.post(k.damage(zombie, "mace_smash", 6D)).damage()).isEqualTo(6D);
    }
  }

  private void hitBy(FakeLiving attacker) {
    k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    k.bench.advance(1);
  }
}
