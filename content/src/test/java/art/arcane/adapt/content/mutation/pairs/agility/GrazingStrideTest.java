package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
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

/** Agility leading Herbalism, first ability: Grazing Stride feeds a sprinter from the wild plants they brush. */
class GrazingStrideTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHerbalism.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    bench.player.setFoodLevel(10);
    bench.player.setSaturation(0F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void brushingGrassAndAFlowerRestoresFoodAndSaturation() {
    learn(1);
    plant(0, Y, 0, "short_grass");
    plant(0, Y + 1, 0, "poppy");

    sprintTo(0.5D, 0.5D);

    assertThat(bench.player.foodLevel()).isEqualTo(11);
    assertThat(bench.player.saturation()).isEqualTo(1F);
  }

  @Test
  void aThickMeadowFeedsOneHungerASecondAtLevelOne() {
    learn(1);
    meadow();

    sprintTo(1D, 1D);

    assertThat(bench.player.foodLevel()).isEqualTo(11);
  }

  @Test
  void levelThreeFeedsTwoHungerASecond() {
    learn(3);
    meadow();

    sprintTo(1D, 1D);

    assertThat(bench.player.foodLevel()).isEqualTo(12);
  }

  @Test
  void theCapRefillsTheNextSecond() {
    learn(1);
    meadow();
    sprintTo(1D, 1D);

    clock.advance(1_000L);
    sprintTo(1.05D, 1D);

    assertThat(bench.player.foodLevel()).isEqualTo(12);
  }

  @Test
  void placedFlowersDoNothing() {
    learn(3);
    plant(0, Y, 0, "poppy");
    plant(0, Y + 1, 0, "dandelion");

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.wasPlaced(any(BlockRef.class))).thenReturn(true);
      sprintTo(0.5D, 0.5D);
    }

    assertThat(bench.player.foodLevel()).isEqualTo(10);
    assertThat(bench.player.saturation()).isZero();
  }

  @Test
  void theSamePlantFeedsOnceAMinute() {
    learn(3);
    plant(0, Y, 0, "short_grass");
    plant(0, Y + 1, 0, "oak_leaves");
    sprintTo(0.5D, 0.5D);
    assertThat(bench.player.foodLevel()).isEqualTo(11);

    clock.advance(30_000L);
    sprintTo(0.55D, 0.5D);
    assertThat(bench.player.foodLevel()).isEqualTo(11);

    clock.advance(30_000L);
    sprintTo(0.5D, 0.5D);
    assertThat(bench.player.foodLevel()).isEqualTo(12);
  }

  @Test
  void walkingOrRunningOnStoneFeedsNothing() {
    learn(3);
    plant(0, Y, 0, "short_grass");
    plant(0, Y + 1, 0, "tall_grass");

    move(0.5D, 0.5D, false);
    assertThat(bench.player.foodLevel()).isEqualTo(10);

    bench.world.set(new BlockPos(0, Y, 0), FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(0, Y + 1, 0), FakeBlockState.of("air"));
    sprintTo(0.55D, 0.5D);
    assertThat(bench.player.foodLevel()).isEqualTo(10);
  }

  private void meadow() {
    for (int x = 0; x <= 1; x++) {
      for (int z = 0; z <= 1; z++) {
        plant(x, Y, z, "short_grass");
        plant(x, Y + 1, z, "oak_leaves");
      }
    }
  }

  private void plant(int x, int y, int z, String type) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
  }

  private void sprintTo(double x, double z) {
    move(x, z, true);
  }

  private void move(double x, double z, boolean sprinting) {
    bench.player.setSprinting(sprinting);
    bench.player.setOnGround(true);
    Loc from = bench.player.location();
    Loc to = new Loc(bench.world, x, Y, z);
    if (from.x() == to.x() && from.z() == to.z()) {
      from = from.add(0D, 0D, -0.2D);
    }
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private void learn(int level) {
    bench.ability("agility", "herbalism", AbilitySlot.FIRST, level);
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
