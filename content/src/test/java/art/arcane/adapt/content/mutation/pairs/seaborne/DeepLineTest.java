package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.PlacementStore;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Pickaxe, first ability: Deep Line pulls ores from natural cave water. */
class DeepLineTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void everyNaturalDeepCatchPaysAtTopRankWithDefaultSettings() {
    sea.ability(AbilitySlot.FIRST, 3, DeepLine.class);
    sea.bench.world.set(new BlockPos(3, 30, 0), FakeBlockState.of("water"));
    int before = sea.bench.world.items().size();
    sea.catchFish("cod", 3.5D, 30.2D, 0.5D);
    assertThat(sea.bench.world.items()).hasSize(before + 2);
  }

  @Test
  void aDeepCatchCanBringUpOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 1, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    int before = sea.bench.world.items().size();

    sea.catchFish("cod", 3D, -10D, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 2);
  }

  @Test
  void aShallowCatchBringsNoOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 3, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    int before = sea.bench.world.items().size();

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }

  @Test
  void aCatchFromCaveWaterAtY30CanBringUpOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 1, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    sea.bench.world.set(new BlockPos(3, 30, 0), FakeBlockState.of("water"));
    int before = sea.bench.world.items().size();

    sea.catchFish("cod", 3.5D, 30.2D, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 2);
  }

  @Test
  void aCatchAtY50BringsNoOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 3, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    sea.bench.world.set(new BlockPos(3, 50, 0), FakeBlockState.of("water"));
    int before = sea.bench.world.items().size();

    sea.catchFish("cod", 3.5D, 50.2D, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }

  @Test
  void aCatchFromBucketPouredWaterBringsNoOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 3, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    try (PlacementStore placements = new PlacementStore()) {
      BlockPos source = new BlockPos(3, 30, 0);
      sea.bench.world.set(source, FakeBlockState.of("water"));
      XpProvenance.recordPlacement(sea.bench.world.blockAt(source), null);
      int before = sea.bench.world.items().size();

      sea.catchFish("cod", 3.5D, 31.1D, 0.5D);

      assertThat(sea.bench.world.items()).hasSize(before + 1);
    }
  }

  @Test
  void aCatchFromASourceFormedBetweenTwoPouredBucketsBringsNoOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 3, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    try (PlacementStore placements = new PlacementStore()) {
      for (int x = 2; x <= 4; x++) {
        sea.bench.world.set(new BlockPos(x, 30, 0), FakeBlockState.of("water"));
      }
      XpProvenance.recordPlacement(sea.bench.world.blockAt(new BlockPos(2, 30, 0)), null);
      XpProvenance.recordPlacement(sea.bench.world.blockAt(new BlockPos(4, 30, 0)), null);
      int before = sea.bench.world.items().size();

      sea.catchFish("cod", 3.5D, 30.2D, 0.5D);

      assertThat(sea.bench.world.items()).hasSize(before + 1);
    }
  }

  @Test
  void aCatchFromWaterThatFlowedFromAPouredBucketBringsNoOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 3, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    try (PlacementStore placements = new PlacementStore()) {
      for (int x = -4; x <= 3; x++) {
        sea.bench.world.set(new BlockPos(x, 30, 0), FakeBlockState.of("water"));
      }
      XpProvenance.recordPlacement(sea.bench.world.blockAt(new BlockPos(-4, 30, 0)), null);
      int before = sea.bench.world.items().size();

      sea.catchFish("cod", 3.5D, 30.2D, 0.5D);

      assertThat(sea.bench.world.items()).hasSize(before + 1);
    }
  }

  @Test
  void motherlodesAutosmeltTurnsRawOreIntoIngots() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 3, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    sea.bench.upgrade("pickaxe", Motherlode.class, 1);
    sea.bench.world.set(new BlockPos(3, 30, 0), FakeBlockState.of("water"));

    for (int i = 0; i < 40; i++) {
      sea.catchFish("cod", 3.5D, 30.2D, 0.5D);
    }

    assertThat(sea.dropped("raw_iron") + sea.dropped("raw_gold") + sea.dropped("raw_copper")).isZero();
    assertThat(sea.dropped("iron_ingot") + sea.dropped("gold_ingot") + sea.dropped("copper_ingot")).isPositive();
  }
}
