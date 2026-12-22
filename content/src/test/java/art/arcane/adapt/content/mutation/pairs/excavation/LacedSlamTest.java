package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Brewing, first ability: Laced Slam carries the held potion along the slam line. */
class LacedSlamTest {
  private static final int Y = SignatureBench.Y;
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Landshaper landshaper;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBrewing.class));
    bench.platform.host().effect(WEAKNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.platform.host().potion(Id.minecraft("weakness"), EffectInstance.of(WEAKNESS, 1800, 0));
    bench.platform.host().potion(Id.minecraft("swiftness"), EffectInstance.of(SPEED, 3600, 0));
    bench.player.holding(Ground.shovel());
    for (int x = -4; x <= 4; x++) {
      for (int z = -3; z <= 16; z++) {
        bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "brewing", AbilitySlot.FIRST, level, Map.of());
    landshaper = Ground.landshaper(bench);
    assertThat(bench.handler("excavation", "brewing", AbilitySlot.FIRST, LacedSlam.class)).isNotNull();
  }

  private void hold(String potion) {
    bench.player.inventory().setOffHand(Potions.vanilla(Potions.Type.SPLASH, Id.minecraft(potion)));
  }

  private void slam() {
    Ground.sneakUse(bench, bench.world.blockAt(0, Y - 1, 0));
    bench.advance(1);
  }

  /** Landshaper's slam cooldown runs on wall-clock millis, which the bench does not advance. */
  private void readySlam() {
    try {
      Field field = Landshaper.class.getDeclaredField("slamCooldowns");
      field.setAccessible(true);
      ((Cooldowns) field.get(landshaper)).clear(bench.player.uuid());
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private FakeLiving zombie(double z) {
    return Ground.hostile(bench, landshaper, 0.5D, Y, z);
  }

  private static int ticks(FakeLiving mob, Id effect) {
    EffectInstance active = mob.effect(effect);
    return active == null ? 0 : active.durationTicks();
  }

  @Test
  void aSlamDosesEveryTargetOnTheLineWithThePotion() {
    learn(1);
    hold("weakness");
    FakeLiving near = zombie(2.5D);
    FakeLiving far = zombie(4.5D);

    slam();

    assertThat(ticks(near, WEAKNESS)).isEqualTo(1800);
    assertThat(ticks(far, WEAKNESS)).isEqualTo(1800);
    assertThat(near.damageTaken()).as("the slam still hits").isPositive();
  }

  @Test
  void theLevelStretchesTheDose() {
    learn(3);
    hold("weakness");
    FakeLiving zombie = zombie(3.5D);

    slam();

    assertThat(ticks(zombie, WEAKNESS)).isEqualTo(2700);
  }

  @Test
  void eachSlamSpendsOneQuarterOfThePotion() {
    learn(1);
    hold("weakness");
    zombie(3.5D);

    slam();
    ItemRef after = bench.player.inventory().offHand();
    assertThat(BrewingDoses.opened(after)).isTrue();
    for (int i = 0; i < 3; i++) {
      bench.advance(40);
      readySlam();
      slam();
    }

    ItemRef spent = bench.player.inventory().offHand();
    assertThat(spent == null || spent.isEmpty() || !BrewingDoses.dosable(spent)).as("four quarters empty it").isTrue();
  }

  @Test
  void aBeneficialPotionDosesYouAndAlliesNotEnemies() {
    learn(1);
    hold("swiftness");
    FakeLiving zombie = zombie(3.5D);
    FakeLiving wolf = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 0.5D, Y, 2.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());

    slam();

    assertThat(bench.player.effect(SPEED)).isNotNull();
    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(3600);
    assertThat(ticks(wolf, SPEED)).isEqualTo(3600);
    assertThat(ticks(zombie, SPEED)).isZero();
  }

  @Test
  void theStripDosesWhatStepsInAfterTheSlam() {
    learn(1);
    hold("weakness");
    zombie(3.5D);

    slam();
    FakeLiving late = zombie(5.5D);
    bench.advance(21);

    assertThat(ticks(late, WEAKNESS)).as("a quarter of the slam dose").isEqualTo(450);
  }

  @Test
  void theStripDriesAfterTheLevelsSeconds() {
    learn(1);
    hold("weakness");
    zombie(3.5D);

    slam();
    bench.advance(80);
    FakeLiving late = zombie(5.5D);
    bench.advance(40);

    assertThat(ticks(late, WEAKNESS)).isZero();
  }

  @Test
  void noPotionMeansANormalSlam() {
    learn(3);
    FakeLiving zombie = zombie(3.5D);

    slam();

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(zombie.effect(WEAKNESS)).isNull();
  }
}
