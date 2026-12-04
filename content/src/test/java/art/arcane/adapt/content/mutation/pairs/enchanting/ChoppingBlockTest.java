package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Axes, third ability: Chopping Block splits single books off an off hand book. */
class ChoppingBlockTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void theFirstLevelSplitsOneBookPerChop() {
    bench.ability("enchanting", "axes", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "axes", AbilitySlot.THIRD, ChoppingBlock.class)).isNotNull();
    bench.player.inventory().setOffHand(threeEnchantBook());

    chop("oak_log");

    assertThat(bench.player.inventory().offHand().storedEnchantments()).hasSize(2);
    assertThat(bench.count(Id.minecraft("enchanted_book"))).isEqualTo(2);
  }

  @Test
  void theTopLevelSplitsTheWholeBook() {
    bench.ability("enchanting", "axes", AbilitySlot.THIRD, 3);
    bench.player.inventory().setOffHand(threeEnchantBook());

    chop("oak_log");

    assertThat(bench.player.inventory().offHand().storedEnchantments()).hasSize(1);
    assertThat(bench.count(Id.minecraft("enchanted_book"))).isEqualTo(3);
  }

  @Test
  void aSplittingChopLeavesTheLogUnstripped() {
    bench.ability("enchanting", "axes", AbilitySlot.THIRD, 1);
    bench.player.inventory().setOffHand(threeEnchantBook());

    assertThat(chop("oak_log").isCancelled()).isTrue();
  }

  @Test
  void stoneSplitsNothing() {
    bench.ability("enchanting", "axes", AbilitySlot.THIRD, 3);
    bench.player.inventory().setOffHand(threeEnchantBook());

    chop("stone");

    assertThat(bench.player.inventory().offHand().storedEnchantments()).hasSize(3);
  }

  private PlayerInteractEvent chop(String block) {
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.world.set(2, SignatureBench.Y, 0, block);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), bench.world.blockAt(2, SignatureBench.Y, 0), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private static FakeItem threeEnchantBook() {
    FakeItem book = Moves.book("sharpness", 3);
    book.setStoredEnchantment(Id.minecraft("unbreaking"), 2);
    book.setStoredEnchantment(Id.minecraft("looting"), 1);
    return book;
  }
}
