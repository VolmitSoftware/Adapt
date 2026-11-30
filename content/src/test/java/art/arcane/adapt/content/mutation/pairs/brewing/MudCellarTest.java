package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EffectInstance;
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

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Excavation, second ability: Mud Cellar speeds and lengthens brews on soft floors. */
class MudCellarTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillExcavation.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aStandOnMudBrewsLongerPotions() {
    bench.ability("brewing", "excavation", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "excavation", AbilitySlot.SECOND, MudCellar.class);
    BlockRef stand = stand("mud");

    BrewEvent brew = brew(stand);

    assertThat(Brews.effects(brew.results().get(0))).contains(EffectInstance.of(BrewTestKit.SPEED, 3960, 0));
  }

  @Test
  void theTopLevelBrewsThirtyPercentFaster() {
    bench.ability("brewing", "excavation", AbilitySlot.SECOND, 3);
    MudCellar cellar = bench.handler("brewing", "excavation", AbilitySlot.SECOND, MudCellar.class);
    BlockRef stand = stand("clay");
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBrewingTime(400);
    bench.player.openContainer(stand);
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING, InventoryKind.BREWING, 0, 0,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), FakeItem.empty()));

    cellar.onTick();
    bench.advance(1);

    assertThat(inside.brewingTime()).isEqualTo(394);
  }

  @Test
  void aStandOnStoneBrewsAsUsual() {
    bench.ability("brewing", "excavation", AbilitySlot.SECOND, 3);
    BlockRef stand = stand("stone");

    BrewEvent brew = brew(stand);

    assertThat(brew.results().get(0).potionContents().orElseThrow().customEffects()).isEmpty();
  }

  private BlockRef stand(String floor) {
    bench.world.set(0, SignatureBench.Y - 1, 3, floor);
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    return stand;
  }

  private BrewEvent brew(BlockRef stand) {
    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"))));
    return bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0));
  }
}
