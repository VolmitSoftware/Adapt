package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Brewing, third ability: Runed Splash makes hostile brews deal damage by their strength. */
class RunedSplashTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SPEED = Id.minecraft("speed");
  private static final art.arcane.adapt.api.item.Potions.Type SPLASH = art.arcane.adapt.api.item.Potions.Type.SPLASH;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBrewing.class));
    for (Id harmful : List.of(POISON, SLOWNESS, WEAKNESS)) {
      bench.platform.host().effect(harmful, EffectCategory.HARMFUL, false);
    }
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private RunedSplash learn(int level) {
    bench.ability("enchanting", "brewing", AbilitySlot.THIRD, level);
    return bench.handler("enchanting", "brewing", AbilitySlot.THIRD, RunedSplash.class);
  }

  private static ItemRef brew(art.arcane.adapt.api.item.Potions.Type type, EffectInstance... effects) {
    art.arcane.adapt.api.item.Potions.Builder builder = art.arcane.adapt.api.item.Potions.of(type);
    for (EffectInstance effect : effects) {
      builder.addEffect(effect);
    }
    return builder.build();
  }

  private Loc at() {
    return new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D);
  }

  private FakeProjectile thrown(ItemRef potion) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), at());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    return thrown;
  }

  private void splash(ItemRef potion, LivingRef... hit) {
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : hit) {
      affected.put(living, 1D);
    }
    bench.adapt.post(new PotionSplashEvent(thrown(potion), potion, Brews.effects(potion), affected));
  }

  private FakeLiving zombie(double x) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, 3.5D);
  }

  private FakeLiving creeper() {
    FakeLiving creeper = bench.world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(bench.world, 1.5D, SignatureBench.Y, 3.5D)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }

  /** Poison II and Slowness I: three harmful levels. */
  private static ItemRef threeLevels() {
    return brew(SPLASH, EffectInstance.of(POISON, 400, 1), EffectInstance.of(SLOWNESS, 400, 0));
  }

  @Test
  void aWaterOrHelpfulSplashDealsNothing() {
    learn(3);
    FakeLiving zombie = zombie(0.5D);

    splash(brew(SPLASH), zombie);
    splash(brew(SPLASH, EffectInstance.of(SPEED, 400, 1)), zombie);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void damageIsTheSummedHarmfulLevelsTimesTheLevelValue() {
    learn(1);
    FakeLiving first = zombie(0.5D);
    splash(threeLevels(), first);
    assertThat(first.damageTaken()).isCloseTo(6D, within(1.0E-9D));

    bench.kit.learn("enchanting", "brewing", AbilitySlot.THIRD, 3);
    FakeLiving second = zombie(1.5D);
    splash(threeLevels(), second);
    assertThat(second.damageTaken()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void hotbarSmiteAddsOnlyOnUndead() {
    learn(1);
    bench.player.inventory().setItem(3, FakeItem.tool("iron_sword", 250).enchant("smite", 5));
    FakeLiving zombie = zombie(0.5D);
    FakeLiving creeper = creeper();

    splash(threeLevels(), zombie, creeper);

    assertThat(zombie.damageTaken()).isCloseTo(6D + 12.5D, within(1.0E-9D));
    assertThat(creeper.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void fireAspectOnTheHotbarWeaponSetsCreaturesAlight() {
    learn(1);
    bench.player.inventory().setItem(2, FakeItem.tool("iron_sword", 250).enchant("fire_aspect", 2));
    FakeLiving zombie = zombie(0.5D);

    splash(threeLevels(), zombie);

    assertThat(zombie.fireTicks()).isEqualTo(120);
  }

  @Test
  void aLingeringCloudDamagesEachCreatureOnce() {
    learn(1);
    ItemRef potion = brew(art.arcane.adapt.api.item.Potions.Type.LINGERING, EffectInstance.of(POISON, 400, 1),
        EffectInstance.of(SLOWNESS, 400, 0));
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), at()));
    FakeLiving zombie = zombie(0.5D);
    bench.adapt.post(new LingeringPotionSplashEvent(thrown(potion), potion, cloud));

    for (int round = 0; round < 3; round++) {
      bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, null, Brews.effects(potion), List.of(zombie)));
    }

    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void oneSplashStrikesAtMostTwelveCreatures() {
    learn(1);
    List<FakeLiving> crowd = new ArrayList<>();
    for (int index = 0; index < 14; index++) {
      crowd.add(zombie(0.5D + index * 0.3D));
    }

    splash(threeLevels(), crowd.toArray(new LivingRef[0]));

    assertThat(crowd.stream().filter((FakeLiving zombie) -> zombie.damageTaken() > 0D).count()).isEqualTo(12L);
  }

  @Test
  void playersTakeHalfCappedAtEightAndAreNotIgnited() {
    learn(3);
    bench.player.inventory().setItem(2, FakeItem.tool("iron_sword", 250).enchant("fire_aspect", 2));
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3.5D);
    splash(threeLevels(), rival);
    assertThat(rival.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(rival.fireTicks()).isZero();

    FakePlayer other = bench.platform.player("Other", 1.5D, SignatureBench.Y, 3.5D);
    splash(brew(SPLASH, EffectInstance.of(POISON, 400, 1), EffectInstance.of(SLOWNESS, 400, 1),
        EffectInstance.of(WEAKNESS, 400, 1)), other);
    assertThat(other.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void theThrowerIsNeverStruck() {
    learn(3);

    splash(threeLevels(), bench.player);

    assertThat(bench.player.damageTaken()).isZero();
  }
}
