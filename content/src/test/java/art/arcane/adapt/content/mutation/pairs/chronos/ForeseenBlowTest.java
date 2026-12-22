package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Discovery, first ability: Foreseen Blow holds a studied species' blow until it is due. */
class ForeseenBlowTest {
  private static final double HIT = 6D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedMobsHitIsHeld() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie.type(), 5);

    EntityDamageByEntityEvent hit = hit(zombie);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.damageTaken()).isZero();
  }

  @Test
  void steppingOutOfReachMakesItMiss() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie.type(), 5);
    hit(zombie);

    bench.player.moveTo(new Loc(bench.world, -4.5D, SignatureBench.Y, 0.5D));
    bench.advance(20);

    assertThat(bench.player.damageTaken()).isZero();
  }

  @Test
  void stayingInReachTakesTheHit() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie.type(), 5);
    hit(zombie);

    bench.advance(9);
    assertThat(bench.player.damageTaken()).isZero();
    bench.advance(1);

    assertThat(bench.player.damageTaken()).isEqualTo(HIT);
  }

  @Test
  void aMobOutOfSightMisses() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie.type(), 5);
    hit(zombie);

    zombie.setLineOfSight(false);
    bench.advance(20);

    assertThat(bench.player.damageTaken()).isZero();
  }

  @Test
  void aHigherLevelNeedsFewerKillsAndHoldsLonger() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie.type(), 1);

    assertThat(hit(zombie).isCancelled()).isTrue();
    bench.advance(10);
    assertThat(bench.player.damageTaken()).isZero();
    bench.advance(5);

    assertThat(bench.player.damageTaken()).isEqualTo(HIT);
  }

  @Test
  void unstudiedSpeciesHitNormally() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie.type(), 4);

    assertThat(hit(zombie).isCancelled()).isFalse();
  }

  @Test
  void bossesAreExcluded() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 3);
    FakeLiving warden = bench.world.add(new FakeLiving(Id.minecraft("warden"),
        new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    study(warden.type(), 10);

    assertThat(hit(warden).isCancelled()).isFalse();
  }

  @Test
  void heldHitsApplyOnce() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie.type(), 5);
    hit(zombie);

    bench.advance(10);
    bench.advance(60);

    assertThat(bench.player.damageTaken()).isEqualTo(HIT);
  }

  @Test
  void atMostSixHitsAreHeld() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie.type(), 5);

    for (int held = 0; held < 6; held++) {
      assertThat(hit(zombie).isCancelled()).isTrue();
    }

    assertThat(hit(zombie).isCancelled()).isFalse();
  }

  @Test
  void creeperFuseIsLonger() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeMob studied = FakeMob.at(bench.world, Id.minecraft("creeper"), 3.5D, SignatureBench.Y, 0.5D);
    FakeMob unknown = FakeMob.at(bench.world, Id.minecraft("creeper"), -3.5D, SignatureBench.Y, 0.5D);
    studied.setTarget(bench.player);
    unknown.setTarget(bench.player);
    study(studied.type(), 5);

    walk();
    bench.advance(8);

    assertThat(studied.maxFuse()).isEqualTo(50);
    studied.setTarget(null);
    bench.advance(8);
    assertThat(studied.maxFuse()).isEqualTo(30);
  }

  @Test
  void anUnstudiedCreeperKeepsItsFuse() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    FakeMob creeper = FakeMob.at(bench.world, Id.minecraft("creeper"), 3.5D, SignatureBench.Y, 0.5D);
    creeper.setTarget(bench.player);
    study(creeper.type(), 4);

    walk();
    bench.advance(8);

    assertThat(creeper.maxFuse()).isEqualTo(30);
  }

  private void walk() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  private void study(Id species, int kills) {
    PlayerProfile profile = AdaptApi.players().find(bench.player).orElseThrow();
    for (int kill = 0; kill < kills; kill++) {
      SpeciesNotes.countKill(profile, species);
    }
  }

  private EntityDamageByEntityEvent hit(FakeLiving attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), HIT, false, FinalDamage.IDENTITY));
  }
}
