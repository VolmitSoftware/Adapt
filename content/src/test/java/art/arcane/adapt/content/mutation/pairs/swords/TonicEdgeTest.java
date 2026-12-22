package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.PotionRecord;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Brewing, second ability: Tonic Edge turns drunk potion buffs into sword damage and kill time. */
class TonicEdgeTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id ABSORPTION = Id.minecraft("absorption");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Id WATER_BREATHING = Id.minecraft("water_breathing");

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;
  private final PotionRecord.Listener listener = new PotionRecord.Listener();

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillBrewing.class));
    for (Id buff : new Id[]{STRENGTH, SPEED, HASTE, ABSORPTION, FIRE_RESISTANCE, REGENERATION, NIGHT_VISION, WATER_BREATHING}) {
      swords.bench.platform.host().effect(buff, EffectCategory.BENEFICIAL, false);
    }
    zombie = TargetingMob.monster(swords.bench, 1.5D, 0.5D);
    zombie.setHealth(200D);
  }

  @AfterEach
  void stop() {
    listener.on(new AdaptStoppingEvent());
    swords.close();
  }

  @Test
  void twoDrunkBuffsAddTwelvePercentAtLevelOne() {
    learn(1);
    drink(EffectInstance.of(STRENGTH, 600, 0));
    drink(EffectInstance.of(SPEED, 600, 0));

    assertThat(strike().damage()).isCloseTo(11.2D, org.assertj.core.data.Offset.offset(1e-9));
  }

  @Test
  void theLevelScalesTheBonus() {
    learn(3);
    drink(EffectInstance.of(STRENGTH, 600, 0));
    drink(EffectInstance.of(SPEED, 600, 0));

    assertThat(strike().damage()).isCloseTo(12D, org.assertj.core.data.Offset.offset(1e-9));
  }

  @Test
  void aBuffFromAnAdaptationOrAGoldenAppleCountsForNothing() {
    learn(3);
    swords.bench.player.addEffect(EffectInstance.of(HASTE, 600, 0));
    swords.bench.player.addEffect(EffectInstance.of(ABSORPTION, 600, 0));

    assertThat(strike().damage()).isEqualTo(10D);
  }

  @Test
  void onlyFiveEffectsCount() {
    learn(1);
    for (Id buff : new Id[]{STRENGTH, SPEED, FIRE_RESISTANCE, REGENERATION, NIGHT_VISION, WATER_BREATHING}) {
      drink(EffectInstance.of(buff, 600, 0));
    }

    assertThat(strike().damage()).isCloseTo(13D, org.assertj.core.data.Offset.offset(1e-9));
  }

  @Test
  void aHitWithoutASwordAddsNothing() {
    learn(1);
    drink(EffectInstance.of(STRENGTH, 600, 0));
    swords.bench.player.holding(FakeItem.tool("iron_axe", 250));

    assertThat(strike().damage()).isEqualTo(10D);
  }

  @Test
  void aStrongerPotionReplacesTheRecordAndItsCap() {
    learn(1);
    drink(EffectInstance.of(STRENGTH, 600, 0));
    drink(EffectInstance.of(STRENGTH, 400, 1));

    assertThat(PotionRecord.given(swords.bench.player, STRENGTH)).isEqualTo(new PotionRecord.Entry(1, 400));
  }

  @Test
  void aKillGivesTimeBackButNeverPastWhatThePotionGave() {
    learn(1);
    drink(EffectInstance.of(STRENGTH, 600, 0));
    swords.bench.player.addEffect(EffectInstance.of(STRENGTH, 200, 0));

    swords.kill(zombie);
    assertThat(swords.bench.player.effect(STRENGTH).durationTicks()).isEqualTo(240);

    swords.bench.player.addEffect(EffectInstance.of(STRENGTH, 590, 0));
    swords.kill(TargetingMob.monster(swords.bench, 2.5D, 0.5D));
    assertThat(swords.bench.player.effect(STRENGTH).durationTicks()).isEqualTo(600);
  }

  @Test
  void theKillTimeScalesWithTheLevel() {
    learn(3);
    drink(EffectInstance.of(STRENGTH, 600, 0));
    swords.bench.player.addEffect(EffectInstance.of(STRENGTH, 200, 0));

    swords.kill(zombie);

    assertThat(swords.bench.player.effect(STRENGTH).durationTicks()).isEqualTo(280);
  }

  @Test
  void milkClearsTheRecordAndTheBonusWithIt() {
    learn(1);
    drink(EffectInstance.of(STRENGTH, 600, 0));
    swords.bench.player.removeEffect(STRENGTH);
    listener.on(new EntityPotionEffectEvent(swords.bench.player, STRENGTH, EffectInstance.of(STRENGTH, 600, 0), null,
        EntityPotionEffectEvent.Action.REMOVED, EntityPotionEffectEvent.Cause.MILK));

    assertThat(strike().damage()).isEqualTo(10D);
  }

  @Test
  void aKillWithoutASwordGivesNoTime() {
    learn(1);
    drink(EffectInstance.of(STRENGTH, 600, 0));
    swords.bench.player.addEffect(EffectInstance.of(STRENGTH, 200, 0));
    swords.bench.player.holding(FakeItem.tool("iron_axe", 250));

    swords.kill(zombie);

    assertThat(swords.bench.player.effect(STRENGTH).durationTicks()).isEqualTo(200);
  }

  private EntityDamageByEntityEvent strike() {
    return swords.bench.kit.hit(swords.bench.player, zombie, 10D, false);
  }

  /** Drinks a potion giving {@code effect}: the player gets it and the record notes it. */
  private void drink(EffectInstance effect) {
    swords.bench.player.addEffect(effect);
    listener.on(new PlayerItemConsumeEvent(swords.bench.player, Potions.of(Potions.Type.REGULAR).addEffect(effect).build(),
        Hand.MAIN_HAND, null));
  }

  private void learn(int level) {
    swords.bench.ability("swords", "brewing", AbilitySlot.SECOND, level);
    assertThat(swords.bench.handler("swords", "brewing", AbilitySlot.SECOND, TonicEdge.class)).isNotNull();
  }
}
