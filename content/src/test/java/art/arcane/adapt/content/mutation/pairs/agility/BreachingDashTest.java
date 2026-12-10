package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Pickaxe, first ability: Breaching Dash smashes stone in a pickaxe dash. */
class BreachingDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPickaxeDashBreaksTheStoneAhead() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(0, SignatureBench.Y, 1, "stone");
    bench.world.set(0, SignatureBench.Y + 1, 1, "stone");

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 1).isAir()).isFalse();
  }

  @Test
  void aDashLeavesATemporaryBlockStanding() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(0, SignatureBench.Y, 1, "stone");
    BlockRef fill = bench.world.blockAt(0, SignatureBench.Y, 1);
    TemporaryBlocks.hold(fill);
    try {
      AgilityParents.sprintJump(bench);
      AgilityParents.leftClickAir(bench);

      assertThat(fill.isAir()).isFalse();
    } finally {
      TemporaryBlocks.release(fill);
    }
  }

  @Test
  void aDashWithoutAPickaxeBreaksNothing() {
    learn(3);
    bench.world.set(0, SignatureBench.Y, 1, "stone");

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).isAir()).isFalse();
  }

  private void learn(int level) {
    bench.ability("agility", "pickaxe", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
