package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Discovery, first ability: Charted Catch reels up charts to unvisited structures. */
class ChartedCatchTest {
  private static final Id JIGSAW = Id.minecraft("jigsaw");
  private static final Id MINESHAFT = Id.minecraft("mineshaft");
  private static final Id STRONGHOLD = Id.minecraft("stronghold");

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  private List<String> chartLore() {
    return sea.bench.world.items().stream()
        .filter((FakeItemEntity item) -> item.isValid() && item.item().type().equals(Id.minecraft("paper")))
        .findFirst().orElseThrow().item().lore();
  }

  @Test
  void aCatchWithoutAStructureNearbyBringsNoChart() {
    ChartedCatch ability = sea.ability(AbilitySlot.FIRST, 3, ChartedCatch.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("paper")).isZero();
  }

  @Test
  void anUnvisitedAncientCityNearbyIsCharted() {
    ChartedCatch ability = sea.ability(AbilitySlot.FIRST, 3, ChartedCatch.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    sea.bench.world.nearestStructure(JIGSAW, new Loc(sea.bench.world, 300D, -20D, -200D), Id.minecraft("ancient_city"));

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(chartLore()).containsExactly("Ancient City: 300, -200");
  }

  @Test
  void aVillageIsChartedByItsOwnName() {
    ChartedCatch ability = sea.ability(AbilitySlot.FIRST, 3, ChartedCatch.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    sea.bench.world.nearestStructure(JIGSAW, new Loc(sea.bench.world, 120D, 64D, 40D), Id.minecraft("village_plains"));

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(chartLore()).containsExactly("Village Plains: 120, 40");
  }

  @Test
  void aStructureTrailblazerRecordedGivesWayToTheNearestUnvisitedOne() {
    ChartedCatch ability = sea.ability(AbilitySlot.FIRST, 3, ChartedCatch.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    sea.bench.world.nearestStructure(JIGSAW, new Loc(sea.bench.world, 100D, 40D, 0D), Id.minecraft("village_plains"));
    sea.bench.world.nearestStructure(MINESHAFT, new Loc(sea.bench.world, 0D, 20D, 300D));
    sea.bench.world.nearestStructure(STRONGHOLD, new Loc(sea.bench.world, 0D, 20D, 900D));
    PlayerApi.profile(sea.bench.profile).addStat("discovery.trailblazer.structure." + Id.minecraft("village_plains"), 1);

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(chartLore()).containsExactly("Mineshaft: 0, 300");
  }

  @Test
  void withoutTheAbilityNoChartComes() {
    sea.mutateOnly();

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("paper")).isZero();
  }
}
