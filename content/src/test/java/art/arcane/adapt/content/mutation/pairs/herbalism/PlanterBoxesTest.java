package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Architect, third ability: Planter Boxes grow crops on your own soil an extra stage. */
class PlanterBoxesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PlanterBoxes boxes;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelGrowsACropOnYourOwnSoilEveryPulse() {
    learn(3);
    BlockRef crop = bed(2, true);

    boxes.onTick();

    assertThat(crop.state().age()).isEqualTo(1);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void soilYouPlacedBeforeLoggingOutStillCounts() {
    learn(3);
    BlockRef crop = bed(2, true);

    boxes.on(new PlayerQuitEvent(bench.player));
    boxes.onTick();

    assertThat(crop.state().age()).isEqualTo(1);
  }

  @Test
  void cropsOnSoilYouDidNotPlaceGetNothing() {
    learn(3);
    BlockRef crop = bed(2, false);

    boxes.onTick();

    assertThat(crop.state().age()).isZero();
  }

  @Test
  void withoutWildgrowthNothingGrows() {
    bench.ability("herbalism", "architect", AbilitySlot.THIRD, 3);
    boxes = bench.handler("herbalism", "architect", AbilitySlot.THIRD, PlanterBoxes.class);
    BlockRef crop = bed(2, true);

    boxes.onTick();

    assertThat(crop.state().age()).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "architect", AbilitySlot.THIRD, level);
    boxes = bench.handler("herbalism", "architect", AbilitySlot.THIRD, PlanterBoxes.class);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
  }

  private BlockRef bed(int x, boolean placed) {
    bench.world.set(new BlockPos(x, SignatureBench.Y + 2, 0), FakeBlockState.of("farmland"));
    BlockRef soil = bench.world.blockAt(x, SignatureBench.Y + 2, 0);
    if (placed) {
      bench.adapt.post(new BlockPlaceEvent(bench.player, soil, FakeBlockState.of("air"), soil.relative(0, -1, 0),
          new FakeItem(Id.minecraft("farmland"), 1), Hand.MAIN_HAND));
    }
    bench.world.set(new BlockPos(x, SignatureBench.Y + 3, 0), FakeBlockState.of("wheat").with("age", "0"));
    return bench.world.blockAt(x, SignatureBench.Y + 3, 0);
  }
}
