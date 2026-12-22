package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Brewing, second ability: Contagion bursts the effects a dying creature carried onto the creatures around it. */
class ContagionTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving body;
  private FakeLiving near;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBrewing.class));
    archery = new Archery(bench);
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    body = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    near = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 10.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void dose(FakeLiving target, Id effect, int ticks, UUID owner, int chain) {
    target.addEffect(EffectInstance.of(effect, ticks, 0));
    EffectOwners.record(target, effect, owner, chain);
  }

  private void killWithArrow() {
    FakeProjectile arrow = archery.loose();
    bench.adapt.post(new EntityDeathEvent(body, bench.player, arrow, bench.player, DamageCause.PROJECTILE, List.of(), 0));
  }

  @Test
  void anArrowKillOnADosedCreatureBurstsItsEffectsAtTheFirstLevel() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 1);
    dose(body, POISON, 200, bench.player.uuid(), 0);

    killWithArrow();

    assertThat(near.hasEffect(POISON)).isTrue();
    assertThat(near.effect(POISON).durationTicks()).isBetween(1, 200);
    assertThat(EffectOwners.owner(near, POISON)).isEqualTo(bench.player.uuid());
    assertThat(EffectOwners.chain(near, POISON)).isEqualTo(1);
  }

  @Test
  void aLevelChangeWidensTheBurst() {
    near.moveTo(new art.arcane.adapt.platform.value.Loc(bench.world, 4.5D, SignatureBench.Y, 10.5D));
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 1);
    dose(body, POISON, 200, bench.player.uuid(), 0);
    killWithArrow();
    assertThat(near.hasEffect(POISON)).isFalse();

    bench.kit.learn("ranged", "brewing", AbilitySlot.SECOND, 3);
    body = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    dose(body, POISON, 200, bench.player.uuid(), 0);
    killWithArrow();

    assertThat(near.hasEffect(POISON)).isTrue();
  }

  @Test
  void theChainStopsAtTheLevelCap() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 1);
    dose(body, POISON, 200, bench.player.uuid(), 3);

    killWithArrow();

    assertThat(near.hasEffect(POISON)).isFalse();
  }

  @Test
  void aBodyOnTheLastLinkStillBurstsOnceMore() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 1);
    dose(body, POISON, 200, bench.player.uuid(), 2);

    killWithArrow();

    assertThat(EffectOwners.chain(near, POISON)).isEqualTo(3);
  }

  @Test
  void effectsTheArcherDidNotApplyDoNotBurst() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 3);
    dose(body, POISON, 200, UUID.randomUUID(), 0);
    body.addEffect(EffectInstance.of(SLOWNESS, 200, 0));

    killWithArrow();

    assertThat(near.hasEffect(POISON)).isFalse();
    assertThat(near.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aBurstCarriesTheTimeLeftAndNeverExtendsAnEffectTheTargetAlreadyHas() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 3);
    dose(body, POISON, 100, bench.player.uuid(), 0);
    near.addEffect(EffectInstance.of(POISON, 600, 0));

    killWithArrow();

    assertThat(near.effect(POISON).durationTicks()).isLessThanOrEqualTo(600);
    FakeLiving fresh = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 10.5D);
    dose(body, POISON, 100, bench.player.uuid(), 0);
    killWithArrow();
    assertThat(fresh.effect(POISON).durationTicks()).isLessThanOrEqualTo(100);
  }

  @Test
  void aKillThatIsNotAnArrowBurstsNothing() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 3);
    dose(body, POISON, 200, bench.player.uuid(), 0);

    bench.adapt.post(new EntityDeathEvent(body, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK, List.of(), 0));

    assertThat(near.hasEffect(POISON)).isFalse();
  }

  @Test
  void theArcherIsNeverDosedByTheirOwnBurst() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 3);
    bench.player.moveTo(new art.arcane.adapt.platform.value.Loc(bench.world, 1.5D, SignatureBench.Y, 10.5D));
    dose(body, POISON, 200, bench.player.uuid(), 0);

    killWithArrow();

    assertThat(bench.player.hasEffect(POISON)).isFalse();
  }
}
