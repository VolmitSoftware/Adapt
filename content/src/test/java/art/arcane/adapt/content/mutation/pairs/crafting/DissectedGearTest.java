package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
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

/** Crafting leading Discovery, third ability: Dissected Gear credits Field Notes for dropped gear taken apart. */
class DissectedGearTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");

  @TempDir
  Path data;

  private CraftingBench craft;
  private DissectedGear gear;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillDiscovery.class, "discovery");
    SalvageRecipes.add(craft.bench.platform);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void takingApartAZombiesDropBanksFieldNotes() {
    gear = craft.ability(AbilitySlot.THIRD, 1, DissectedGear.class);
    craft.learn("discovery", "discovery/field_notes", 1, DiscoveryFieldNotes.class);
    craft.dropAhead(dropOf(CraftingBench.item("iron_block")));

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
    assertThat(banked()).isGreaterThan(0D);
  }

  @Test
  void aDroppedChestplateComesApartBesideARepairRecipeForAnyArmor() {
    gear = craft.ability(AbilitySlot.THIRD, 1, DissectedGear.class);
    craft.learn("discovery", "discovery/field_notes", 1, DiscoveryFieldNotes.class);
    SalvageRecipes.addChestplate(craft.bench.platform);
    SalvageRecipes.addAnyArmorRepair(craft.bench.platform);
    craft.dropAhead(dropOf(CraftingBench.item("iron_chestplate")));

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
  }

  @Test
  void theDailyCapStopsCrediting() {
    gear = craft.ability(AbilitySlot.THIRD, 3, DissectedGear.class);
    gear.getConfig().dailyCap = 3;
    craft.learn("discovery", "discovery/field_notes", 1, DiscoveryFieldNotes.class);
    craft.dropAhead(dropOf(CraftingBench.item("iron_block")));
    craft.sneakUse(FakeItem.tool("shears", 238));
    double capped = banked();
    craft.clearDrops();
    craft.dropAhead(dropOf(CraftingBench.item("iron_block")));
    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
    assertThat(capped).isGreaterThan(0D);
    assertThat(banked()).isEqualTo(capped);
  }

  @Test
  void theDailyCapOutlastsTheQuitSweep() {
    gear = craft.ability(AbilitySlot.THIRD, 3, DissectedGear.class);
    gear.getConfig().dailyCap = 3;
    craft.learn("discovery", "discovery/field_notes", 1, DiscoveryFieldNotes.class);
    craft.dropAhead(dropOf(CraftingBench.item("iron_block")));
    craft.sneakUse(FakeItem.tool("shears", 238));
    double capped = banked();
    craft.clearDrops();

    PlayerStateRegistry.clearPlayer(craft.bench.player.uuid());
    craft.dropAhead(dropOf(CraftingBench.item("iron_block")));
    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(banked()).isEqualTo(capped);
  }

  @Test
  void gearNoMobDroppedIsLeftToDeconstruction() {
    craft.ability(AbilitySlot.THIRD, 3, DissectedGear.class);
    craft.learn("discovery", "discovery/field_notes", 1, DiscoveryFieldNotes.class);
    craft.dropAhead(CraftingBench.item("iron_block"));

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
  }

  private double banked() {
    return SpeciesNotes.bankedBonus(gear.getPlayer(craft.bench.player), ZOMBIE, 5D);
  }

  private ItemRef dropOf(ItemRef gear) {
    ItemRef piece = FakeItem.tool(gear.type(), 100);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 5D, 61D, 5D);
    EntityDeathEvent death = craft.bench.adapt.post(new EntityDeathEvent(zombie, craft.bench.player, craft.bench.player,
        craft.bench.player, DamageCause.ENTITY_ATTACK, List.of(piece), 0));
    return Drops.of(craft, death, gear.type());
  }
}
