package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Blocking, second ability: Braced Fury turns a stopped hit into Blood Frenzy and Apex stacks. */
class BracedFuryTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private final List<BloodFrenzy.Grant> grants = new ArrayList<>();
  private Subscription frenzies = Subscription.NONE;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "blocking", SkillBlocking.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("blocking", MirrorGuard.class, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    hunter.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    hunter.bench.player.setBlocking(true);
    hunter.bench.player.setHealth(10D);
    frenzies = BloodFrenzy.onFrenzy((BloodFrenzy.Grant grant) -> {
      if (grant.cause() == BloodFrenzy.Cause.ABILITY) {
        grants.add(grant);
      }
    });
  }

  @AfterEach
  void stop() {
    frenzies.cancel();
    hunter.close();
  }

  @Test
  void aBlockedMeleeHitSetsOffBloodFrenzyChargesHungerAndAddsAStack() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    block(melee(zombie));
    hunter.bench.advance(1);

    assertThat(grants).hasSize(1);
    assertThat(hunter.bench.player.hasEffect(HunterStruck.HUNGER)).isTrue();
    assertThat(stacks(zombie)).isEqualTo(1);
  }

  @Test
  void aBlockedMobArrowFiresToo() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob skeleton = hunter.mob("skeleton", 0.5D, 8.5D);

    block(arrow(skeleton));

    assertThat(grants).hasSize(1);
    assertThat(stacks(skeleton)).isEqualTo(1);
  }

  @Test
  void anOwnerlessArrowFromADispenserNeverCounts() {
    hunter.relearn(AbilitySlot.SECOND, 3);

    block(arrow(null));

    assertThat(grants).isEmpty();
  }

  @Test
  void aSecondBlockInsideTheIntervalDoesNotFireAgain() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    BracedFury fury = hunter.bench.handler("hunter", "blocking", AbilitySlot.SECOND, BracedFury.class);

    block(melee(zombie));
    boolean ready = hunter.bench.ready(fury);
    block(melee(zombie));

    assertThat(ready).isFalse();
    assertThat(grants).hasSize(1);
    assertThat(stacks(zombie)).isEqualTo(1);
    assertThat(fury.cooldownMillis(1)).isEqualTo(1_500L);
    assertThat(fury.cooldownMillis(3)).isEqualTo(1_000L);
  }

  @Test
  void levelThreeAddsTwoStacks() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    block(melee(zombie));

    assertThat(stacks(zombie)).isEqualTo(2);
  }

  @Test
  void aHitStoppedWithoutARaisedShieldDoesNotCount() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    hunter.bench.player.setBlocking(false);

    block(melee(hunter.zombie(0.5D, 2.5D)));

    assertThat(grants).isEmpty();
  }

  private int stacks(EntityRef target) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  private void block(EntityDamageByEntityEvent hit) {
    MirrorGuard.notifyBlocked(hunter.bench.player, hit);
  }

  private EntityDamageByEntityEvent melee(HunterMob attacker) {
    return new EntityDamageByEntityEvent(hunter.bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY);
  }

  /** An arrow from {@code shooter}, or from no one as a dispenser fires it, at the bench player. */
  private EntityDamageByEntityEvent arrow(EntityRef shooter) {
    FakeProjectile arrow = hunter.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(hunter.bench.world, 0.5D, SignatureBench.Y + 1D, 6.5D)));
    arrow.setShooter(shooter);
    hunter.bench.platform.host().track(arrow);
    return new EntityDamageByEntityEvent(hunter.bench.player, arrow, shooter == null ? arrow : shooter,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 3D, false, FinalDamage.IDENTITY);
  }
}
