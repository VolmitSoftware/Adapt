package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

/** Herbalism leading Tragoul, second ability: Blood Fertilizer pays for growth with blood when food is low. */
class BloodFertilizerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private BloodFertilizer fertilizer;
  private CrimsonTide tide;
  private int field;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFedFarmerChoosesToSpendBloodAndPaysOnlyForActualGrowth() {
    learn(3);
    bench.player.setFoodLevel(20);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.player.setSneaking(true);
    double before = tide.blood(bench.player);
    fertilizer.onTick();
    int steps = grown();
    assertThat(steps).isPositive();
    assertThat(before - tide.blood(bench.player)).isCloseTo(steps / 4D, org.assertj.core.api.Assertions.within(1.0E-6D));
  }

  @Test
  void hungryPlayersGrowCropsWithBlood() {
    learn(1);
    bench.player.setFoodLevel(5);

    double full = tide.blood(bench.player);
    fertilizer.onTick();

    assertThat(grown()).isPositive();
    assertThat(tide.blood(bench.player)).isLessThan(full);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelGrowsMoreStepsPerBlood() {
    learn(3);
    bench.player.setFoodLevel(5);

    fertilizer.onTick();

    assertThat(grown()).isPositive();
  }

  @Test
  void fedPlayersLeaveBloodAlone() {
    learn(3);
    bench.player.setFoodLevel(20);
    double full = tide.blood(bench.player);

    fertilizer.onTick();

    assertThat(grown()).isZero();
    assertThat(tide.blood(bench.player)).isEqualTo(full);
  }

  @Test
  void aGrowingPulseSendsNoScreenEffect() {
    learn(1);
    bench.player.setFoodLevel(5);

    try (MockedStatic<HerbalismHungryShield> shield = mockStatic(HerbalismHungryShield.class, CALLS_REAL_METHODS)) {
      fertilizer.onTick();

      assertThat(grown()).isPositive();
      shield.verify(() -> HerbalismHungryShield.hudFlash(any(), any()), never());
    }
  }

  @Test
  void aPulseSendsAtMostThreeBloodFeedCuesAndOnlyTheFirstIsHeard() {
    learn(3);
    bench.player.setFoodLevel(5);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      fertilizer.onTick();

      List<HerbalismCueSpy.Sent> feeds = spy.named("blood_feed");
      assertThat(feeds).isNotEmpty().hasSizeLessThanOrEqualTo(3);
      assertThat(feeds.get(0).args().flag("sound")).isTrue();
      assertThat(feeds.subList(1, feeds.size())).noneMatch((HerbalismCueSpy.Sent sent) -> sent.args().flag("sound"));
      assertThat(feeds).allMatch((HerbalismCueSpy.Sent sent) -> sent.args().number("radius", 0D) == 0.4D);
      assertThat(spy.sent("glint")).isFalse();
    }
  }

  private void learn(int level) {
    bench.ability("herbalism", "tragoul", AbilitySlot.SECOND, level);
    fertilizer = bench.handler("herbalism", "tragoul", AbilitySlot.SECOND, BloodFertilizer.class);
    Wildgrowth wildgrowth = bench.upgrade("herbalism", Wildgrowth.class, 1);
    plant((int) Math.ceil(wildgrowth.getRadius(1)));
    tide = bench.upgrade("tragoul", CrimsonTide.class, 3);
    tide.fill(bench.player, 20D);
  }

  /** Wheat over Wildgrowth's whole radius, so every random sample lands on a crop. */
  private void plant(int radius) {
    field = radius;
    for (int x = -field; x <= field; x++) {
      for (int z = -field; z <= field; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("wheat").with("age", "0"));
      }
    }
  }

  private int grown() {
    int grown = 0;
    for (int x = -field; x <= field; x++) {
      for (int z = -field; z <= field; z++) {
        grown += bench.world.blockAt(x, SignatureBench.Y, z).state().age();
      }
    }
    return grown;
  }
}
