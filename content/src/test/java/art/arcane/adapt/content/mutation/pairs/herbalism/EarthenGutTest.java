package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Herbalism leading Excavation, first ability: Earthen Gut banks dug earth as loam that pays Iron Stomach's share. */
class EarthenGutTest {
  private static final int Y = HerbalismExcavationBench.Y;
  private static final double HIT = 10D;

  @TempDir
  Path data;

  private HerbalismExcavationBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismExcavationBench(data);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void eachNaturalSoftBlockDugBanksOneLoam() {
    EarthenGut gut = pair.gut(1);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      pair.dig(0, Y - 3, 6, "dirt");
      pair.dig(0, Y - 3, 12, "gravel");

      assertThat(gut.loam(pair.bench.player)).isEqualTo(2);
      assertThat(cues.sent(EarthenGut.CUE)).isTrue();
    }
  }

  @Test
  void stoneBanksNothing() {
    EarthenGut gut = pair.gut(1);

    pair.dig(0, Y - 3, 6, "stone");

    assertThat(gut.loam(pair.bench.player)).isZero();
  }

  @Test
  void placedBlocksBankNothing() {
    EarthenGut gut = pair.gut(1);
    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      pair.dig(0, Y - 3, 6, "dirt");
    }

    assertThat(gut.loam(pair.bench.player)).isZero();
  }

  @Test
  void theBankCapRisesWithLevel() {
    EarthenGut gut = pair.gut(1);
    gut.bank(pair.bench.player, 500);
    assertThat(gut.loam(pair.bench.player)).isEqualTo(64);

    pair.learn(AbilitySlot.FIRST, 3, EarthenGut.class);
    gut.bank(pair.bench.player, 500);

    assertThat(gut.loam(pair.bench.player)).isEqualTo(192);
  }

  @Test
  void loamPaysMobDamageOnceFoodIsAtTheFloor() {
    EarthenGut gut = pair.gut(1);
    gut.bank(pair.bench.player, 20);
    starve();
    FakeLiving zombie = pair.zombie(0.5D, 2.5D, 20D);

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      EntityDamageByEntityEvent hit = pair.struckBy(zombie, HIT);

      int spent = 20 - gut.loam(pair.bench.player);
      assertThat(spent).isPositive();
      assertThat(hit.damage()).isCloseTo(HIT - spent, within(1D));
      assertThat(cues.sent(EarthenGut.CUE)).isTrue();
    }
  }

  @Test
  void loamStaysWhileFoodCanStillPay() {
    EarthenGut gut = pair.gut(1);
    gut.bank(pair.bench.player, 20);
    FakeLiving zombie = pair.zombie(0.5D, 2.5D, 20D);

    pair.struckBy(zombie, HIT);

    assertThat(gut.loam(pair.bench.player)).isEqualTo(20);
  }

  @Test
  void loamNeverPaysPlayerDamage() {
    EarthenGut gut = pair.gut(1);
    gut.bank(pair.bench.player, 20);
    starve();
    FakePlayer rival = pair.bench.platform.player("Rival", 0.5D, Y, 2.5D);

    EntityDamageByEntityEvent hit = pair.struckBy(rival, HIT);

    assertThat(gut.loam(pair.bench.player)).isEqualTo(20);
    assertThat(hit.damage()).isEqualTo(HIT);
  }

  private void starve() {
    pair.bench.player.setFoodLevel(6);
    pair.bench.player.setSaturation(0F);
  }
}
