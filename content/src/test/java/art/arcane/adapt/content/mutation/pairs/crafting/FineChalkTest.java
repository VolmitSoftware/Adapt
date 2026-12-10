package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Architect, third ability: Fine Chalk lets Masterwork wands set points from afar. */
class FineChalkTest {
  @TempDir
  Path data;

  private CraftingBench craft;
  private double base;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillArchitect.class, "architect");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aMasterworkWandReachesABlockBeyondArmsLength() {
    craft.ability(AbilitySlot.THIRD, 1, FineChalk.class);
    craft.learn("architect", "architect/chalk_line", 1, ArchitectChalkLine.class);
    base = reach();

    click(Forging.mark(ChalkWandItem.create(ChalkWandItem.Mode.LINE), 20));

    assertThat(reach()).isEqualTo(base + 8D);
  }

  @Test
  void aBlockClickThatChalkLineTakesStillLengthensTheReach() {
    craft.ability(AbilitySlot.THIRD, 1, FineChalk.class);
    craft.learn("architect", "architect/chalk_line", 1, ArchitectChalkLine.class);
    base = reach();
    ItemRef wand = Forging.mark(ChalkWandItem.create(ChalkWandItem.Mode.LINE), 20);
    craft.bench.player.holding(wand);
    craft.bench.world.set(0, 60, 2, "stone");

    PlayerInteractEvent click = craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player,
        InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND, wand, craft.bench.world.blockAt(0, 60, 2), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(click.isUseDenied()).isTrue();
    assertThat(reach()).isEqualTo(base + 8D);
  }

  @Test
  void aPlainWandDoesNotReachFurther() {
    craft.ability(AbilitySlot.THIRD, 3, FineChalk.class);
    craft.learn("architect", "architect/chalk_line", 1, ArchitectChalkLine.class);
    base = reach();

    click(ChalkWandItem.create(ChalkWandItem.Mode.LINE));

    assertThat(reach()).isEqualTo(base);
  }

  @Test
  void puttingTheWandAwayRestoresTheReach() {
    craft.ability(AbilitySlot.THIRD, 1, FineChalk.class);
    craft.learn("architect", "architect/chalk_line", 1, ArchitectChalkLine.class);
    base = reach();
    click(Forging.mark(ChalkWandItem.create(ChalkWandItem.Mode.LINE), 20));

    craft.bench.player.holding(CraftingBench.item("stone"));
    craft.bench.adapt.post(new PlayerItemHeldEvent(craft.bench.player, 1, 0));

    assertThat(reach()).isEqualTo(base);
  }

  private double reach() {
    return craft.bench.player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE);
  }

  private void click(ItemRef wand) {
    craft.bench.player.holding(wand);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        wand, null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
