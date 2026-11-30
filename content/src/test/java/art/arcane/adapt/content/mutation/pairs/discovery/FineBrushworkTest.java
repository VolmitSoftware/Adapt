package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Crafting, second ability: Fine Brushwork rolls again with a brush you crafted. */
class FineBrushworkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBrushYouCraftedRollsAgain() {
    learn(1).getConfig().chanceShareByLevel = new double[]{100D, 100D, 100D};
    CraftItemEvent craft = DiscoveryBench.craft(bench, FakeItem.tool("brush", 64), List.of());
    bench.player.holding(craft.currentItem());

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theTopLevelRollsTwice() {
    FineBrushwork brushwork = learn(3);

    assertThat(brushwork.rolls(3)).isEqualTo(2);
    assertThat(brushwork.rolls(1)).isEqualTo(1);
  }

  @Test
  void aBrushSomeoneElseMadeRollsNothingExtra() {
    learn(3).getConfig().chanceShareByLevel = new double[]{100D, 100D, 100D};
    bench.player.holding(FakeItem.tool("brush", 64));

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private FineBrushwork learn(int level) {
    bench.ability("discovery", "crafting", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "crafting", AbilitySlot.SECOND, FineBrushwork.class);
  }
}
