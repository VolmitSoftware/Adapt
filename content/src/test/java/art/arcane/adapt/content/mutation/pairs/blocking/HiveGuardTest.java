package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Herbalism, first ability: every blocked melee hit releases a bee that swarms the attacker. */
class HiveGuardTest {
  private static final Id BEE = Id.minecraft("bee");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "herbalism", SkillHerbalism.class);
    shield.bench.world.spawns(BEE, (Loc at) -> bee(at));
  }

  @AfterEach
  void stop() {
    SummonedBees.forget(shield.bench.player.uuid());
    shield.close();
  }

  @Test
  void aBlockedMeleeHitReleasesOneBeeThatTargetsTheAttacker() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.bench.advance(2);

    List<ShieldMob> bees = bees();
    assertThat(bees).hasSize(1);
    assertThat(SummonedBees.isSummoned(bees.get(0))).isTrue();
    assertThat(bees.get(0).target()).isSameAs(attacker);
  }

  @Test
  void levelOneKeepsAtMostThreeBeesAlive() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    blockTimes(attacker, 8);

    assertThat(bees()).hasSize(3);
  }

  @Test
  void levelThreeKeepsAtMostSixBeesAlive() {
    shield.ability(AbilitySlot.FIRST, 3, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    blockTimes(attacker, 9);

    assertThat(bees()).hasSize(6);
  }

  @Test
  void aBeeStingsThreeTimesThenFliesOffAndPoisonsEachTime() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 3D);
    shield.bench.advance(2);
    ShieldMob bee = bees().get(0);

    for (int sting = 0; sting < 3; sting++) {
      sting(bee, attacker);
    }
    shield.bench.advance(2);

    assertThat(attacker.damageTaken()).isCloseTo(6D, within(0.001D));
    assertThat(attacker.hasEffect(POISON)).isTrue();
    assertThat(bee.target()).isNull();
    assertThat(bee.isValid()).isFalse();
  }

  @Test
  void aStingIsHeardWhereItLands() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 3D);
    shield.bench.advance(2);

    sting(bees().get(0), attacker);

    assertThat(shield.bench.platform.fx().played(Sounds.ENTITY_BEE_STING)
        || shield.bench.player.heardSounds().contains(Sounds.ENTITY_BEE_STING)).isTrue();
  }

  @Test
  void aReleasedBeeDropsNothing() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 3D);
    shield.bench.advance(2);
    ShieldMob bee = bees().get(0);
    EntityDeathEvent death = new EntityDeathEvent(bee, null, null, null, DamageCause.CUSTOM,
        new ArrayList<>(List.of(shield.bench.platform.items().create(Id.minecraft("honeycomb"), 1))), 3);

    shield.bench.adapt.post(death);

    assertThat(death.drops()).isEmpty();
    assertThat(death.droppedExp()).isZero();
  }

  @Test
  void aReleasedBeeVanishesAfterFifteenSeconds() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    shield.blocked(shield.zombie(0.5D, 2.5D), 3D);
    shield.bench.advance(2);
    assertThat(bees()).hasSize(1);

    shield.bench.advance(300);

    assertThat(bees()).isEmpty();
  }

  @Test
  void theSwarmGoesWhenThePlayerLeaves() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    shield.blocked(shield.zombie(0.5D, 2.5D), 3D);
    shield.bench.advance(2);

    shield.bench.adapt.post(new PlayerQuitEvent(shield.bench.player));
    shield.bench.advance(2);

    assertThat(bees()).isEmpty();
  }

  @Test
  void aSecondAttackerThatHitsYouGetsABeeToo() {
    shield.ability(AbilitySlot.FIRST, 3, HiveGuard.class);
    FakeLiving first = shield.zombie(0.5D, 2.5D);
    FakeLiving second = shield.zombie(1.5D, 2.5D);
    shield.blocked(first, 3D);
    shield.bench.advance(1);
    shield.blocked(first, 3D);
    shield.bench.advance(2);

    shield.bench.player.setBlocking(false);
    shield.struck(second, 3D);
    shield.bench.advance(3);

    assertThat(bees()).anySatisfy((ShieldMob bee) -> assertThat(bee.target()).isSameAs(second));
    assertThat(bees()).anySatisfy((ShieldMob bee) -> assertThat(bee.target()).isSameAs(first));
  }

  @Test
  void wildBeesNearbyJoinTheStinging() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    ShieldMob wild = bee(new Loc(shield.bench.world, 4.5D, 62D, 2.5D));
    shield.bench.world.add(wild);

    shield.blocked(attacker, 3D);
    shield.bench.advance(2);

    assertThat(wild.target()).isSameAs(attacker);
    assertThat(SummonedBees.isSummoned(wild)).isFalse();
  }

  @Test
  void aBlockedArrowReleasesNoBee() {
    shield.ability(AbilitySlot.FIRST, 3, HiveGuard.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    arrow.setShooter(archer);
    arrow.setVelocity(new Vec3(0, 0, -1));
    shield.shield();
    shield.bench.player.setBlocking(true);

    shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, archer, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
    shield.bench.advance(3);

    assertThat(bees()).isEmpty();
  }

  @Test
  void aProtectedAttackerGetsNoBee() {
    shield.ability(AbilitySlot.FIRST, 3, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    attacker.setInvulnerable(true);

    shield.blocked(attacker, 3D);
    shield.bench.advance(3);

    assertThat(bees()).isEmpty();
  }

  private void sting(ShieldMob bee, LivingRef target) {
    shield.bench.adapt.post(new EntityDamageByEntityEvent(target, bee, bee, DamageCause.ENTITY_ATTACK,
        Id.minecraft("sting"), 2D, false, FinalDamage.IDENTITY));
  }

  private List<ShieldMob> bees() {
    List<ShieldMob> found = new ArrayList<>();
    for (EntityRef entity : shield.bench.world.entities()) {
      if (entity instanceof ShieldMob mob && BEE.equals(mob.type()) && mob.isValid()) {
        found.add(mob);
      }
    }
    return found;
  }

  private ShieldMob bee(Loc at) {
    ShieldMob bee = new ShieldMob(BEE, at);
    bee.trait(EntityTrait.ANIMAL);
    shield.bench.platform.host().track(bee);
    return bee;
  }

  private void blockTimes(FakeLiving attacker, int hits) {
    for (int hit = 0; hit < hits; hit++) {
      shield.blocked(attacker, 3D);
      shield.bench.advance(1);
    }
    shield.bench.advance(1);
  }
}
