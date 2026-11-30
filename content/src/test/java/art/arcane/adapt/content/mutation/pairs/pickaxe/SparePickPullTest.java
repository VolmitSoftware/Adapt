package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Rift, second ability: Spare Pick Pull trades the worn pick for the best spare. */
class SparePickPullTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillRift.class));
    bench.kit.mutate("pickaxe", "rift");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.player.enderChest().setItem(0, FakeItem.tool("stone_pickaxe", 131));
    bench.player.enderChest().setItem(1, FakeItem.tool("netherite_pickaxe", 2031));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theBestSpareComesToHandAndTheWornPickGoesIn() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.SECOND, 1);

    PickaxeKit.pactCatch(bench);
    bench.advance(2);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("netherite_pickaxe"));
    assertThat(bench.player.enderChest().item(1).type()).isEqualTo(Id.minecraft("iron_pickaxe"));
  }

  @Test
  void withoutTheAbilityTheWornPickStays() {

    PickaxeKit.pactCatch(bench);
    bench.advance(2);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_pickaxe"));
  }
}
