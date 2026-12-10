package art.arcane.adapt.content.skill;

import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntityPushedByEntityAttackEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Break-fall and knockback-taken XP follow the same repeat rules as the other Kinetics sources. */
class SkillKineticsXpLoopTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private TestPlatform platform;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  @Test
  void repeatedCushionedFallsOnOneSpotPayOnce() {
    FakePlayer player = start("Faller");
    AdaptPlayer profile = adapt.join(player);

    land(player, true);
    double first = paid(profile, ":break-fall");
    land(player, true);

    assertThat(first).isPositive();
    assertThat(paid(profile, ":break-fall")).isEqualTo(first);
  }

  @Test
  void knockbackWithNoRealAttackerPaysNothing() {
    FakePlayer player = start("Pushed");
    AdaptPlayer profile = adapt.join(player);
    FakeProjectile dispensed = new FakeProjectile(Id.minecraft("snowball"), player.location());

    adapt.post(new EntityKnockbackEvent(player, EntityKnockbackEvent.Cause.DAMAGE, new Vec3(0.4D, 0.2D, 0D)));
    adapt.post(new EntityPushedByEntityAttackEvent(player, EntityKnockbackEvent.Cause.DAMAGE,
        new Vec3(0.4D, 0.2D, 0D), dispensed));

    assertThat(paid(profile, ":knockback-taken")).isZero();
  }

  @Test
  void knockbackFromANaturalMobPays() {
    FakePlayer player = start("Hit");
    AdaptPlayer profile = adapt.join(player);
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    platform.world().add(zombie);
    platform.host().track(zombie);

    adapt.post(new EntityPushedByEntityAttackEvent(player, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0.4D, 0.2D, 0D), zombie));

    assertThat(paid(profile, ":knockback-taken")).isPositive();
  }

  @Test
  void pushingASpawnerMobPaysNothing() {
    FakePlayer player = start("Puncher");
    AdaptPlayer profile = adapt.join(player);
    FakeLiving zombie = mob("zombie");
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    adapt.post(new EntityPushedByEntityAttackEvent(zombie, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0.8D, 0.3D, 0D), player));

    assertThat(paid(profile, ":knockback-dealt")).isZero();
  }

  @Test
  void pushingYourOwnPetPaysNothing() {
    FakePlayer player = start("Owner");
    AdaptPlayer profile = adapt.join(player);
    FakeLiving wolf = mob("wolf");
    wolf.setTameOwner(player.uuid());

    adapt.post(new EntityPushedByEntityAttackEvent(wolf, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0.8D, 0.3D, 0D), player));

    assertThat(paid(profile, ":knockback-dealt")).isZero();
  }

  @Test
  void pushingAnArmorStandPaysNothing() {
    FakePlayer player = start("Boxer");
    AdaptPlayer profile = adapt.join(player);
    FakeLiving stand = mob("armor_stand");

    adapt.post(new EntityPushedByEntityAttackEvent(stand, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0.8D, 0.3D, 0D), player));

    assertThat(paid(profile, ":knockback-dealt")).isZero();
  }

  @Test
  void pushingANaturalMobPays() {
    FakePlayer player = start("Brawler");
    AdaptPlayer profile = adapt.join(player);
    FakeLiving zombie = mob("zombie");

    adapt.post(new EntityPushedByEntityAttackEvent(zombie, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0.8D, 0.3D, 0D), player));

    assertThat(paid(profile, ":knockback-dealt")).isPositive();
  }

  private FakeLiving mob(String type) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(platform.world(), 2D, 61D, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    platform.world().add(mob);
    platform.host().track(mob);
    return mob;
  }

  private FakePlayer start(String name) {
    platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player(name, 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    return player;
  }

  private void land(FakePlayer player, boolean cancelled) {
    player.setFallDistance(12F);
    EntityDamageEvent event = new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 9D,
        FinalDamage.IDENTITY);
    event.setCancelled(cancelled);
    adapt.post(event);
  }

  private static double paid(AdaptPlayer profile, String source) {
    double requested = 0D;
    for (XpEarnings.SourceSnapshot snapshot : profile.getData().getXpEarnings().snapshot()) {
      if (snapshot.source().contains(source)) {
        requested += snapshot.requested();
      }
    }
    return requested;
  }
}
