package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.InventoryRef;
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

/** Herbalism leading Golemancy, second ability: Shared Compost composts what golems delivered to a Deposit Node. */
class SharedCompostTest {
  private static final Id SEEDS = Id.minecraft("wheat_seeds");
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;
  private InventoryRef node;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillGolemancy.class));
    runtime = HerbalismG5Tests.runtime(bench, 3, 0);
    node = HerbalismG5Tests.chest(bench, 3, 0).container();
    node.addItem(new FakeItem(SEEDS, 8));
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void theCascadeTakesTheNodesSeedsAndPaysBoneMealPerHarvester() {
    learn(1);
    HerbalismG5Tests.harvester(bench, runtime, 8.5D, 0.5D);

    BlockRef composter = compost();

    assertThat(node.contains(SEEDS, 1)).isFalse();
    assertThat(node.contains(BONE_MEAL, 1)).isTrue();
    assertThat(composter.state().property("level")).isNotEqualTo("0");
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelPaysThreePerHarvester() {
    learn(3);
    node.addItem(new FakeItem(SEEDS, 24));
    HerbalismG5Tests.harvester(bench, runtime, 8.5D, 0.5D);

    compost();

    assertThat(node.contains(BONE_MEAL, 3)).isTrue();
    assertThat(node.contains(BONE_MEAL, 4)).isFalse();
  }

  @Test
  void withoutHarvestersNoBoneMealIsPaid() {
    learn(3);

    compost();

    assertThat(node.contains(SEEDS, 1)).isFalse();
    assertThat(node.contains(BONE_MEAL, 1)).isFalse();
  }

  private void learn(int level) {
    bench.ability("herbalism", "golemancy", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "golemancy", AbilitySlot.SECOND, SharedCompost.class)).isNotNull();
    bench.upgrade("herbalism", HarvestMoon.class, 3);
  }

  private BlockRef compost() {
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("composter").with("level", "0"));
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));
    BlockRef composter = bench.world.blockAt(2, SignatureBench.Y, 0);
    HerbalismG2Tests.click(bench, composter);
    return composter;
  }
}
