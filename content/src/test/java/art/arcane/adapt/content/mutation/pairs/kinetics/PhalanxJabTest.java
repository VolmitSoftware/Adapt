package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** Kinetics leading Blocking, third ability: Phalanx Jab. */
class PhalanxJabTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakePlayer p;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "blocking", SkillBlocking.class);
    p = k.bench.player;
    k.holdSpear();
    p.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    p.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void theCouchedSpearJabsTheNearestHostileAtTheFirstLevelShare() {
    k.learn(AbilitySlot.THIRD, 1, PhalanxJab.class);
    FakeLiving near = k.zombie(0.5D, 2.5D);
    FakeLiving far = k.zombie(0.5D, 4D);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      couch();
      k.bench.advance(2);

      assertThat(near.damageTaken()).isCloseTo(6D, within(1.0E-9D));
      assertThat(far.damageTaken()).isZero();
      assertThat(spy.named("phalanx_jab")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 0);
    }
  }

  @Test
  void theTopLevelJabsForAFullSpearHit() {
    k.learn(AbilitySlot.THIRD, 3, PhalanxJab.class);
    FakeLiving zombie = k.zombie(0.5D, 2.5D);

    couch();
    k.bench.advance(2);

    assertThat(zombie.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void oneJabPerAttackCooldown() {
    k.learn(AbilitySlot.THIRD, 1, PhalanxJab.class);
    k.zombie(0.5D, 2.5D);

    couch();
    k.bench.advance(20);
    assertThat(p.attacked()).hasSize(1);

    p.attackStrength(1F, true);
    k.bench.advance(2);
    assertThat(p.attacked()).hasSize(2);
  }

  @Test
  void theFrontIsGuardedAndTheBackIsOpen() {
    k.learn(AbilitySlot.THIRD, 1, PhalanxJab.class);
    p.attackStrength(0F, true);
    couch();

    EntityDamageByEntityEvent front = hitBy(k.zombie(0.5D, 2D), 4D);
    EntityDamageByEntityEvent back = hitBy(k.zombie(0.5D, -1.5D), 4D);

    assertThat(front.isCancelled()).isTrue();
    assertThat(p.inventory().offHand().damage()).isEqualTo(4);
    assertThat(back.isCancelled()).isFalse();
    assertThat(p.isBlocking()).isFalse();
  }

  @Test
  void noOffHandShieldMeansNoGuardAndNoJab() {
    k.learn(AbilitySlot.THIRD, 3, PhalanxJab.class);
    p.inventory().setOffHand(FakeItem.empty());
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    couch();
    k.bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(hitBy(k.zombie(0.5D, 2D), 4D).isCancelled()).isFalse();
  }

  @Test
  void anAxeDisablesTheGuardAndTheJabs() {
    k.learn(AbilitySlot.THIRD, 1, PhalanxJab.class);
    p.attackStrength(0F, true);
    couch();
    FakeLiving axeman = k.zombie(0.5D, 2D);
    axeman.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    assertThat(hitBy(axeman, 4D).isCancelled()).isTrue();
    assertThat(p.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(100);
    assertThat(hitBy(k.zombie(0.5D, 2D), 4D).isCancelled()).isFalse();
    p.attackStrength(1F, true);
    k.bench.advance(2);
    assertThat(p.attacked()).isEmpty();
  }

  @Test
  void neverStartsAFightWithAPlayerOrAPassiveCreature() {
    k.learn(AbilitySlot.THIRD, 3, PhalanxJab.class);
    k.bench.platform.player("Bystander", 0.5D, SignatureBench.Y, 2.5D);
    k.bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(k.bench.world, 1D, SignatureBench.Y, 2D)));

    couch();
    k.bench.advance(2);

    assertThat(p.attacked()).isEmpty();
  }

  @Test
  void aPlayerWhoHitYouIsJabbedAtThePlayerShare() {
    k.learn(AbilitySlot.THIRD, 3, PhalanxJab.class);
    FakePlayer rival = k.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    hitBy(rival, 2D);

    couch();
    k.bench.advance(2);

    assertThat(p.attacked()).containsExactly(rival);
    assertThat(rival.damageTaken()).isCloseTo(5D, within(1.0E-9D));
  }

  private void couch() {
    p.setActiveItem(p.inventory().mainHand());
    p.setHandRaised(true);
    k.bench.adapt.post(new PlayerInteractEvent(p, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, p.inventory().mainHand(),
        null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private EntityDamageByEntityEvent hitBy(FakeLiving attacker, double damage) {
    return k.bench.adapt.post(new EntityDamageByEntityEvent(p, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
