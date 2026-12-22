package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Excavation leading Chronos, third ability: Deep Time winds Second Chance, Frozen Moment and bottles back as you dig. */
class DeepTimeTest {
  private static final int Y = 60;
  private static final long CHARGE = 60_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private DeepTime deep;
  private int dug;
  private long started;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillChronos.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "chronos", AbilitySlot.THIRD, level, Map.of());
    deep = bench.handler("excavation", "chronos", AbilitySlot.THIRD, DeepTime.class);
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), CHARGE);
    started = System.currentTimeMillis();
    bench.player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(0D));
  }

  private SecondChance chance() {
    return bench.upgrade("chronos", SecondChance.class, 1);
  }

  /** {@code count} separate swings, each on its own natural dirt block. */
  private void swings(int count) {
    for (int i = 0; i < count; i++) {
      int x = dug % 40;
      int z = 3 + dug / 40;
      dug++;
      Ground.dig(bench, x, Y, z, "dirt");
    }
  }

  /** Milliseconds taken off the recharge so far, wall time the test itself spent not counted. */
  private long cut() {
    long now = System.currentTimeMillis();
    return (CHARGE - (now - started)) - ChronosHourglassGuard.DEATH_SAVE.remaining(bench.player, now);
  }

  private double bottle() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(5));
  }

  @Test
  void aFullStepOfSwingsTakesASecondOffTheRechargeAndFillsTheBottle() {
    learn(1);
    chance();

    swings(16);

    assertThat(cut()).isBetween(950L, 1_050L);
    assertThat(bottle()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aSwingShortOfAStepChangesNothing() {
    learn(1);
    chance();

    swings(15);

    assertThat(cut()).isLessThan(50L);
    assertThat(bottle()).isZero();
  }

  @Test
  void theLevelShortensTheStep() {
    learn(3);
    chance();

    swings(8);

    assertThat(cut()).isBetween(950L, 1_050L);
    assertThat(bottle()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aWholeFaceCountsAsOneSwing() {
    learn(3);
    chance();
    Ground.landshaper(bench);
    for (int x = -1; x <= 1; x++) {
      for (int y = Y - 1; y <= Y + 1; y++) {
        bench.world.set(x, y, 3, "dirt");
      }
    }

    bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, Y, 3));
    bench.advance(10);

    assertThat(bench.world.blockAt(0, Y + 1, 3).isAir() || bench.world.blockAt(1, Y, 3).isAir()).isTrue();
    assertThat(cut()).as("one swing of eight").isLessThan(50L);
  }

  @Test
  void theRechargeCutStopsAtThePerMinuteCap() {
    learn(3);
    chance();
    deep.getConfig().rechargeCapSecondsByLevel = new double[]{2D, 2D, 2D};

    swings(8 * 6);

    assertThat(cut()).isBetween(1_950L, 2_050L);
  }

  @Test
  void theBottleFillStopsAtThePerHourCap() {
    learn(3);
    chance();
    deep.getConfig().bottleCapSecondsByLevel = new double[]{25D, 25D, 25D};

    swings(8 * 6);

    assertThat(bottle()).isCloseTo(25D, within(1.0E-9D));
  }

  @Test
  void aBottleNeverFillsPastItsCapacity() {
    learn(3);
    chance();
    deep.getConfig().bottleCapacitySeconds = 15D;

    swings(8 * 4);

    assertThat(bottle()).isCloseTo(15D, within(1.0E-9D));
  }

  @Test
  void placedBlocksDoNotCount() {
    PlacedBlocks store = PlacedBlocks.install();
    try {
      learn(3);
      chance();
      for (int i = 0; i < 8; i++) {
        BlockRef block = bench.world.set(i, Y, 3, "dirt").blockAt(i, Y, 3);
        XpProvenance.recordPlacement(block, bench.player);
        bench.platform.protection().attemptBreak(bench.player, block);
      }

      assertThat(cut()).isLessThan(50L);
      assertThat(bottle()).isZero();
    } finally {
      store.uninstall();
    }
  }

  @Test
  void theThrowRechargeOfFrozenMomentIsShortenedToo() throws Exception {
    learn(1);
    FrozenMoment moment = bench.upgrade("chronos", FrozenMoment.class, 1);
    Field field = FrozenMoment.class.getDeclaredField("throwCooldowns");
    field.setAccessible(true);
    Cooldowns throwCooldowns = (Cooldowns) field.get(moment);
    throwCooldowns.mark(bench.player.uuid(), 15_000L);

    swings(16);

    assertThat(throwCooldowns.remaining(bench.player.uuid(), 15_000L)).isBetween(13_000L, 14_100L);
  }

  @Test
  void withoutTheAbilityDiggingChangesNothing() {
    bench.kit.mutate("excavation", "chronos");
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), CHARGE);
    started = System.currentTimeMillis();
    bench.player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(0D));

    swings(40);

    assertThat(cut()).isLessThan(50L);
    assertThat(bottle()).isZero();
  }
}
