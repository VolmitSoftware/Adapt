package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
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

/** Axes leading Crafting, third ability: Tinkered Edge lets a combined axe shred past the Sunder cap. */
class TinkeredEdgeTest {
  private static final Id EXTRA = Id.of("adapt", "axes-tinkered-edge");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillCrafting.class));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aCombinedAxeAddsStacksPastTheCap() {
    axes.bench.ability("axes", "crafting", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.player.holding(combine());

    hit(AxesKit.sunderCap(axes.bench.player) + 3);

    assertThat(zombie.modifier(Attributes.ARMOR, EXTRA)).isNotNull();
    assertThat(zombie.modifier(Attributes.ARMOR, EXTRA).amount()).isEqualTo(-1D * shred());
  }

  @Test
  void theTopLevelAddsUpToThree() {
    axes.bench.ability("axes", "crafting", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.player.holding(combine());

    hit(AxesKit.sunderCap(axes.bench.player) + 6);

    assertThat(zombie.modifier(Attributes.ARMOR, EXTRA).amount()).isEqualTo(-3D * shred());
  }

  @Test
  void aPlainAxeStopsAtTheCap() {
    axes.bench.ability("axes", "crafting", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));

    hit(AxesKit.sunderCap(axes.bench.player) + 6);

    assertThat(zombie.modifier(Attributes.ARMOR, EXTRA)).isNull();
  }

  private double shred() {
    SunderingCleave cleave = AxesKit.sunderingCleave(axes.bench.player);
    return cleave.getShredPerStack(cleave.getActiveLevel(axes.bench.player));
  }

  private ItemRef combine() {
    CraftItemEvent craft = axes.bench.adapt.post(new CraftItemEvent(axes.bench.player, InventoryKind.WORKBENCH, 0, 0,
        ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, FakeItem.tool("iron_axe", 250), FakeItem.empty(), null,
        CraftItemEvent.RecipeKind.SHAPELESS, List.of(FakeItem.tool("iron_axe", 250), FakeItem.tool("iron_axe", 250))));
    return craft.currentItem();
  }

  private void hit(int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
  }
}
