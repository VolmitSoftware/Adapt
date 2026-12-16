package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Architect, second ability: Wrecking Throw knocks down your own recent placements. */
class WreckingThrowTest {
  private static final Id PLANKS = Id.minecraft("oak_planks");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowIntoYourWallBreaksItAndHandsItBack() {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, 1);
    wall(5);

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 6));

    assertThat(axes.bench.count(PLANKS)).isEqualTo(3);
    assertThat(axes.bench.world.blockAt(0, 62, 6).isAir()).isTrue();
  }

  @Test
  void theTopLevelBreaksMore() {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, 3);
    wall(9);

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 6));

    assertThat(axes.bench.count(PLANKS)).isEqualTo(7);
  }

  @Test
  void blocksYouDidNotPlaceStay() {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, 3);
    axes.bench.world.set(0, 62, 6, "oak_planks");

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 6));

    assertThat(axes.bench.world.blockAt(0, 62, 6).type()).isEqualTo(PLANKS);
  }

  @Test
  void aPlacedBlockHoldingABlockEntityIsNotWrecked() {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, 3);
    axes.bench.world.blockEntity(new BlockPos(0, 62, 6));
    wall(1);

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 6));

    assertThat(axes.bench.world.blockAt(0, 62, 6).type()).isEqualTo(PLANKS);
    assertThat(axes.bench.count(PLANKS)).isZero();
  }

  @Test
  void aBlockThatGainedABlockEntityAfterPlacingIsNotWrecked() {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, 3);
    wall(1);
    axes.bench.world.blockEntity(new BlockPos(0, 62, 6));

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 6));

    assertThat(axes.bench.world.blockAt(0, 62, 6).type()).isEqualTo(PLANKS);
  }

  @Test
  void throwingAtAPartlyEatenCakeCannotReturnAWholeCake() {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, 3);
    BlockPos pos = new BlockPos(0, 62, 6);
    axes.bench.world.set(pos, FakeBlockState.of("cake").with("bites", "0"));
    axes.bench.adapt.post(new BlockPlaceEvent(axes.bench.player, axes.bench.world.blockAt(pos),
        FakeBlockState.of("air"), null, FakeItem.of("cake"), Hand.MAIN_HAND));
    axes.bench.world.set(pos, FakeBlockState.of("cake").with("bites", "5"));

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(pos));

    assertThat(axes.bench.count(Id.minecraft("cake"))).isZero();
    assertThat(axes.bench.world.blockAt(pos).state().property("bites")).isEqualTo("5");
  }

  @Test
  void aSpotRefilledWithAnotherBlockIsNotYours() {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, 3);
    wall(1);
    axes.bench.world.set(0, 62, 6, "stone");

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 6));

    assertThat(axes.bench.world.blockAt(0, 62, 6).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(axes.bench.count(Id.minecraft("stone"))).isZero();
  }

  @Test
  void aBlockSomeoneElsePlacesOnYourSpotIsNotYours() {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, 3);
    wall(1);
    FakePlayer other = axes.bench.platform.player("Other", 4.5D, 61D, 0.5D);
    axes.bench.adapt.post(new BlockPlaceEvent(other, axes.bench.world.blockAt(0, 62, 6),
        FakeBlockState.of("air"), null, FakeItem.of("oak_planks"), Hand.MAIN_HAND));

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 6));

    assertThat(axes.bench.world.blockAt(0, 62, 6).type()).isEqualTo(PLANKS);
  }

  private void wall(int blocks) {
    for (int i = 0; i < blocks; i++) {
      axes.bench.world.set(i, 62, 6, "oak_planks");
      axes.bench.adapt.post(new BlockPlaceEvent(axes.bench.player, axes.bench.world.blockAt(i, 62, 6),
          FakeBlockState.of("air"), null, FakeItem.of("oak_planks"), Hand.MAIN_HAND));
    }
  }
}
