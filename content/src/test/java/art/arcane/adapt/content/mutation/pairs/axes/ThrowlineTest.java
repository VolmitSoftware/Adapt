package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Architect, third ability: Throwline lays a paid line of the off-hand block to where a plain throw sticks. */
class ThrowlineTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final int STACK = 64;
  private static final int LAY_TICKS = 4;

  @TempDir
  Path data;

  private AxesBench axes;
  private Worldsplitter splitter;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillArchitect.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int z = -2; z <= 1; z++) {
      axes.bench.world.set(0, 60, z, "stone");
    }
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aPlainThrowBridgesTheGapPayingOneBlockPerBlock() {
    line(1);
    axes.bench.world.set(0, 60, 10, "stone");

    throwAt(0, 60, 10, false);

    assertThat(laid(2, 9)).isEqualTo(8);
    assertThat(axes.bench.world.blockAt(0, 60, 10).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - 8);
  }

  @Test
  void theLineFillsOnlyAirAndReplaceableBlocks() {
    line(1);
    axes.bench.world.set(0, 60, 10, "stone");
    axes.bench.world.set(0, 60, 5, "dirt");
    axes.bench.world.set(0, 60, 6, "short_grass");

    throwAt(0, 60, 10, false);

    assertThat(axes.bench.world.blockAt(0, 60, 5).type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(axes.bench.world.blockAt(0, 60, 6).type()).isEqualTo(COBBLE);
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - 7);
  }

  @Test
  void aSpaceACreatureStandsInStaysOpen() {
    line(1);
    axes.bench.world.set(0, 60, 10, "stone");
    AxesMob.animal(axes.bench.platform, Id.minecraft("pig"), 0.5D, 4.5D).teleport(new Loc(axes.bench.world, 0.5D, 60D, 4.5D, 0F, 0F), null);

    throwAt(0, 60, 10, false);

    assertThat(axes.bench.world.blockAt(0, 60, 4).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(0, 60, 5).type()).isEqualTo(COBBLE);
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - 7);
  }

  @Test
  void theLineStopsAtAProtectedBlock() {
    line(1);
    axes.bench.world.set(0, 60, 10, "stone");
    Protector claim = ThrownWallTest.refusing(axes.bench.world.blockAt(0, 60, 6));
    AdaptApi.protection().register(claim);
    try {
      throwAt(0, 60, 10, false);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(laid(2, 5)).isEqualTo(4);
    assertThat(laid(6, 9)).isZero();
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - 4);
  }

  @Test
  void theLineEndsWhenTheBlocksRunOut() {
    line(1);
    axes.bench.player.inventory().setOffHand(new FakeItem(COBBLE, 3));
    axes.bench.world.set(0, 60, 10, "stone");

    throwAt(0, 60, 10, false);

    assertThat(laid(2, 9)).isEqualTo(3);
    assertThat(axes.bench.count(COBBLE)).isZero();
  }

  @Test
  void lookingUpLaysAColumnFromEyeHeight() {
    line(1);
    axes.bench.world.set(0, 72, 0, "stone");
    axes.bench.player.teleport(new Loc(axes.bench.world, 0.5D, 61D, 0.5D, 0F, -90F), null);

    throwAt(0, 72, 0, false);

    for (int y = 63; y <= 71; y++) {
      assertThat(axes.bench.world.blockAt(0, y, 0).type()).as("column at y " + y).isEqualTo(COBBLE);
    }
    assertThat(axes.bench.world.blockAt(0, 62, 0).isAir()).isTrue();
  }

  @Test
  void aSneakingThrowLaysNoLine() {
    line(1);
    axes.bench.world.set(0, 60, 10, "stone");

    throwAt(0, 60, 10, true);

    assertThat(laid(2, 9)).isZero();
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK);
  }

  @Test
  void theRangeCapGrowsWithLevel() {
    axes.bench.world.set(0, 60, 30, "stone");
    line(1);
    throwAt(0, 60, 30, false);
    assertThat(laid(2, 29)).isZero();

    axes.bench.kit.learn("axes", "architect", AbilitySlot.THIRD, 3);
    throwAt(0, 60, 30, false);
    assertThat(laid(2, 29)).isEqualTo(28);
  }

  @Test
  void turningThePreferenceOffLaysNoLine() {
    MutationAdaptation ability = line(1);
    axes.bench.profile.getData().getPreferences().set(ability.getId().toString(), "throwline", "OFF");
    axes.bench.world.set(0, 60, 10, "stone");

    throwAt(0, 60, 10, false);

    assertThat(laid(2, 9)).isZero();
  }

  private MutationAdaptation line(int level) {
    MutationAdaptation ability = axes.bench.ability("axes", "architect", AbilitySlot.THIRD, level);
    splitter = axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.platform.items().occluding("cobblestone");
    axes.bench.player.inventory().setOffHand(new FakeItem(COBBLE, STACK));
    return ability;
  }

  /** Throws the held axe and sticks it in the block at {@code x, y, z}, then waits out the laying. */
  private void throwAt(int x, int y, int z, boolean sneaking) {
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    splitter.clearCooldown(axes.bench.player);
    axes.bench.player.setSneaking(sneaking);
    ProjectileRef ball = axes.worldsplitterThrow();
    assertThat(ball).isNotNull();
    ball.teleport(new Loc(axes.bench.world, x + 0.5D, y + 1.2D, z + 0.5D, 0F, 0F), null);
    axes.land(ball, axes.bench.world.blockAt(x, y, z));
    axes.bench.advance(LAY_TICKS + 1);
  }

  /** Cobblestone blocks laid at y 60, x 0, from {@code fromZ} to {@code toZ}. */
  private int laid(int fromZ, int toZ) {
    int count = 0;
    for (int z = fromZ; z <= toZ; z++) {
      count += axes.bench.world.blockAt(0, 60, z).type().equals(COBBLE) ? 1 : 0;
    }
    return count;
  }
}
