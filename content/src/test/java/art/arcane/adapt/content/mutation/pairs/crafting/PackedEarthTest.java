package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTunneler;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Excavation, third ability: natural earth dug in crafted armor builds a layer of absorption. */
class PackedEarthTest {
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final List<String> PIECES = List.of("iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillExcavation.class, "excavation");
    craft.bench.player.holding(FakeItem.tool("iron_shovel", 250));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  private PackedEarth learn(int level) {
    return craft.ability(AbilitySlot.THIRD, level, PackedEarth.class);
  }

  private void wear(int marked) {
    for (int i = 0; i < ARMOR.size(); i++) {
      FakeItem piece = FakeItem.tool(PIECES.get(i), 165);
      if (i < marked) {
        Forging.stamp(piece, craft.bench.player);
      }
      craft.bench.player.setEquipment(ARMOR.get(i), piece);
    }
  }

  private void dig(int blocks, boolean placed) {
    PlacedBlocks marks = placed ? PlacedBlocks.install() : null;
    try {
      for (int i = 0; i < blocks; i++) {
        BlockRef block = craft.bench.world.set(0, 61, 3, "dirt").blockAt(0, 61, 3);
        if (placed) {
          XpProvenance.recordPlacement(block, craft.bench.player);
        }
        craft.bench.platform.protection().attemptBreak(craft.bench.player, block);
        craft.bench.advance(1);
      }
    } finally {
      if (marks != null) {
        marks.uninstall();
      }
    }
  }

  private double absorption() {
    return craft.bench.player.absorption();
  }

  @Test
  void fourNaturalDirtBlocksAddOnePoint() {
    learn(1);
    wear(2);

    dig(3, false);
    assertThat(absorption()).isZero();
    dig(1, false);

    assertThat(absorption()).isEqualTo(1D);
  }

  @Test
  void placedDirtAddsNothing() {
    learn(1);
    wear(2);

    dig(8, true);

    assertThat(absorption()).isZero();
  }

  @Test
  void landshapersFaceBlocksCount() {
    learn(1);
    craft.learn("excavation", "excavation/tunneler", 1, ExcavationTunneler.class);
    wear(2);
    for (int x = -1; x <= 1; x++) {
      for (int y = 60; y <= 62; y++) {
        craft.bench.world.set(x, y, 3, "dirt");
      }
    }

    craft.bench.platform.protection().attemptBreak(craft.bench.player, craft.bench.world.blockAt(0, 61, 3));
    craft.bench.advance(10);

    assertThat(craft.bench.world.blockAt(1, 61, 3).isAir()).as("the face carved").isTrue();
    assertThat(absorption()).as("the swing and its face blocks").isGreaterThanOrEqualTo(1D);
  }

  @Test
  void theLayerStopsAtTheLevelCap() {
    learn(1);
    wear(4);

    dig(40, false);

    assertThat(absorption()).isEqualTo(8D);
  }

  @Test
  void theTopLevelHoldsSixteen() {
    learn(3);
    wear(4);

    dig(40, false);

    assertThat(absorption()).isEqualTo(16D);
  }

  @Test
  void fewerThanTwoMarkedPiecesBuildsNothingAndClearsTheLayer() {
    learn(1);
    wear(1);
    dig(8, false);
    assertThat(absorption()).isZero();

    wear(2);
    dig(8, false);
    assertThat(absorption()).isEqualTo(2D);
    wear(1);
    craft.bench.advance(40);

    assertThat(absorption()).isZero();
  }

  @Test
  void theLayerDoesNotDrainOverTime() {
    learn(1);
    wear(2);
    dig(8, false);

    craft.bench.advance(6000);

    assertThat(absorption()).isEqualTo(2D);
  }

  @Test
  void fourMarkedPiecesDoubleTheRate() {
    learn(1);
    wear(4);

    dig(4, false);

    assertThat(absorption()).isEqualTo(2D);
  }

  @Test
  void stoneAndDigsWithoutAShovelCountForNothing() {
    learn(1);
    wear(4);
    craft.bench.player.holding(FakeItem.of("stick"));
    dig(8, false);
    craft.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    for (int i = 0; i < 8; i++) {
      craft.bench.platform.protection().attemptBreak(craft.bench.player,
          craft.bench.world.set(0, 61, 3, "stone").blockAt(0, 61, 3));
    }

    assertThat(absorption()).isZero();
  }
}
