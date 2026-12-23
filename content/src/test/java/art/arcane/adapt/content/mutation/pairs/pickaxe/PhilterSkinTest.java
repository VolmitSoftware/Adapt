package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Brewing, third ability: Philter Skin refuses mob and world poisons for potion time. */
class PhilterSkinTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id MINING_FATIGUE = Id.minecraft("mining_fatigue");
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Id SPEED = Id.minecraft("speed");
  private static final int BREWED = 3_600;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBrewing.class));
    for (Id effect : List.of(NIGHT_VISION, SPEED)) {
      bench.platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    for (Id effect : List.of(POISON, MINING_FATIGUE)) {
      bench.platform.host().effect(effect, EffectCategory.HARMFUL, false);
    }
    PickaxeKit.pickaxe(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("pickaxe", "brewing", AbilitySlot.THIRD, level);
  }

  private void drink(EffectInstance effect) {
    ItemRef bottle = Potions.of(Potions.Type.REGULAR).addEffect(effect).build();
    Brews.stamp(bottle, bench.player.uuid());
    bench.player.addEffect(effect);
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, bottle, Hand.MAIN_HAND, FakeItem.of("glass_bottle")));
  }

  private FakeLiving mob(String type) {
    return bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
  }

  private EntityPotionEffectEvent apply(Id type, EntityPotionEffectEvent.Cause cause, EntityRef source) {
    EntityPotionEffectEvent event = new EntityPotionEffectEvent(bench.player, type, null, EffectInstance.of(type, 300, 0),
        EntityPotionEffectEvent.Action.ADDED, cause);
    event.setSource(source);
    return bench.adapt.post(event);
  }

  private int left(Id type) {
    return bench.player.effect(type).durationTicks();
  }

  @Test
  void caveSpiderPoisonIsRefusedForTwentySecondsOfPotionAtLevelOne() {
    learn(1);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));

    EntityPotionEffectEvent poison = apply(POISON, EntityPotionEffectEvent.Cause.ATTACK, mob("cave_spider"));

    assertThat(poison.isCancelled()).isTrue();
    assertThat(left(NIGHT_VISION)).isEqualTo(BREWED - 400);
  }

  @Test
  void aBiteWithoutAKnownSourceIsRefused() {
    learn(1);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));

    assertThat(apply(POISON, EntityPotionEffectEvent.Cause.ATTACK, null).isCancelled()).isTrue();
    assertThat(apply(POISON, EntityPotionEffectEvent.Cause.POTION_SPLASH, null).isCancelled()).isFalse();
  }

  @Test
  void elderGuardianFatigueIsRefused() {
    learn(1);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));

    assertThat(apply(MINING_FATIGUE, EntityPotionEffectEvent.Cause.ATTACK, mob("elder_guardian")).isCancelled()).isTrue();
  }

  @Test
  void levelThreeCostsTenSeconds() {
    learn(3);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));

    apply(POISON, EntityPotionEffectEvent.Cause.ATTACK, mob("cave_spider"));

    assertThat(left(NIGHT_VISION)).isEqualTo(BREWED - 200);
  }

  @Test
  void eachRefusalShortensTheLongestBrewedEffect() {
    learn(1);
    drink(EffectInstance.of(SPEED, BREWED, 0));
    drink(EffectInstance.of(NIGHT_VISION, 1_200, 0));

    apply(POISON, EntityPotionEffectEvent.Cause.ATTACK, mob("cave_spider"));
    apply(POISON, EntityPotionEffectEvent.Cause.ATTACK, mob("cave_spider"));

    assertThat(left(SPEED)).isEqualTo(BREWED - 800);
    assertThat(left(NIGHT_VISION)).isEqualTo(1_200);
  }

  @Test
  void aPlayersSplashPotionLands() {
    learn(3);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));
    FakePlayer rival = bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);

    assertThat(apply(POISON, EntityPotionEffectEvent.Cause.POTION_SPLASH, rival).isCancelled()).isFalse();
    assertThat(left(NIGHT_VISION)).isEqualTo(BREWED);
  }

  @Test
  void aPlayersTippedArrowLands() {
    learn(3);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));
    FakePlayer rival = bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), bench.player.location());
    arrow.setShooter(rival);

    assertThat(apply(POISON, EntityPotionEffectEvent.Cause.ATTACK, arrow).isCancelled()).isFalse();
  }

  @Test
  void nothingIsRefusedWithoutAPickaxeInHand() {
    learn(3);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(apply(POISON, EntityPotionEffectEvent.Cause.ATTACK, mob("cave_spider")).isCancelled()).isFalse();
  }

  @Test
  void aBeaconEffectAlonePaysForNothing() {
    learn(3);
    bench.player.addEffect(EffectInstance.of(SPEED, 200, 0).withAmbient(true));

    assertThat(apply(POISON, EntityPotionEffectEvent.Cause.ATTACK, mob("cave_spider")).isCancelled()).isFalse();
  }

  @Test
  void aWitherRoseIsRefused() {
    learn(1);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));
    bench.platform.host().effect(Id.minecraft("wither"), EffectCategory.HARMFUL, false);

    assertThat(apply(Id.minecraft("wither"), EntityPotionEffectEvent.Cause.WITHER_ROSE, null).isCancelled()).isTrue();
  }
}
