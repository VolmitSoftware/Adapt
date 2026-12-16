package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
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

/** Brewing leading Rift, second ability: Brewed Delivery sends finished potions to your ender chest. */
class BrewedDeliveryTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillRift.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aFinishedBrewSendsOneBottleToYourEnderChest() {
    bench.ability("brewing", "rift", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "rift", AbilitySlot.SECOND, BrewedDelivery.class);

    BrewEvent brew = brew(bench.player.uuid());

    assertThat(brew.results().get(0).isEmpty()).isTrue();
    assertThat(brew.results().get(1).isEmpty()).isFalse();
    assertThat(bench.player.enderChest().contains(Id.minecraft("potion"), 1)).isTrue();
  }

  @Test
  void theTopLevelSendsAllThree() {
    bench.ability("brewing", "rift", AbilitySlot.SECOND, 3);

    BrewEvent brew = brew(bench.player.uuid());

    assertThat(brew.results()).allSatisfy((ItemRef potion) -> assertThat(potion.isEmpty()).isTrue());
    assertThat(bench.player.enderChest().contains(Id.minecraft("potion"), 3)).isTrue();
  }

  @Test
  void aStackedPotionOnlyMovesTheBottlesPaidForByThisLevel() {
    bench.ability("brewing", "rift", AbilitySlot.SECOND, 1);
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    ItemRef three = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")).copyWithAmount(3);
    var results = new ArrayList<>(List.of(three));

    BrewEvent brew = bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0));

    assertThat(brew.results().getFirst().amount()).isEqualTo(2);
    assertThat(bench.player.enderChest().contains(three.type(), 1)).isTrue();
    assertThat(bench.player.enderChest().contains(three.type(), 2)).isFalse();
  }

  @Test
  void someoneElsesStandKeepsItsBrew() {
    bench.ability("brewing", "rift", AbilitySlot.SECOND, 3);

    BrewEvent brew = brew(UUID.randomUUID());

    assertThat(brew.results().get(0).isEmpty()).isFalse();
  }

  private BrewEvent brew(UUID owner) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, owner);
    List<ItemRef> results = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      results.add(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));
    }
    return bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0));
  }
}
