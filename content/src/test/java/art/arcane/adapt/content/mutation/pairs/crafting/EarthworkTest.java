package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Excavation, second ability: sneak and swap hands with a shovel to raise a rampart of packed earth. */
class EarthworkTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id MUD = Id.minecraft("mud");
  private static final Id IRON_INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillExcavation.class, "excavation");
    for (int x = -6; x <= 6; x++) {
      for (int z = -2; z <= 4; z++) {
        craft.bench.world.set(x, 60, z, "grass_block");
      }
    }
    craft.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    craft.bench.player.inventory().setItem(9, new FakeItem(DIRT, 64));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  private Earthwork learn(int level) {
    return craft.ability(AbilitySlot.SECOND, level, Earthwork.class);
  }

  private PlayerSwapHandItemsEvent swap() {
    craft.bench.player.setSneaking(true);
    PlayerSwapHandItemsEvent swap = craft.bench.adapt.post(new PlayerSwapHandItemsEvent(craft.bench.player,
        craft.bench.player.inventory().mainHand(), craft.bench.player.inventory().offHand()));
    craft.bench.advance(20);
    return swap;
  }

  /** The rampart's cells, two blocks ahead of the player at (0, 61, 0) facing +z. */
  private List<BlockRef> wall(int width) {
    List<BlockRef> cells = new ArrayList<>();
    for (int x = -width / 2; x <= width / 2; x++) {
      for (int y = 61; y <= 63; y++) {
        cells.add(craft.bench.world.blockAt(x, y, 2));
      }
    }
    return cells;
  }

  private int raised(List<BlockRef> cells) {
    return craft.bench.placed(Id.minecraft("coarse_dirt"), cells) + craft.bench.placed(Id.minecraft("packed_mud"), cells);
  }

  @Test
  void atLevelOneARampartFiveWideAndThreeHighRisesFromCarriedDirt() {
    learn(1);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(raised(wall(5))).isEqualTo(15);
    assertThat(craft.bench.world.blockAt(3, 61, 2).isAir()).isTrue();
    assertThat(craft.bench.count(DIRT)).as("one dirt per block").isEqualTo(64 - 15);
  }

  @Test
  void theTopLevelRaisesItNineWide() {
    learn(3);

    swap();

    assertThat(raised(wall(9))).isEqualTo(27);
  }

  @Test
  void mudIsLaidAsPackedMudOnceTheDirtRunsOut() {
    learn(1);
    craft.bench.player.inventory().setItem(9, new FakeItem(DIRT, 10));
    craft.bench.player.inventory().setItem(10, new FakeItem(MUD, 3));

    swap();

    assertThat(craft.bench.placed(Id.minecraft("coarse_dirt"), wall(5))).isEqualTo(10);
    assertThat(craft.bench.placed(Id.minecraft("packed_mud"), wall(5))).isEqualTo(3);
    assertThat(craft.bench.count(DIRT) + craft.bench.count(MUD)).isZero();
  }

  @Test
  void aColumnAnotherPlayerStandsInIsSkipped() {
    learn(1);
    craft.bench.world.add(new FakePlayer("Friend", new Loc(craft.bench.world, 1.5D, 61D, 2.5D)));

    swap();

    assertThat(raised(List.of(craft.bench.world.blockAt(1, 61, 2), craft.bench.world.blockAt(1, 62, 2),
        craft.bench.world.blockAt(1, 63, 2)))).isZero();
    assertThat(raised(wall(5))).isEqualTo(12);
  }

  @Test
  void aClaimThatRefusesBuildingSpendsNothingAndStartsNoCooldown() {
    Earthwork ability = learn(1);
    craft.bench.platform.protection().deny(true);

    swap();

    assertThat(raised(wall(5))).isZero();
    assertThat(craft.bench.count(DIRT)).isEqualTo(64);
    assertThat(craft.bench.ready(ability)).isTrue();
  }

  @Test
  void theRampartIsRecordedAsPlacedSoDiggingItPaysNoXp() {
    learn(1);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      swap();

      assertThat(XpProvenance.wasPlaced(craft.bench.world.blockAt(0, 61, 2))).isTrue();
    } finally {
      marks.uninstall();
    }
  }

  @Test
  void theCooldownHoldsTheNextRampartBack() {
    Earthwork ability = learn(1);
    swap();
    for (BlockRef cell : wall(5)) {
      cell.setType(Id.minecraft("air"), false);
    }

    swap();

    assertThat(craft.bench.ready(ability)).isFalse();
    assertThat(raised(wall(5))).isZero();
  }

  @Test
  void withoutAShovelTheGestureStaysUnmakers() {
    learn(1);
    craft.learn("crafting", "crafting/upgrade/unmaker", 1, Unmaker.class);
    craft.bench.player.inventory().setItem(3, new FakeItem(IRON_INGOT, 64));
    craft.bench.player.holding(FakeItem.of("stick"));

    PlayerSwapHandItemsEvent compacted = swap();

    assertThat(compacted.isCancelled()).as("Unmaker took the gesture").isTrue();
    assertThat(craft.bench.count(IRON_INGOT)).isLessThan(64);
    assertThat(raised(wall(5))).isZero();
  }

  @Test
  void withAShovelTheRampartTakesTheGestureFromUnmaker() {
    learn(1);
    craft.learn("crafting", "crafting/upgrade/unmaker", 1, Unmaker.class);
    craft.bench.player.inventory().setItem(3, new FakeItem(IRON_INGOT, 64));

    swap();

    assertThat(craft.bench.count(IRON_INGOT)).isEqualTo(64);
    assertThat(raised(wall(5))).isEqualTo(15);
  }
}
