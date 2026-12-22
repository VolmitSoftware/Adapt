package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Blocking, third ability: a parry sends the pack at the attacker. */
class AnsweringPackTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final double BASE = 10D;

  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBlocking.class, "blocking", AbilitySlot.THIRD);
    pets.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void ready(int level) {
    pets.learn(level);
    pets.upgrade("blocking", MirrorGuard.class, 1);
  }

  private void raise() {
    pets.bench.adapt.post(new PlayerInteractEvent(pets.player, InteractAction.RIGHT_CLICK_AIR, null,
        pets.player.inventory().offHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void parry(PetMob attacker, double damage) {
    raise();
    pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
    pets.bench.advance(2);
  }

  private double bonus(PetMob wolf, PetMob target) {
    return pets.bite(wolf, target, BASE).damage() - BASE;
  }

  private static double attack(PetMob wolf, double fallback) {
    double attack = wolf.attributeValue(Attributes.ATTACK_DAMAGE);
    return Double.isNaN(attack) || attack <= 0D ? fallback : attack;
  }

  @Test
  void aParryMakesEveryPetInRangeTargetLeapAndBiteHarder() {
    ready(1);
    PetMob near = pets.wolf(-3.5D, 0.5D);
    PetMob far = pets.wolf(12.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 2.5D);

    parry(zombie, 6D);

    assertThat(near.target()).isSameAs(zombie);
    assertThat(far.target()).isSameAs(zombie);
    assertThat(near.velocity().lengthSquared()).isPositive();
    assertThat(near.hasEffect(STRENGTH)).isTrue();
    assertThat(bonus(near, zombie)).isCloseTo(attack(near, 4D) * 0.5D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelReachesFartherAndBitesHarder() {
    ready(3);
    PetMob distant = pets.wolf(0.5D, -28.5D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 2.5D);

    parry(zombie, 6D);

    assertThat(distant.target()).isSameAs(zombie);
    assertThat(bonus(distant, zombie)).isCloseTo(attack(distant, 4D), within(1.0E-9D));
  }

  @Test
  void aPetBeyondTheLevelRadiusStaysOut() {
    ready(1);
    PetMob distant = pets.wolf(0.5D, -28.5D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 2.5D);

    parry(zombie, 6D);

    assertThat(distant.target()).isNull();
  }

  @Test
  void aMeleeAttackerIsStaggeredWithSlownessTwo() {
    ready(1);
    pets.wolf(-3.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 2.5D);

    parry(zombie, 6D);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(20);
  }

  @Test
  void aCancelledShotSendsThePackAtTheShooterWithoutAStagger() {
    ready(1);
    PetMob wolf = pets.wolf(-3.5D, 0.5D);
    PetMob skeleton = pets.enemy("skeleton", 0.5D, 8.5D);
    raise();
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 0.5D, 62D, 4.5D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1D));

    EntityDamageByEntityEvent shot = pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.player, arrow, skeleton,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY));
    pets.bench.advance(2);

    assertThat(shot.isCancelled()).as("Mirror Guard cancelled the shot").isTrue();
    assertThat(wolf.target()).isSameAs(skeleton);
    assertThat(skeleton.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aParriedPlayerOnlyStumblesForHalfASecond() {
    ready(1);
    pets.wolf(-3.5D, 0.5D);
    FakePlayer rival = pets.bench.platform.player("Rival", 0.5D, 61D, 2.5D);

    raise();
    pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 6D, false, FinalDamage.IDENTITY));
    pets.bench.advance(2);

    assertThat(rival.effect(SLOWNESS).amplifier()).isZero();
    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(10);
  }

  @Test
  void aHitThatIsNotParriedDoesNothing() {
    ready(1);
    PetMob wolf = pets.wolf(-3.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 2.5D);

    pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
    pets.bench.advance(2);

    assertThat(wolf.target()).isNull();
  }

  @Test
  void nothingHappensWithoutPetsOrWhereTheTargetMayNotBeHarmed() {
    ready(1);
    PetMob zombie = pets.enemy("zombie", 0.5D, 2.5D);
    parry(zombie, 6D);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();

    PetMob wolf = pets.wolf(-3.5D, 0.5D);
    PetMob second = pets.enemy("zombie", 0.5D, 2.6D);
    Protector noPve = new NoPve();
    AdaptApi.protection().register(noPve);
    try {
      parry(second, 6D);
    } finally {
      AdaptApi.protection().unregister(noPve);
    }

    assertThat(wolf.target()).isNull();
  }

  @Test
  void aPetsBiteOnYouNeverSendsThePack() {
    ready(1);
    PetMob wolf = pets.wolf(-3.5D, 0.5D);
    PetMob own = pets.wolf(0.5D, 2.5D);

    parry(own, 6D);

    assertThat(wolf.target()).isNull();
  }

  private static final class NoPve implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVE;
    }
  }
}
