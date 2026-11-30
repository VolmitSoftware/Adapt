package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Brewing leading Discovery, third ability: Climate Still speeds stands in hot biomes. */
class ClimateStillTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillDiscovery.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void desertAndNetherStandsCountAsHot() {
    assertThat(ClimateStill.hot(standIn("desert"))).isTrue();
    assertThat(ClimateStill.hot(standIn("basalt_deltas"))).isTrue();
  }

  @Test
  void aPlainsStandIsNotHot() {
    assertThat(ClimateStill.hot(standIn("plains"))).isFalse();
  }

  @Test
  void aStandInTheCoolPlainsBrewsAtItsOwnPace() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    ClimateStill still = bench.handler("brewing", "discovery", AbilitySlot.THIRD, ClimateStill.class);
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBrewingTime(400);
    bench.player.openContainer(stand);
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING, InventoryKind.BREWING, 0, 0,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), FakeItem.empty()));

    still.onTick();
    bench.advance(1);

    assertThat(inside.brewingTime()).isEqualTo(400);
  }

  private static BlockRef standIn(String biome) {
    BlockRef stand = mock(BlockRef.class);
    when(stand.biome()).thenReturn(Id.minecraft(biome));
    return stand;
  }
}
