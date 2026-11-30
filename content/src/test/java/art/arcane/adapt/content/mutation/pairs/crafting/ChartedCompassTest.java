package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Discovery, first ability: Charted Compass points a new compass at a sensed structure. */
class ChartedCompassTest {
  private static final Id COMPASS = Id.minecraft("compass");

  @TempDir
  Path data;

  private CraftingBench craft;
  private Loc village;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillDiscovery.class, "discovery");
    village = new Loc(craft.bench.world, 300D, 64D, 300D);
    craft.bench.world.nearestStructure(DiscoveryStructures.SENSED.getFirst(), village);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aCraftedCompassPointsAtTheNearestStructure() {
    craft.ability(AbilitySlot.FIRST, 1, ChartedCompass.class);
    craft.learn("discovery", "discovery/sixth_sense", 1, DiscoverySixthSense.class);

    craft.craft(CraftingBench.item("compass"), COMPASS);

    assertThat(craft.bench.player.compassTarget()).isEqualTo(village);
  }

  @Test
  void withoutSixthSenseTheCompassIsPlain() {
    craft.ability(AbilitySlot.FIRST, 3, ChartedCompass.class);

    craft.craft(CraftingBench.item("compass"), COMPASS);

    assertThat(craft.bench.player.compassTarget()).isNotEqualTo(village);
  }

  @Test
  void otherCraftsLeaveTheCompassAlone() {
    craft.ability(AbilitySlot.FIRST, 3, ChartedCompass.class);
    craft.learn("discovery", "discovery/sixth_sense", 1, DiscoverySixthSense.class);

    craft.craft(CraftingBench.item("clock"), Id.minecraft("clock"));

    assertThat(craft.bench.player.compassTarget()).isNotEqualTo(village);
  }
}
