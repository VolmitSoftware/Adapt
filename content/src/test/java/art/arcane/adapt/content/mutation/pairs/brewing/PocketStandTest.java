package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Crafting, third ability: Pocket Stand opens your stand from afar. */
class PocketStandTest {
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
  void aStandInHandOpensYourLastStandFromAcrossTheRoom() {
    bench.ability("brewing", "crafting", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "crafting", AbilitySlot.THIRD, PocketStand.class);
    BlockRef stand = remember(bench.player.uuid(), 3);

    use();

    assertThat(bench.player.openContainerBlock()).contains(stand);
    assertThat(bench.player.openTitle()).isEqualTo("Pocket Stand");
  }

  @Test
  void theFirstLevelReachesThirtyTwoBlocksButTheTopReachesFurther() {
    bench.ability("brewing", "crafting", AbilitySlot.THIRD, 3);
    BlockRef stand = remember(bench.player.uuid(), 100);

    use();

    assertThat(bench.player.openContainerBlock()).contains(stand);
  }

  @Test
  void aStandOutOfReachStaysShut() {
    bench.ability("brewing", "crafting", AbilitySlot.THIRD, 1);
    remember(bench.player.uuid(), 100);

    use();

    assertThat(bench.player.openContainerBlock()).isEmpty();
  }

  @Test
  void withNoStandOpenedSinceJoiningItSaysToOpenOneFirst() {
    bench.ability("brewing", "crafting", AbilitySlot.THIRD, 1);

    use();

    assertThat(bench.player.openContainerBlock()).isEmpty();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Open one of your brewing stands first"));
  }

  private BlockRef remember(UUID owner, int z) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, z, "brewing_stand").blockAt(0, SignatureBench.Y, z);
    bench.world.blockInventory(new BlockPos(0, SignatureBench.Y, z), new FakeInventory());
    BlockOwners.setOwner(stand, owner);
    bench.adapt.post(new InventoryOpenEvent(bench.player, InventoryKind.BREWING, new FakeInventory(), stand, null));
    bench.player.closeInventory();
    return stand;
  }

  private void use() {
    ItemRef held = FakeItem.of("brewing_stand");
    bench.player.holding(held);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, held, null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
