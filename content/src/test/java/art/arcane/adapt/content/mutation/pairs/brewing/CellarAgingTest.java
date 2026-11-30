package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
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

/** Brewing leading Chronos, first ability: Cellar Aging lengthens potions left in your stand. */
class CellarAgingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillChronos.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aPotionLeftInTheStandGainsATenthPerStep() {
    bench.ability("brewing", "chronos", AbilitySlot.FIRST, 1);
    CellarAging aging = bench.handler("brewing", "chronos", AbilitySlot.FIRST, CellarAging.class);
    aging.getConfig().stepMillisByLevel = new long[]{0L, 0L, 0L};
    FakeBrewingStand stand = brew();

    aging.onTick();
    bench.advance(1);

    assertThat(Brews.effects(stand.bottle(0))).contains(EffectInstance.of(BrewTestKit.SPEED, 3960, 0));
  }

  @Test
  void theFirstLevelStopsAtAQuarter() {
    bench.ability("brewing", "chronos", AbilitySlot.FIRST, 1);
    CellarAging aging = bench.handler("brewing", "chronos", AbilitySlot.FIRST, CellarAging.class);
    aging.getConfig().stepMillisByLevel = new long[]{0L, 0L, 0L};
    FakeBrewingStand stand = brew();

    for (int round = 0; round < 6; round++) {
      aging.onTick();
      bench.advance(1);
    }

    assertThat(Brews.effects(stand.bottle(0))).contains(EffectInstance.of(BrewTestKit.SPEED, 4500, 0));
  }

  @Test
  void aStandThatBrewedForSomeoneElseDoesNotAge() {
    bench.ability("brewing", "chronos", AbilitySlot.FIRST, 3);
    CellarAging aging = bench.handler("brewing", "chronos", AbilitySlot.FIRST, CellarAging.class);
    aging.getConfig().stepMillisByLevel = new long[]{0L, 0L, 0L};
    BlockRef block = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    FakeBrewingStand stand = bench.world.brewingStand(block.pos());
    stand.setBottle(0, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));
    bench.adapt.post(new BrewEvent(block, FakeItem.of("sugar"), List.of(), new ArrayList<>(List.of(stand.bottle(0))), 10, 0));

    aging.onTick();
    bench.advance(1);

    assertThat(stand.bottle(0).potionContents().orElseThrow().customEffects()).isEmpty();
  }

  private FakeBrewingStand brew() {
    BlockRef block = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(block, bench.player.uuid());
    FakeBrewingStand stand = bench.world.brewingStand(block.pos());
    ItemRef potion = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"));
    bench.adapt.post(new BrewEvent(block, FakeItem.of("sugar"), List.of(), new ArrayList<>(List.of(potion)), 10, 0));
    stand.setBottle(0, potion);
    return stand;
  }
}
