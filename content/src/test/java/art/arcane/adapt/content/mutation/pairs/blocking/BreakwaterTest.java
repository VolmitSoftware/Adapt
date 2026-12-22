package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.pairs.seaborne.SeaborneKit;
import art.arcane.adapt.content.mutation.pairs.VanillaAbsorption;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Seaborne, first ability: Breakwater wards wet blocks, calls lightning and turns tridents back. */
class BreakwaterTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "seaborne", SkillSeaborne.class);
    VanillaAbsorption.zeroCeiling(shield.bench.player);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aWetBlockedTridentFliesBack() {
    shield.ability(AbilitySlot.FIRST, 1, Breakwater.class);
    shield.bench.player.setInWater(true);
    FakeLiving thrower = shield.zombie(0.5D, 8D);
    FakeProjectile trident = shot("trident", thrower);

    assertThat(blockedShot(trident).isCancelled()).isTrue();
    shield.bench.advance(2);

    assertThat(trident.velocity().z()).isPositive();
    assertThat(trident.shooter()).isSameAs(thrower);
  }

  @Test
  void eachWetBlockAddsOneAbsorptionUpToTheFirstLevelCap() {
    shield.ability(AbilitySlot.FIRST, 1, Breakwater.class);
    shield.bench.player.setInWater(true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(1D, within(0.001D));
    for (int hit = 0; hit < 12; hit++) {
      shield.blocked(attacker, 3D);
    }

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(6D, within(0.001D));
  }

  @Test
  void theTopLevelWardsToFourteenAndKeepsRefillingAfterItIsSpent() {
    shield.ability(AbilitySlot.FIRST, 3, Breakwater.class);
    shield.bench.player.setInWater(true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    for (int hit = 0; hit < 20; hit++) {
      shield.blocked(attacker, 3D);
    }
    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(14D, within(0.001D));

    shield.bench.player.setAbsorption(5D);
    shield.blocked(attacker, 3D);

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(6D, within(0.001D));
  }

  @Test
  void everyThirdWetBlockCallsLightningOnTheAttackerAtTheFirstLevel() {
    shield.ability(AbilitySlot.FIRST, 1, Breakwater.class);
    shield.bench.upgrade("seaborne", Maelstrom.class, 1);
    shield.bench.player.setInWater(true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.blocked(attacker, 3D);
    shield.bench.advance(2);
    assertThat(attacker.damageTaken()).isZero();
    assertThat(shield.bench.world.lightningStrikes()).isEmpty();

    shield.blocked(attacker, 3D);
    shield.bench.advance(2);

    assertThat(attacker.damageTaken()).isPositive();
    assertThat(shield.bench.world.lightningStrikes()).hasSize(1);
  }

  @Test
  void theTopLevelStrikesOnEveryWetBlock() {
    shield.ability(AbilitySlot.FIRST, 3, Breakwater.class);
    shield.bench.upgrade("seaborne", Maelstrom.class, 1);
    shield.bench.player.setInWater(true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.blocked(attacker, 3D);
    shield.bench.advance(2);

    assertThat(shield.bench.world.lightningStrikes()).hasSize(2);
  }

  @Test
  void aPlayerAttackerIsStruckAtMostEveryThirdBlockEvenAtTheTopLevel() throws ReflectiveOperationException {
    shield.ability(AbilitySlot.FIRST, 3, Breakwater.class);
    shield.bench.upgrade("seaborne", Maelstrom.class, 1);
    Object config = SeaborneKit.storm().getConfig();
    Field strikePlayers = config.getClass().getDeclaredField("strikePlayers");
    strikePlayers.setAccessible(true);
    strikePlayers.setBoolean(config, true);
    shield.bench.player.setInWater(true);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    shield.blocked(rival, 3D);
    shield.blocked(rival, 3D);
    shield.bench.advance(2);
    assertThat(shield.bench.world.lightningStrikes()).isEmpty();

    shield.blocked(rival, 3D);
    shield.bench.advance(2);
    assertThat(shield.bench.world.lightningStrikes()).hasSize(1);
  }

  @Test
  void aDryShieldDoesNeitherWardNorStrikeNorReturnsTridents() {
    shield.ability(AbilitySlot.FIRST, 3, Breakwater.class);
    shield.bench.upgrade("seaborne", Maelstrom.class, 1);
    FakeProjectile trident = shot("trident", shield.zombie(0.5D, 8D));
    assertThat(blockedShot(trident).isCancelled()).isFalse();

    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 3D);
    shield.bench.advance(2);

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isZero();
    assertThat(attacker.damageTaken()).isZero();
    assertThat(shield.bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void aFarmedAttackerAddsNoWardAndDrawsNoLightning() {
    shield.ability(AbilitySlot.FIRST, 3, Breakwater.class);
    shield.bench.upgrade("seaborne", Maelstrom.class, 1);
    shield.bench.player.setInWater(true);
    FakeLiving farmed = shield.zombie(0.5D, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    shield.blocked(farmed, 3D);
    shield.bench.advance(2);

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isZero();
    assertThat(shield.bench.world.lightningStrikes()).isEmpty();
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0, 0, -1));
    return shot;
  }

  private EntityDamageByEntityEvent blockedShot(FakeProjectile shot) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot, shot.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }
}
