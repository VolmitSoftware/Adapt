package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

/** Blocking leading Swords, second ability: Interposed Mark makes your sword hit harder on what Interpose covered. */
class InterposedMarkTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "swords", SkillSwords.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aHitOnAVillagerBesideYourShieldMarksTheAttacker() {
    shield.ability(AbilitySlot.SECOND, 1, InterposedMark.class);
    ShieldMob villager = villager(2.5D, 0.5D);
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    blocking();

    hit(villager, attacker);

    assertThat(swordHit(attacker)).isCloseTo(11.5D, within(0.001D));
  }

  @Test
  void aHitOnAnAllyAtFullHealthMarksWithoutSneaking() {
    shield.ability(AbilitySlot.SECOND, 1, InterposedMark.class);
    FakePlayer ally = shield.bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    blocking();

    shield.hitAlly(ally, attacker, 6D);

    assertThat(swordHit(attacker)).isCloseTo(11.5D, within(0.001D));
  }

  @Test
  void yourPetsAttackerIsMarked() {
    shield.ability(AbilitySlot.SECOND, 1, InterposedMark.class);
    ShieldMob wolf = ShieldMob.pet(shield.bench.platform, shield.bench.player, 2.5D, 0.5D);
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    blocking();

    hit(wolf, attacker);

    assertThat(swordHit(attacker)).isCloseTo(11.5D, within(0.001D));
  }

  @Test
  void theTopLevelMarksHarderAndOnlyTheSwordGainsIt() {
    shield.ability(AbilitySlot.SECOND, 3, InterposedMark.class);
    FakePlayer ally = shield.bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    blocking();
    shield.hitAlly(ally, attacker, 6D);

    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 10D, false).damage()).isCloseTo(10D, within(0.001D));
    assertThat(swordHit(attacker)).isCloseTo(13.5D, within(0.001D));
  }

  @Test
  void aHitOnYourOwnShieldMarksNothing() {
    shield.ability(AbilitySlot.SECOND, 3, InterposedMark.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    FakeLiving bystander = shield.zombie(1.5D, 2.5D);

    shield.blocked(attacker, 3D);

    // The block readies a one-shot sword bonus of its own; the bystander's hit spends it.
    swordHit(bystander);

    assertThat(swordHit(attacker)).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aHitSevenBlocksAwayMarksNothing() {
    shield.ability(AbilitySlot.SECOND, 3, InterposedMark.class);
    ShieldMob villager = villager(7.5D, 0.5D);
    FakeLiving attacker = shield.zombie(7.5D, 2.5D);
    blocking();

    hit(villager, attacker);

    assertThat(swordHit(attacker)).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aLoweredShieldMarksNothing() {
    shield.ability(AbilitySlot.SECOND, 3, InterposedMark.class);
    ShieldMob villager = villager(2.5D, 0.5D);
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    shield.shield();

    hit(villager, attacker);

    assertThat(swordHit(attacker)).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aSecondHitWithinTheCooldownMarksNoNewAttacker() {
    shield.ability(AbilitySlot.SECOND, 3, InterposedMark.class);
    ShieldMob villager = villager(2.5D, 0.5D);
    FakeLiving first = shield.zombie(2.5D, 2.5D);
    FakeLiving second = shield.zombie(3.5D, 1.5D);
    blocking();

    hit(villager, first);
    hit(villager, second);

    assertThat(swordHit(second)).isCloseTo(10D, within(0.001D));
    assertThat(swordHit(first)).isCloseTo(13.5D, within(0.001D));
  }

  private void blocking() {
    shield.shield();
    shield.bench.player.setBlocking(true);
  }

  private double swordHit(FakeLiving target) {
    shield.bench.player.setBlocking(false);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    return shield.bench.kit.hit(shield.bench.player, target, 10D, false).damage();
  }

  private ShieldMob villager(double x, double z) {
    ShieldMob villager = shield.bench.platform.world().add(new ShieldMob(Id.minecraft("villager"),
        new Loc(shield.bench.world, x, SignatureBench.Y, z)));
    villager.trait(EntityTrait.VILLAGER);
    villager.setHealth(20D);
    shield.bench.platform.host().track(villager);
    return villager;
  }

  private EntityDamageByEntityEvent hit(LivingRef victim, LivingRef attacker) {
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(victim, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
  }
}
