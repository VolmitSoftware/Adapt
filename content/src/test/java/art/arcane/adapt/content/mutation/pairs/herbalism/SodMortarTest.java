package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;

/** Herbalism leading Excavation, second ability: Sod Mortar turns a Clod Hurler throw into a loam-paid sod bomb. */
class SodMortarTest {
  private static final int Y = HerbalismExcavationBench.Y;
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SHORT_GRASS = Id.minecraft("short_grass");
  private static final Id FERN = Id.minecraft("fern");

  @TempDir
  Path data;

  private HerbalismExcavationBench pair;
  private EarthenGut gut;
  private PlayerRef player;

  @BeforeEach
  void start() {
    pair = new HerbalismExcavationBench(data);
    pair.hurler();
    gut = pair.gut(1);
    player = pair.bench.player;
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  private SodMortar learn(int level) {
    return pair.learn(AbilitySlot.SECOND, level, SodMortar.class);
  }

  private List<ProjectileRef> throwAt() {
    int before = pair.balls().size();
    pair.dig(0, Y - 1, 1, "dirt");
    List<ProjectileRef> thrown = pair.balls();
    return thrown.subList(before, thrown.size());
  }

  @Test
  void aThrowSpendsTheLevelsLoam() {
    learn(1);
    gut.bank(player, 20);
    pair.zombie(0.5D, 8.5D, 20D);

    assertThat(throwAt()).hasSize(1);

    assertThat(gut.loam(player)).isEqualTo(20 - 4 + 1);
  }

  @Test
  void aHigherLevelSpendsMoreAndHitsHarder() {
    SodMortar mortar = learn(3);
    gut.bank(player, 20);
    FakeLiving target = pair.zombie(0.5D, 8.5D, 20D);

    pair.land(throwAt().getFirst(), target);

    assertThat(gut.loam(player)).isEqualTo(20 - 8 + 1);
    assertThat(20D - target.health()).isEqualTo(mortar.getConfig().damageByLevel[2]);
  }

  @Test
  void withoutLoamClodHurlerThrowsItsOwnClod() {
    learn(1);
    gut.bank(player, 2);
    FakeLiving target = pair.zombie(0.5D, 8.5D, 20D);

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      throwAt();
      assertThat(cues.sent(SodMortar.CUE)).isFalse();
    }
    assertThat(gut.loam(player)).isEqualTo(3);
    assertThat(target.health()).isEqualTo(20D);
  }

  @Test
  void theBurstDamagesThrowsBackAndSlowsThePack() {
    learn(1);
    gut.bank(player, 20);
    FakeLiving target = pair.zombie(0.5D, 8.5D, 20D);
    FakeLiving beside = pair.zombie(1.5D, 9.5D, 20D);
    FakeLiving far = pair.zombie(0.5D, 14.5D, 20D);

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      pair.land(throwAt().getFirst(), target);
      assertThat(cues.sent(SodMortar.CUE)).isTrue();
    }

    assertThat(target.health()).isEqualTo(15D);
    assertThat(beside.health()).isEqualTo(15D);
    assertThat(beside.velocity().y()).isPositive();
    assertThat(beside.velocity().z()).isPositive();
    EffectInstance slow = beside.effect(SLOWNESS);
    assertThat(slow).isNotNull();
    assertThat(slow.amplifier()).isEqualTo(1);
    assertThat(slow.durationTicks()).isEqualTo(60);
    assertThat(far.health()).isEqualTo(20D);
  }

  @Test
  void grassGrowsOnlyIntoOpenAirAboveTurf() {
    learn(1);
    gut.bank(player, 20);
    FakeLiving target = pair.zombie(0.5D, 8.5D, 20D);
    for (int x = -1; x <= 1; x++) {
      for (int z = 7; z <= 9; z++) {
        pair.bench.world.set(x, Y - 1, z, "grass_block");
      }
    }
    pair.bench.world.set(-1, Y - 1, 7, "stone");
    pair.bench.world.set(1, Y, 9, "oak_planks");

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      pair.land(throwAt().getFirst(), target);
      provenance.verify(() -> XpProvenance.recordBonemeal(any(BlockRef.class)), times(7));
    }

    int grown = 0;
    for (int x = -1; x <= 1; x++) {
      for (int z = 7; z <= 9; z++) {
        BlockRef spot = pair.bench.world.blockAt(x, Y, z);
        if (SHORT_GRASS.equals(spot.type()) || FERN.equals(spot.type())) {
          grown++;
        }
      }
    }
    assertThat(grown).isEqualTo(7);
    assertThat(pair.bench.world.blockAt(-1, Y, 7).isAir()).isTrue();
    assertThat(pair.bench.world.blockAt(1, Y, 9).type()).isEqualTo(Id.minecraft("oak_planks"));
  }

  @Test
  void aNaturalKillGivesLoamBack() {
    learn(1);
    gut.bank(player, 20);
    FakeLiving target = pair.zombie(0.5D, 8.5D, 20D);
    FakeLiving weak = pair.zombie(1.5D, 8.5D, 2D);

    pair.land(throwAt().getFirst(), target);

    assertThat(weak.isDead()).isTrue();
    assertThat(gut.loam(player)).isEqualTo(20 - 4 + 1 + 2);
  }

  @Test
  void aFarmedKillGivesNoLoamBack() {
    learn(1);
    gut.bank(player, 20);
    FakeLiving target = pair.zombie(0.5D, 8.5D, 20D);
    FakeLiving weak = pair.zombie(1.5D, 8.5D, 2D);

    try (MockedStatic<MobOrigin> origin = mockStatic(MobOrigin.class, CALLS_REAL_METHODS)) {
      origin.when(() -> MobOrigin.paysKillReward(any(), any(PlayerRef.class), any(EntityRef.class))).thenReturn(false);
      pair.land(throwAt().getFirst(), target);
    }

    assertThat(weak.isDead()).isTrue();
    assertThat(gut.loam(player)).isEqualTo(20 - 4 + 1);
  }

  @Test
  void playersInTheBurstAreOnlyLightlySlowed() {
    learn(1);
    gut.bank(player, 20);
    FakeLiving target = pair.zombie(0.5D, 8.5D, 20D);
    FakePlayer rival = pair.bench.platform.player("Rival", 1.5D, Y, 9.5D);
    rival.setHealth(20D);

    pair.land(throwAt().getFirst(), target);

    EffectInstance slow = rival.effect(SLOWNESS);
    assertThat(rival.health()).isLessThan(20D);
    assertThat(slow).isNotNull();
    assertThat(slow.amplifier()).isZero();
    assertThat(slow.durationTicks()).isEqualTo(30);
    assertThat(rival.velocity().y()).isLessThanOrEqualTo(0D);
  }

  @Test
  void theCooldownLetsClodHurlerThrowTheNextDig() {
    learn(1);
    gut.bank(player, 20);
    pair.zombie(0.5D, 8.5D, 20D);
    throwAt();

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      throwAt();
      assertThat(cues.sent(SodMortar.CUE)).isFalse();
    }
    assertThat(gut.loam(player)).isEqualTo(20 - 4 + 1 + 1);
  }
}
