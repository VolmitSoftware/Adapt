package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.PotionRecord;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Brewing, third ability: Battle Brew drives the brewed effects up a level with every kill. */
class BattleBrewTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id POISON = Id.minecraft("poison");
  private static final int BREWED = 3600;

  @TempDir
  Path data;

  private KineticsBench k;
  private final PotionRecord.Listener record = new PotionRecord.Listener();

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "brewing", SkillBrewing.class);
    k.bench.platform.host().effect(STRENGTH, EffectCategory.BENEFICIAL, false);
    k.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    k.bench.platform.host().effect(RESISTANCE, EffectCategory.BENEFICIAL, false);
    k.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    record.on(new AdaptStoppingEvent());
    k.close();
  }

  @Test
  void aKillRaisesTheDrunkStrengthByOneLevelForTenSeconds() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(STRENGTH, BREWED, 1);

    kill();

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(2);
    assertThat(k.bench.player.effect(STRENGTH).durationTicks()).isEqualTo(200);
  }

  @Test
  void whenTheOverlayEndsTheBrewedLevelAndItsRemainingTimeComeBack() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(STRENGTH, BREWED, 1);
    kill();

    k.bench.advance(205);

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
    assertThat(k.bench.player.effect(STRENGTH).durationTicks()).isCloseTo(BREWED - 205, within(10));
  }

  @Test
  void levelOneStopsAtOneExtraLevelAndAFurtherKillOnlyRefreshesTheTime() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(STRENGTH, BREWED, 1);
    kill();
    k.bench.advance(100);

    kill();

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(2);
    k.bench.advance(150);
    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(2);
    k.bench.advance(60);
    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
  }

  @Test
  void eachKillPicksTheEffectWithTheLowestBonusStrengthFirstAndLevelThreeGoesTwoDeep() {
    k.learn(AbilitySlot.THIRD, 3, BattleBrew.class);
    drink(SPEED, BREWED, 1);
    drink(STRENGTH, BREWED, 1);

    kill();
    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(2);
    assertThat(k.bench.player.effect(SPEED).amplifier()).isEqualTo(1);
    kill();
    assertThat(k.bench.player.effect(SPEED).amplifier()).isEqualTo(2);
    kill();
    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(3);
    kill();
    assertThat(k.bench.player.effect(SPEED).amplifier()).isEqualTo(3);
    kill();
    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(3);
    assertThat(k.bench.player.effect(SPEED).amplifier()).isEqualTo(3);
  }

  @Test
  void aBeaconStrengthIsNeverRaised() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, 200, 1).withAmbient(true));

    kill();

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
  }

  @Test
  void aSplashThatLandedOnYouCounts() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    ItemRef splash = Potions.of(Potions.Type.SPLASH).addEffect(EffectInstance.of(STRENGTH, BREWED, 1)).build();
    FakeProjectile thrown = k.bench.world.add(new FakeProjectile(splash.type(), k.bench.player.location()));
    thrown.setShooter(k.bench.player);
    thrown.setItem(splash);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    affected.put(k.bench.player, 1D);
    record.on(new PotionSplashEvent(thrown, splash, Brews.effects(splash), affected));
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, BREWED, 1));

    kill();

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(2);
  }

  @Test
  void anEffectNothingBrewedIsNeverRaised() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, BREWED, 1));

    kill();

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
  }

  @Test
  void aSpawnerMobKillRaisesNothing() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(STRENGTH, BREWED, 1);
    FakeLiving farmed = k.zombie(1.5D, 0.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    kill(farmed);

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
  }

  @Test
  void resistanceAndHarmfulEffectsAreNeverRaised() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(RESISTANCE, BREWED, 1);
    drink(POISON, 400, 0);

    kill();

    assertThat(k.bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
    assertThat(k.bench.player.effect(POISON).amplifier()).isZero();
  }

  @Test
  void aKillWithoutAMaceOrSpearRaisesNothing() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(STRENGTH, BREWED, 1);
    k.bench.player.holding(FakeItem.of("stick"));

    kill();

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
  }

  @Test
  void milkEndsTheRecordSoNothingIsRaisedAfterIt() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(STRENGTH, BREWED, 1);
    kill();
    k.bench.player.removeEffect(STRENGTH);
    k.bench.adapt.post(new EntityPotionEffectEvent(k.bench.player, STRENGTH, EffectInstance.of(STRENGTH, 100, 2), null,
        EntityPotionEffectEvent.Action.REMOVED, EntityPotionEffectEvent.Cause.MILK));
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, BREWED, 1));

    kill();

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
    k.bench.advance(210);
    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
  }

  @Test
  void levelTwoTopsTheBrewedTimeUpToSixtySeconds() {
    k.learn(AbilitySlot.THIRD, 2, BattleBrew.class);
    drink(STRENGTH, 400, 1);
    kill();

    k.bench.advance(205);

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
    assertThat(k.bench.player.effect(STRENGTH).durationTicks()).isGreaterThan(900);
  }

  @Test
  void theOverlayNeverOutlivesAShortBrew() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(STRENGTH, 100, 1);

    kill();

    assertThat(k.bench.player.effect(STRENGTH).durationTicks()).isEqualTo(100);
  }

  @Test
  void leavingPutsTheBrewedLevelBackAtOnce() {
    k.learn(AbilitySlot.THIRD, 1, BattleBrew.class);
    drink(STRENGTH, BREWED, 1);
    kill();

    k.bench.adapt.post(new PlayerQuitEvent(k.bench.player));

    assertThat(k.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
    assertThat(k.bench.player.effect(STRENGTH).durationTicks()).isGreaterThan(BREWED - 50);
  }

  private void drink(Id effect, int ticks, int amplifier) {
    ItemRef potion = Potions.of(Potions.Type.REGULAR).addEffect(EffectInstance.of(effect, ticks, amplifier)).build();
    record.on(new PlayerItemConsumeEvent(k.bench.player, potion, Hand.MAIN_HAND, null));
    k.bench.player.addEffect(EffectInstance.of(effect, ticks, amplifier));
  }

  private void kill() {
    kill(k.zombie(1.5D, 0.5D));
  }

  private void kill(FakeLiving victim) {
    k.bench.adapt.post(new EntityDeathEvent(victim, k.bench.player, k.bench.player, k.bench.player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0));
  }
}
