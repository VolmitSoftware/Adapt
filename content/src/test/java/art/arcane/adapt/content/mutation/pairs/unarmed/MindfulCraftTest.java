package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Crafting, second ability: Mindful Craft charges a craft beside your table. */
class MindfulCraftTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillCrafting.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private MindfulCraft learn(int level) {
    bench.ability("unarmed", "crafting", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "crafting", AbilitySlot.SECOND, MindfulCraft.class);
  }

  private CraftItemEvent craft() {
    return bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, FakeItem.tool("iron_pickaxe", 250), FakeItem.empty(),
        Id.minecraft("iron_pickaxe"), CraftItemEvent.RecipeKind.SHAPED, List.of()));
  }

  private void sit(MindfulCraft craft, int seconds) {
    moves.meditate();
    for (int i = 0; i < seconds; i++) {
      craft.onTick();
    }
  }

  @Test
  void tenSecondsBesideYourTableAddsATenthOfDurabilityAtTheFirstLevel() {
    MindfulCraft craft = learn(1);
    moves.place(1, SignatureBench.Y, 0, "crafting_table");
    sit(craft, 10);

    CraftItemEvent made = craft();

    assertThat(MaxDurability.of(made.currentItem())).isEqualTo(275);
    assertThat(MaxDurability.of(craft().currentItem())).isEqualTo(250);
  }

  @Test
  void theTopLevelChargesInFiveSecondsForAThird() {
    MindfulCraft craft = learn(3);
    moves.place(1, SignatureBench.Y, 0, "crafting_table");
    sit(craft, 5);

    assertThat(MaxDurability.of(craft().currentItem())).isEqualTo(325);
  }

  @Test
  void aTableNobodyPlacedChargesNothing() {
    MindfulCraft craft = learn(3);
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("crafting_table"));
    sit(craft, 5);

    assertThat(MaxDurability.of(craft().currentItem())).isEqualTo(250);
  }
}
