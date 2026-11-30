package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Crafting, first ability: Field Baker bakes a Harvest Moon sweep into bread. */
class FieldBakerTest {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id BREAD = Id.minecraft("bread");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillCrafting.class));
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("crafting_table"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLevelBakesHalfTheWheat() {
    bench.ability("herbalism", "crafting", AbilitySlot.FIRST, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);

    sweep();

    assertThat(bench.count(BREAD)).isEqualTo(1);
    assertThat(bench.count(WHEAT)).isEqualTo(3);
  }

  @Test
  void theTopLevelBakesAllOfItWithProvisionersPortion() {
    bench.ability("herbalism", "crafting", AbilitySlot.FIRST, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);

    sweep();

    assertThat(bench.count(BREAD)).isEqualTo(3);
    assertThat(bench.count(WHEAT)).isZero();
  }

  @Test
  void withoutATableTheHarvestStaysRaw() {
    bench.ability("herbalism", "crafting", AbilitySlot.FIRST, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().setOffHand(FakeItem.empty());

    sweep();

    assertThat(bench.count(BREAD)).isZero();
    assertThat(bench.count(WHEAT)).isEqualTo(6);
  }

  private void sweep() {
    BlockRef first = null;
    for (int x = 0; x < 6; x++) {
      BlockRef crop = HerbalismG1Fixtures.wheat(bench, x, 61, 2, 7);
      first = first == null ? crop : first;
    }
    HerbalismG1Fixtures.click(bench, first);
  }
}
