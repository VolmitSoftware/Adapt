package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Brewing, third ability: Antidote Rim catches harmful brews on the shield and pours them back. */
class AntidoteRimTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "brewing", SkillBrewing.class);
    shield.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    shield.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    shield.bench.platform.host().effect(WEAKNESS, EffectCategory.HARMFUL, false);
    shield.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aSplashFromTheFrontIsCaughtNotApplied() {
    AntidoteRim rim = shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);
    FakeLiving witch = shield.zombie(0.5D, 4D);

    EntityPotionEffectEvent e = splash(witch, POISON, 900, 0);

    assertThat(e.isCancelled()).isTrue();
    assertThat(rim.held(shield.bench.player)).hasSize(1);
  }

  @Test
  void aSplashFromBehindIsAppliedNormally() {
    AntidoteRim rim = shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);

    EntityPotionEffectEvent e = splash(shield.zombie(0.5D, -4D), POISON, 900, 0);

    assertThat(e.isCancelled()).isFalse();
    assertThat(rim.held(shield.bench.player)).isEmpty();
  }

  @Test
  void theRimHoldsTwoAtTheFirstLevelAndKeepsTheStrongest() {
    AntidoteRim rim = shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);
    FakeLiving witch = shield.zombie(0.5D, 4D);

    splash(witch, POISON, 900, 0);
    splash(witch, SLOWNESS, 600, 2);
    splash(witch, WEAKNESS, 600, 1);

    assertThat(rim.held(shield.bench.player)).extracting(AntidoteRim.Caught::type).containsExactly(SLOWNESS, WEAKNESS);
  }

  @Test
  void theRimHoldsFourAtTheTopLevel() {
    AntidoteRim rim = shield.ability(AbilitySlot.THIRD, 3, AntidoteRim.class);
    FakeLiving witch = shield.zombie(0.5D, 4D);

    for (int i = 0; i < 5; i++) {
      splash(witch, POISON, 900, i);
    }

    assertThat(rim.held(shield.bench.player)).hasSize(4);
  }

  @Test
  void aBashPoursEverythingAtOneAndAHalfTimesTheLength() {
    AntidoteRim rim = shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);
    FakeLiving witch = shield.zombie(0.5D, 4D);
    splash(witch, POISON, 900, 0);
    splash(witch, SLOWNESS, 600, 1);

    BashLanded.post(shield.bench.player, witch, BashLanded.Source.BULWARK_BASH);

    assertThat(witch.effect(POISON).durationTicks()).isEqualTo(1350);
    assertThat(witch.effect(SLOWNESS).durationTicks()).isEqualTo(900);
    assertThat(witch.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(rim.held(shield.bench.player)).isEmpty();
  }

  @Test
  void aParryPoursEverything() {
    shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);
    FakeLiving witch = shield.zombie(0.5D, 4D);
    splash(witch, POISON, 900, 0);
    FakeLiving zombie = shield.zombie(0.5D, 1.5D);

    shield.parry(zombie);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(1350);
  }

  @Test
  void aPlayerTargetGetsTheCaughtLength() {
    shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);
    splash(shield.zombie(0.5D, 4D), POISON, 900, 0);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    BashLanded.post(shield.bench.player, rival, BashLanded.Source.BULWARK_BASH);

    assertThat(rival.effect(POISON).durationTicks()).isEqualTo(900);
  }

  @Test
  void aPouredEffectIsTaggedAndAnotherRimRefusesIt() {
    AntidoteRim rim = shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);
    FakeLiving witch = shield.zombie(0.5D, 4D);
    splash(witch, POISON, 900, 0);
    BashLanded.post(shield.bench.player, witch, BashLanded.Source.BULWARK_BASH);
    assertThat(AntidoteRim.poured(witch, POISON)).isTrue();

    AntidoteRim.mark(shield.bench.player, List.of(new AntidoteRim.Caught(POISON, 0, 900, 0D)),
        AdaptApi.clock().tick() + 20L);
    EntityPotionEffectEvent back = splash(witch, POISON, 1350, 0);

    assertThat(back.isCancelled()).isFalse();
    assertThat(rim.held(shield.bench.player)).isEmpty();
  }

  @Test
  void harmfulEffectsWearOffTwiceAsFastWhileBlockingAndHelpfulOnesAreUntouched() {
    shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);
    shield.bench.player.addEffect(EffectInstance.of(POISON, 400, 0));
    shield.bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));

    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();
    shield.bench.advance(10);

    assertThat(shield.bench.player.effect(POISON).durationTicks()).isEqualTo(390);
    assertThat(shield.bench.player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void harmfulEffectsWearOffFourTimesAsFastAtTheTopLevel() {
    shield.ability(AbilitySlot.THIRD, 3, AntidoteRim.class);
    shield.bench.player.addEffect(EffectInstance.of(POISON, 400, 0));

    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();
    shield.bench.advance(10);

    assertThat(shield.bench.player.effect(POISON).durationTicks()).isEqualTo(370);
  }

  @Test
  void theRimEmptiesOnDeath() {
    AntidoteRim rim = shield.ability(AbilitySlot.THIRD, 1, AntidoteRim.class);
    splash(shield.zombie(0.5D, 4D), POISON, 900, 0);

    shield.bench.adapt.post(new PlayerDeathEvent(shield.bench.player, null, null, null, DamageCause.ENTITY_ATTACK,
        List.of(), 0, false, false, 0, 0, 0));

    assertThat(rim.held(shield.bench.player)).isEmpty();
  }

  /** A harmful splash effect from {@code thrower} reaches the blocking player. */
  private EntityPotionEffectEvent splash(EntityRef thrower, Id type, int ticks, int amplifier) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    LivingRef player = shield.bench.player;
    EntityPotionEffectEvent e = new EntityPotionEffectEvent(player, type, null, EffectInstance.of(type, ticks, amplifier),
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_SPLASH);
    e.setSource(thrower);
    return shield.bench.adapt.post(e);
  }
}
