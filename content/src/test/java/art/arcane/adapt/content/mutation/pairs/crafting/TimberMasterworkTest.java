package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Axes, second ability: Timber Masterwork favours gear made from your own wood. */
class TimberMasterworkTest {
  private static final DataKey<UUID> CHOPPED = DataKey.adapt("chopped_by", DataCodecs.UUID_STRING);

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void yourLogsMarkThePlanksCutFromThem() {
    craft.ability(AbilitySlot.SECOND, 1, TimberMasterwork.class);
    ItemRef log = chop();

    ItemRef planks = craft.prepare(CraftingBench.item("oak_planks", 4), Id.minecraft("oak_planks"), log).result();
    ItemRef plain = craft.prepare(CraftingBench.item("oak_planks", 4), Id.minecraft("oak_planks"),
        CraftingBench.item("oak_log")).result();

    assertThat(planks.data().get(CHOPPED)).isEqualTo(craft.bench.player.uuid());
    assertThat(plain.data().get(CHOPPED)).isNull();
  }

  @Test
  void gearOfYourOwnWoodAlwaysRollsAtTheTopLevel() {
    craft.ability(AbilitySlot.SECOND, 3, TimberMasterwork.class);
    craft.learn("crafting", "crafting/masterwork", 5, CraftingMasterwork.class);
    ItemRef planks = craft.prepare(CraftingBench.item("oak_planks", 4), Id.minecraft("oak_planks"), chop()).result();

    int rolled = 0;
    for (int axe = 0; axe < 20; axe++) {
      ItemRef made = craft.craft(FakeItem.tool("wooden_pickaxe", 59), Id.minecraft("wooden_pickaxe"), planks, planks,
          planks, CraftingBench.item("stick"), CraftingBench.item("stick")).currentItem();
      rolled += Forging.isMasterwork(made) ? 1 : 0;
    }

    assertThat(rolled).isEqualTo(20);
  }

  @Test
  void someoneElsesLogsStayUnmarked() {
    craft.mutateOnly();
    ItemRef log = chop();

    assertThat(log.data().get(CHOPPED)).isNull();
  }

  private ItemRef chop() {
    ItemEntityRef drop = craft.bench.world.dropItem(new Vec3(2D, 61D, 2D), CraftingBench.item("oak_log"));
    craft.bench.adapt.post(new BlockDropItemEvent(craft.bench.player, craft.bench.world.blockAt(2, 61, 2),
        FakeBlockState.of("oak_log"), List.of(drop)));
    return drop.item();
  }
}
