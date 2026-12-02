package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.platform.EngineLastDamage;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming XP pays for fighting real mobs, never for self-inflicted, farmed or decoration damage. */
class TamingXpSourcesTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        platform.world().set(x, 60, z, "stone");
      }
    }
    player = platform.player("Rider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sharedPainSharesAFallButPaysNoXpForIt() {
    TamingSharedPain pain = learn(TamingSharedPain.class, 5);
    FakeLiving wolf = pet(2.5D);

    adapt.post(new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 10D, FinalDamage.IDENTITY));

    assertThat(wolf.health()).isLessThan(20D);
    assertThat(XpPaid.by(profile, pain)).isZero();
  }

  @Test
  void sharedPainPaysForAZombieHit() {
    TamingSharedPain pain = learn(TamingSharedPain.class, 5);
    pet(2.5D);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D);

    adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));

    assertThat(XpPaid.by(profile, pain)).isPositive();
  }

  @Test
  void lastBreathSavesAPetItsOwnerStrikesButPaysNothing() {
    TamingLastBreath lastBreath = learn(TamingLastBreath.class, 5);
    FakeLiving wolf = pet(2.5D);
    wolf.setHealth(3D);

    adapt.post(new EntityDamageByEntityEvent(wolf, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 10D, false, FinalDamage.IDENTITY));
    platform.scheduler().advance(2);

    assertThat(wolf.health()).isEqualTo(1D);
    assertThat(XpPaid.by(profile, lastBreath)).isZero();
  }

  @Test
  void lastBreathPaysWhenAZombieLandsTheLethalHit() {
    TamingLastBreath lastBreath = learn(TamingLastBreath.class, 5);
    FakeLiving wolf = pet(2.5D);
    wolf.setHealth(3D);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D);

    adapt.post(new EntityDamageByEntityEvent(wolf, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
    platform.scheduler().advance(2);

    assertThat(XpPaid.by(profile, lastBreath)).isPositive();
  }

  @Test
  void battleBondPaysNothingForASpawnerMob() {
    TamingBattleBond bond = learn(TamingBattleBond.class, 3);
    FakeLiving wolf = pet(2.5D);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    killedBy(zombie, wolf);

    assertThat(XpPaid.by(profile, bond)).isZero();
  }

  @Test
  void battleBondPaysForANaturalKill() {
    TamingBattleBond bond = learn(TamingBattleBond.class, 3);
    FakeLiving wolf = pet(2.5D);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D);

    killedBy(zombie, wolf);

    assertThat(XpPaid.by(profile, bond)).isPositive();
  }

  @Test
  void mountedTacticsPaysNothingForPunchingAnArmorStand() {
    TamingMountedTactics tactics = learn(TamingMountedTactics.class, 3);
    mount();
    FakeLiving stand = platform.world().add(new FakeLiving(Id.minecraft("armor_stand"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    stand.trait(EntityTrait.ARMOR_STAND);
    stand.setHealth(20D);

    for (int hit = 0; hit < 5; hit++) {
      melee(stand, 4D);
    }

    assertThat(XpPaid.by(profile, tactics)).isZero();
  }

  @Test
  void mountedTacticsPaysAMobsHealthOnceHoweverOftenItIsHit() {
    TamingMountedTactics tactics = learn(TamingMountedTactics.class, 3);
    mount();
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);

    melee(zombie, 15D);
    double firstHit = XpPaid.by(profile, tactics);
    for (int hit = 0; hit < 4; hit++) {
      melee(zombie, 15D);
    }

    assertThat(firstHit).isPositive();
    assertThat(XpPaid.by(profile, tactics)).isLessThanOrEqualTo(firstHit * 20D / 15D + 1.0E-6D);
  }

  private void mount() {
    FakeLiving horse = platform.world().add(new FakeLiving(Id.minecraft("horse"), new Loc(platform.world(), 0.5D, 61D, 0.5D)));
    horse.trait(EntityTrait.HORSE);
    horse.addPassenger(player);
  }

  private void melee(FakeLiving target, double damage) {
    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private void killedBy(FakeLiving victim, EntityRef pet) {
    victim.setLastDamage(new EngineLastDamage(DamageCause.ENTITY_ATTACK, pet, 4D));
    victim.setHealth(0D);
    adapt.post(new EntityDeathEvent(victim, null, pet, pet, DamageCause.ENTITY_ATTACK, List.of(), 0));
    platform.scheduler().advance(2);
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), x, 61D, 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    platform.host().track(wolf);
    return wolf;
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("taming");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("taming").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new IllegalStateException(type.getSimpleName() + " is not registered");
  }
}
