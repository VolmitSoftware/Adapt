package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The bottle-in-hand reads and spends the chronos pairs share. */
class AuraKitTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHandWithoutABottleStoresNothingAndPaysNothing() {
    assertThat(AuraKit.stored(bench.player, Hand.MAIN_HAND)).isZero();
    assertThat(AuraKit.spend(bench.player, Hand.MAIN_HAND, 1D)).isFalse();
  }

  @Test
  void aHeldBottlePaysFromItsOwnHandOnlyAndNeverBelowEmpty() {
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(10D));

    assertThat(AuraKit.stored(bench.player, Hand.OFF_HAND)).isCloseTo(10D, within(1.0E-9D));
    assertThat(AuraKit.spend(bench.player, Hand.MAIN_HAND, 4D)).isFalse();
    assertThat(AuraKit.spend(bench.player, Hand.OFF_HAND, 20D)).isFalse();
    assertThat(AuraKit.spend(bench.player, Hand.OFF_HAND, 4D)).isTrue();

    ItemRef bottle = bench.player.inventory().offHand();
    assertThat(ChronoTimeBottle.getStoredSeconds(bottle)).isCloseTo(6D, within(1.0E-9D));
    assertThat(AuraKit.stored(bench.player, Hand.OFF_HAND)).isCloseTo(6D, within(1.0E-9D));
  }
}
