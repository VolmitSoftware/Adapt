package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Golemancy, first ability: Harvest Crew sends a sweep's produce to your Deposit Node. */
class HarvestCrewTest {
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillGolemancy.class));
    runtime = HerbalismG5Tests.runtime(bench, 6, 6);
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void aNearbyHarvesterComesAndTheProduceGoesToTheDepositNode() {
    learn(1);
    HerbalismMob golem = HerbalismG5Tests.harvester(bench, runtime, 10.5D, 0.5D);

    sweep();

    assertThat(HerbalismG5Tests.chest(bench, 6, 6).container().contains(WHEAT, 1)).isTrue();
    assertThat(golem.pathedTo()).isNotNull();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelCallsHarvestersFromThirtyTwoBlocks() {
    learn(1);
    HerbalismMob far = HerbalismG5Tests.harvester(bench, runtime, 28.5D, 0.5D);
    sweep();
    assertThat(far.pathedTo()).isNull();

    bench.kit.learn("herbalism", "golemancy", AbilitySlot.FIRST, 3);
    HerbalismG2Tests.learnReplant(bench);
    bench.player.setCooldown(Id.minecraft("iron_hoe"), 0);
    sweep();

    assertThat(far.pathedTo()).isNotNull();
  }

  @Test
  void withoutAHarvesterTheProduceStaysWithYou() {
    learn(3);

    sweep();

    assertThat(HerbalismG5Tests.chest(bench, 6, 6).container().contains(WHEAT, 1)).isFalse();
    assertThat(bench.count(WHEAT)).isEqualTo(1);
  }

  private void learn(int level) {
    bench.ability("herbalism", "golemancy", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "golemancy", AbilitySlot.FIRST, HarvestCrew.class)).isNotNull();
    HerbalismG2Tests.learnReplant(bench);
  }

  private void sweep() {
    bench.world.set(new BlockPos(2, SignatureBench.Y - 1, 0), FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("wheat").with("age", "7"));
    BlockRef crop = bench.world.blockAt(2, SignatureBench.Y, 0);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    HerbalismG2Tests.click(bench, crop);
  }
}
