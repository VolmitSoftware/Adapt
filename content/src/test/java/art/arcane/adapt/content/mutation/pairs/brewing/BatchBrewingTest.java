package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Crafting, first ability: Batch Brewing refills your stand for extra rounds. */
class BatchBrewingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillCrafting.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private BlockRef stand(UUID owner) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, owner);
    return stand;
  }

  @Test
  void afterAShiftClickTheFinishedBrewIsSwappedForFreshBasesAndIngredient() {
    bench.ability("brewing", "crafting", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "crafting", AbilitySlot.FIRST, BatchBrewing.class);
    BlockRef stand = stand(bench.player.uuid());
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    bench.player.inventory().setItem(10, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")));
    bench.player.inventory().setItem(11, new FakeItem(Id.minecraft("sugar"), 4));

    shiftClick(stand);
    finish(stand, inside);
    bench.advance(2);

    assertThat(inside.bottle(0).potionContents().orElseThrow().potion()).isEqualTo(Id.minecraft("awkward"));
    assertThat(inside.ingredient().type()).isEqualTo(Id.minecraft("sugar"));
    assertThat(bench.count(Id.minecraft("potion"))).isEqualTo(1);
  }

  @Test
  void theRoundsRunOut() {
    bench.ability("brewing", "crafting", AbilitySlot.FIRST, 1);
    BlockRef stand = stand(bench.player.uuid());
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    bench.player.inventory().setItem(10, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")));
    bench.player.inventory().setItem(12, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")));
    bench.player.inventory().setItem(11, new FakeItem(Id.minecraft("sugar"), 4));

    shiftClick(stand);
    finish(stand, inside);
    bench.advance(2);
    inside.setIngredient(FakeItem.empty());
    finish(stand, inside);
    bench.advance(2);

    assertThat(inside.ingredient().isEmpty()).isTrue();
  }

  @Test
  void aPlainBrewIsNotRefilled() {
    bench.ability("brewing", "crafting", AbilitySlot.FIRST, 3);
    BlockRef stand = stand(bench.player.uuid());
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    bench.player.inventory().setItem(10, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")));

    finish(stand, inside);
    bench.advance(2);

    assertThat(inside.bottle(0).potionContents().orElseThrow().potion()).isEqualTo(Id.minecraft("swiftness"));
  }

  private void shiftClick(BlockRef stand) {
    bench.player.openContainer(stand);
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING, InventoryKind.PLAYER, 11, 14,
        SlotKind.CONTAINER, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1,
        new FakeItem(Id.minecraft("sugar"), 4), FakeItem.empty()));
  }

  private void finish(BlockRef stand, FakeBrewingStand inside) {
    ItemRef done = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"));
    inside.setBottle(0, done);
    bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"),
        List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward"))), new ArrayList<>(List.of(done)), 10, 0));
  }
}
