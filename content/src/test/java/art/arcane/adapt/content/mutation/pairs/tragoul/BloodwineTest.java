package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Brewing, third ability: Bloodwine holds potion effects in a fight for blood from Crimson Tide. */
class BloodwineTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id POISON = Id.minecraft("poison");
  private static final List<Id> BUFFS = List.of(Id.minecraft("speed"), Id.minecraft("strength"), Id.minecraft("haste"),
      Id.minecraft("jump_boost"), Id.minecraft("regeneration"), Id.minecraft("night_vision"),
      Id.minecraft("fire_resistance"), Id.minecraft("water_breathing"));

  @TempDir
  Path data;

  private ThornsHitsBench hits;
  private Bloodwine ability;
  private CrimsonTide tide;
  private PlayerRef player;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBrewing.class, "brewing");
    for (Id buff : BUFFS) {
      hits.bench.platform.host().effect(buff, EffectCategory.BENEFICIAL, false);
    }
    hits.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    player = hits.bench.player;
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  private void learn(int level) {
    hits.learn(AbilitySlot.THIRD, level);
    tide = hits.tide(1);
    ability = (Bloodwine) hits.bench.kit.adaptation("tragoul", "brewing", AbilitySlot.THIRD).getSignature();
    tide.fill(player, 8D);
  }

  private void fight() {
    FakeLiving zombie = hits.zombie(2.5D);
    new CombatTag.Feed().on(new EntityDamageByEntityEvent(zombie, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
  }

  private void drink(Id type, int ticks, int amplifier) {
    EffectInstance effect = EffectInstance.of(type, ticks, amplifier);
    player.addEffect(effect);
    post(type, effect, EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_DRINK);
  }

  private void post(Id type, EffectInstance effect, EntityPotionEffectEvent.Action action, EntityPotionEffectEvent.Cause cause) {
    hits.bench.adapt.post(new EntityPotionEffectEvent(player, type, null, effect, action, cause));
  }

  @Test
  void aDrunkEffectStopsCountingDownInAFight() {
    learn(1);
    drink(SPEED, 400, 1);
    fight();

    ability.pulse(player);

    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(420);
    assertThat(player.effect(SPEED).amplifier()).isEqualTo(1);
  }

  @Test
  void aSplashedEffectIsHeldToo() {
    learn(1);
    EffectInstance effect = EffectInstance.of(STRENGTH, 400, 0);
    player.addEffect(effect);
    post(STRENGTH, effect, EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_SPLASH);
    fight();

    ability.pulse(player);

    assertThat(player.effect(STRENGTH).durationTicks()).isEqualTo(420);
  }

  @Test
  void anEffectFromAnAbilityIsNeverHeld() {
    learn(1);
    EffectInstance effect = EffectInstance.of(SPEED, 400, 0);
    player.addEffect(effect);
    post(SPEED, effect, EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.PLUGIN);
    fight();

    ability.pulse(player);

    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void anEffectAnotherCauseReplacesLeavesTheHeldSet() {
    learn(1);
    drink(SPEED, 400, 0);
    post(SPEED, EffectInstance.of(SPEED, 600, 1), EntityPotionEffectEvent.Action.CHANGED,
        EntityPotionEffectEvent.Cause.BEACON);
    fight();

    ability.pulse(player);

    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(400);
    assertThat(ability.recorded(player)).isEmpty();
  }

  @Test
  void aRemovedEffectLeavesTheHeldSet() {
    learn(1);
    drink(SPEED, 400, 0);
    post(SPEED, null, EntityPotionEffectEvent.Action.REMOVED, EntityPotionEffectEvent.Cause.MILK);

    assertThat(ability.recorded(player)).isEmpty();
  }

  @Test
  void aHarmfulPotionEffectIsNeverHeld() {
    learn(1);
    EffectInstance effect = EffectInstance.of(POISON, 400, 0);
    player.addEffect(effect);
    post(POISON, effect, EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_SPLASH);
    fight();

    ability.pulse(player);

    assertThat(player.effect(POISON).durationTicks()).isEqualTo(400);
  }

  @Test
  void theHeldEffectKeepsItsFlags() {
    learn(1);
    EffectInstance effect = EffectInstance.of(SPEED, 400, 2).withAmbient(true).withParticles(false).withIcon(false);
    player.addEffect(effect);
    post(SPEED, effect, EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_DRINK);
    fight();

    ability.pulse(player);

    EffectInstance held = player.effect(SPEED);
    assertThat(held.ambient()).isTrue();
    assertThat(held.particles()).isFalse();
    assertThat(held.icon()).isFalse();
    assertThat(held.amplifier()).isEqualTo(2);
  }

  @Test
  void nothingIsHeldOutOfCombat() {
    learn(1);
    drink(SPEED, 400, 0);

    ability.pulse(player);

    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void nothingIsHeldWithAnEmptyReservoir() {
    learn(1);
    tide.draw(player, 100D);
    drink(SPEED, 400, 0);
    fight();

    ability.pulse(player);

    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void eachHeldEffectCostsBloodAtTheFirstLevel() {
    learn(1);
    drink(SPEED, 400, 0);
    drink(STRENGTH, 400, 0);
    fight();
    double before = tide.blood(player);

    ability.pulse(player);

    assertThat(before - tide.blood(player)).isCloseTo(0.6D, within(1.0E-6D));
  }

  @Test
  void theTopLevelPaysLessPerEffect() {
    learn(3);
    drink(SPEED, 400, 0);
    drink(STRENGTH, 400, 0);
    fight();
    double before = tide.blood(player);

    ability.pulse(player);

    assertThat(before - tide.blood(player)).isCloseTo(0.2D, within(1.0E-6D));
  }

  @Test
  void theBloodLeftOnlyPaysForWhatItCovers() {
    learn(1);
    drink(SPEED, 400, 0);
    drink(STRENGTH, 400, 0);
    fight();
    tide.draw(player, tide.blood(player) - 0.4D);

    ability.pulse(player);

    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(420);
    assertThat(player.effect(STRENGTH).durationTicks()).isEqualTo(400);
  }

  @Test
  void atMostSixEffectsAreHeld() {
    learn(1);
    for (int i = 0; i < 7; i++) {
      drink(BUFFS.get(i), 400, 0);
    }
    fight();

    ability.pulse(player);

    long held = BUFFS.subList(0, 7).stream().filter((Id type) -> player.effect(type).durationTicks() == 420).count();
    assertThat(held).isEqualTo(6L);
  }

  @Test
  void anEffectUnderThreeSecondsOrOverTenMinutesIsLeftToRunDown() {
    learn(1);
    drink(SPEED, 40, 0);
    drink(STRENGTH, 12_001, 0);
    fight();

    ability.pulse(player);

    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(40);
    assertThat(player.effect(STRENGTH).durationTicks()).isEqualTo(12_001);
  }

  @Test
  void healingDrunkAtFullHealthIsBankedInTheReservoir() {
    learn(1);
    tide.draw(player, 100D);
    player.setHealth(player.maxHealth());

    hits.bench.adapt.post(new EntityRegainHealthEvent(player, 4D, EntityRegainHealthEvent.Reason.MAGIC));

    assertThat(tide.blood(player)).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void healingThatHealsIsNotBanked() {
    learn(1);
    tide.draw(player, 100D);
    player.setHealth(10D);

    hits.bench.adapt.post(new EntityRegainHealthEvent(player, 4D, EntityRegainHealthEvent.Reason.MAGIC));

    assertThat(tide.blood(player)).isZero();
  }

  @Test
  void theFirstHeldSecondBubblesAndLaterOnesSwirlQuietly() {
    learn(1);
    drink(SPEED, 400, 0);
    fight();

    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      ability.pulse(player);
      ability.pulse(player);

      List<TragoulCueSpy.Sent> sent = spy.named("bloodwine");
      assertThat(sent).hasSize(2);
      assertThat(sent.get(0).args().integer("phase", -1)).isZero();
      assertThat(sent.get(1).args().integer("phase", -1)).isEqualTo(1);
    }
  }

  @Test
  void aSecondWithNothingHeldSendsNoCue() {
    learn(1);
    fight();

    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      ability.pulse(player);

      assertThat(spy.named("bloodwine")).isEmpty();
    }
  }
}
