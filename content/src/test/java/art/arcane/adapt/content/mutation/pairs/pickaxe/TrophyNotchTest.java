package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeGemPolish;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Swords, third ability: Trophy Notch counts a polished skull as an heirloom kill. */
class TrophyNotchTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem sword;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillSwords.class));
    bench.kit.mutate("pickaxe", "swords");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", PickaxeGemPolish.class, 1);
    sword = FakeItem.tool("iron_sword", 250);
    bench.player.inventory().setItem(1, sword);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPolishedSkullNotchesTheHeirloom() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.THIRD, 1);
    sword.data().set(SwordsHeirloomEdge.FLAG_KEY, (byte) 1);

    bench.breakBlock(bench.world.set(2, 60, 2, "skeleton_skull").blockAt(2, 60, 2));

    assertThat(bench.player.inventory().item(1).data().getOrDefault(SwordsHeirloomEdge.KILLS_KEY, 0)).isEqualTo(1);
  }

  @Test
  void anOrdinarySwordIsNotNotched() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.set(2, 60, 2, "skeleton_skull").blockAt(2, 60, 2));

    assertThat(bench.player.inventory().item(1).data().has(SwordsHeirloomEdge.KILLS_KEY)).isFalse();
  }
}
