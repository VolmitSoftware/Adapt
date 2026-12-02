package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Damage Tragoul deals in the player's name is ability damage, never a fresh melee hit or a hit on the caster. */
class TragoulAbilityDamageTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Bleeder", 0.5D, 61D, 0.5D);
    player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    player.setHealth(10D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void globeSplitsAPlainMeleeHitAsAbilityDamage() {
    TragoulGlobe globe = learn(TragoulGlobe.class, 5);
    FakeLiving struck = MutationKit.zombie(world, 0.5D, 61D, 2D);
    AbilityHitLiving bystander = probeZombie(globe, 2.5D, 61D, 2D);

    adapt.post(melee(struck, 10D));

    assertThat(bystander.damageTaken()).isPositive();
    assertThat(bystander.meleeHits()).isZero();
  }

  @Test
  void globeIgnoresThornsAndReactiveDamageDealtInThePlayersName() {
    learn(TragoulGlobe.class, 5);
    FakeLiving struck = MutationKit.zombie(world, 0.5D, 61D, 2D);
    FakeLiving cow = world.add(new FakeLiving(Id.minecraft("cow"), new Loc(world, 2.5D, 61D, 2D)));

    adapt.post(new EntityDamageByEntityEvent(struck, player, player, DamageCause.THORNS, Id.minecraft("thorns"), 4D,
        false, FinalDamage.IDENTITY));
    TragoulReactiveDamage.apply(() -> adapt.post(melee(struck, 4D)));

    assertThat(cow.damageTaken()).isZero();
  }

  @Test
  void willOfPainDrainIsAbilityDamage() {
    TragoulGlobe probe = learn(TragoulGlobe.class, 1);
    learn(TragoulHealing.class, 5);
    AbilityHitLiving zombie = probeZombie(probe, 0.5D, 61D, 2D);
    zombie.setHealth(20D);

    adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    platform.scheduler().advance(2);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(zombie.meleeHits()).isZero();
  }

  @Test
  void punchingAZombieSiphons() {
    learn(TragoulSoulSiphon.class, 5);
    FakeLiving zombie = MutationKit.zombie(world, 0.5D, 61D, 2D);
    zombie.setHealth(20D);

    adapt.post(melee(zombie, 6D));
    platform.scheduler().advance(2);

    assertThat(player.health()).isGreaterThan(10D);
  }

  @Test
  void punchingAnArmorStandSiphonsNothing() {
    learn(TragoulSoulSiphon.class, 5);
    FakeLiving stand = armorStand(0.5D, 61D, 2D);

    adapt.post(melee(stand, 6D));
    platform.scheduler().advance(2);

    assertThat(player.health()).isCloseTo(10D, within(0.001D));
  }

  @Test
  void globeDoesNotShareAHitWithArmorStands() {
    learn(TragoulGlobe.class, 5);
    FakeLiving stand = armorStand(0.5D, 61D, 2D);
    FakeLiving struck = MutationKit.zombie(world, 2.5D, 61D, 2D);
    struck.setHealth(20D);

    EntityDamageByEntityEvent hit = adapt.post(melee(struck, 6D));

    assertThat(stand.damageTaken()).isZero();
    assertThat(hit.damage()).isEqualTo(6D);
  }

  private FakeLiving armorStand(double x, double y, double z) {
    FakeLiving stand = world.add(new FakeLiving(Id.minecraft("armor_stand"), new Loc(world, x, y, z)));
    stand.trait(EntityTrait.ARMOR_STAND);
    stand.setHealth(20D);
    return stand;
  }

  @Test
  void thornsNeverReflectTheCastersOwnProjectileOntoThem() {
    learn(TragoulThorns.class, 5);
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(world, 0.5D, 62D, 0.5D)));
    arrow.setShooter(player);

    adapt.post(new EntityDamageByEntityEvent(player, arrow, player, DamageCause.PROJECTILE, Id.minecraft("arrow"), 3D,
        false, FinalDamage.IDENTITY));
    platform.scheduler().advance(2);

    assertThat(player.damageTaken()).isZero();
  }

  private EntityDamageByEntityEvent melee(EntityRef target, double damage) {
    return new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY);
  }

  private AbilityHitLiving probeZombie(Adaptation<?> probe, double x, double y, double z) {
    AbilityHitLiving zombie = new AbilityHitLiving(adapt, probe, Id.minecraft("zombie"), new Loc(world, x, y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setHealth(20D);
    return world.add(zombie);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("tragoul");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("tragoul").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new IllegalStateException(type.getSimpleName() + " is not registered");
  }
}
