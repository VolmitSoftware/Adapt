package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantRolls;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Architect leading Enchanting, first ability: a table in a library you built enchants at full power, with extras. */
class GrandLibraryTest {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id FORTUNE = Id.minecraft("fortune");
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final Id MENDING = Id.minecraft("mending");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private OwnedWorld owned;
  private BlockRef table;
  private final List<int[]> rolled = new ArrayList<>();

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "enchanting", SkillEnchanting.class);
    owned = new OwnedWorld();
  }

  @AfterEach
  void stop() {
    owned.close();
    rig.close();
  }

  /**
   * A closed 3 by 2 by 3 room: its 24 side wall cells that touch the inside are bookshelves, the corners, floor and
   * ceiling are stone, all placed by {@code builder}; the enchanting table stands in the middle of the floor.
   */
  private void library(PlayerRef builder) {
    for (int x = 9; x <= 13; x++) {
      for (int y = Y - 1; y <= Y + 2; y++) {
        for (int z = 9; z <= 13; z++) {
          boolean inside = x >= 10 && x <= 12 && y >= Y && y <= Y + 1 && z >= 10 && z <= 12;
          if (inside) {
            continue;
          }
          boolean side = y >= Y && y <= Y + 1 && (x == 9 || x == 13) != (z == 9 || z == 13);
          owned.own(rig.block(x, y, z, side ? "bookshelf" : "stone"), builder);
        }
      }
    }
    table = rig.block(11, Y, 11, "enchanting_table");
    owned.own(table, builder);
  }

  private int offerCost() {
    List<EnchantOffer> offers = new ArrayList<>(List.of(new EnchantOffer(EFFICIENCY, 1, 5)));
    rig.bench.adapt.post(new PrepareItemEnchantEvent(rig.bench.player, table, FakeItem.of("diamond_pickaxe"), 0, offers));
    return offers.getFirst().cost();
  }

  private EnchantItemEvent enchant() {
    return rig.bench.adapt.post(new EnchantItemEvent(rig.bench.player, table, FakeItem.tool("diamond_pickaxe", 1561), 0,
        new HashMap<>(Map.of(EFFICIENCY, 4)), 30));
  }

  private MockedStatic<EnchantRolls> fixedRolls() {
    MockedStatic<EnchantRolls> rolls = mockStatic(EnchantRolls.class, CALLS_REAL_METHODS);
    rolls.when(() -> EnchantRolls.compatibleExtra(any(), anyMap(), anyInt(), anyInt(), anyInt())).thenAnswer(call -> {
      int count = call.getArgument(2);
      rolled.add(new int[]{count, call.getArgument(3), call.getArgument(4)});
      Map<Id, Integer> extra = new HashMap<>();
      if (count >= 1) {
        extra.put(UNBREAKING, 3);
      }
      if (count >= 2) {
        extra.put(FORTUNE, 2);
      }
      return extra;
    });
    return rolls;
  }

  @Test
  void aTableInYourLibraryEnchantsAtFullPower() {
    rig.learn(AbilitySlot.FIRST, 1, GrandLibrary.class);
    library(rig.bench.player);

    assertThat(offerCost()).isEqualTo(20);
  }

  @Test
  void everyEnchantGainsExtrasByLevelRolledAtPowerThirty() {
    GrandLibrary grand = rig.learn(AbilitySlot.FIRST, 1, GrandLibrary.class);
    library(rig.bench.player);
    try (MockedStatic<EnchantRolls> ignored = fixedRolls()) {
      EnchantItemEvent first = enchant();
      assertThat(first.enchantsToAdd()).containsEntry(EFFICIENCY, 4).containsEntry(UNBREAKING, 3).hasSize(2);
      assertThat(rolled.getLast()).containsExactly(1, 30, 1);

      grand.getConfig().shelvesByLevel = new int[]{24, 24, 24};
      rig.bench.kit.learn("architect", "enchanting", AbilitySlot.FIRST, 3);
      rig.bench.advance(2);
      EnchantItemEvent third = enchant();
      assertThat(third.enchantsToAdd()).containsKeys(EFFICIENCY, UNBREAKING, FORTUNE).hasSize(3);
      assertThat(rolled.getLast()).containsExactly(2, 30, 2);
    }
    assertThat(rig.bench.profile.getData().getStat("architect.grand-library.extra-enchantments")).isEqualTo(3D);
  }

  @Test
  void extrasNeverConflictWithTheResultOrPassTheirMaximum() throws Exception {
    rig.learn(AbilitySlot.FIRST, 3, GrandLibrary.class).getConfig().shelvesByLevel = new int[]{24, 24, 24};
    library(rig.bench.player);
    rig.bench.platform.items().conflicting(FORTUNE, SILK_TOUCH);
    Method pick = EnchantRolls.class.getDeclaredMethod("pick", ItemRef.class, Map.class, int.class, int.class, List.class);
    pick.setAccessible(true);
    EnchantItemEvent e;
    try (MockedStatic<EnchantRolls> rolls = mockStatic(EnchantRolls.class, CALLS_REAL_METHODS)) {
      rolls.when(() -> EnchantRolls.compatibleExtra(any(), anyMap(), anyInt(), anyInt(), anyInt())).thenAnswer(call ->
          pick.invoke(null, call.getArgument(0), call.getArgument(1), call.getArgument(2), call.getArgument(4),
              List.of(Map.of(EFFICIENCY, 5), Map.of(SILK_TOUCH, 1), Map.of(UNBREAKING, 9), Map.of(MENDING, 1))));
      e = rig.bench.adapt.post(new EnchantItemEvent(rig.bench.player, table, FakeItem.tool("diamond_pickaxe", 1561), 0,
          new HashMap<>(Map.of(EFFICIENCY, 4, FORTUNE, 2)), 30));
    }

    assertThat(e.enchantsToAdd()).containsEntry(EFFICIENCY, 4).containsEntry(FORTUNE, 2).doesNotContainKey(SILK_TOUCH)
        .containsEntry(UNBREAKING, 5).containsEntry(MENDING, 2).hasSize(4);
  }

  @Test
  void theLevelCostIsLeftAsTheTableSetIt() {
    rig.learn(AbilitySlot.FIRST, 1, GrandLibrary.class);
    library(rig.bench.player);
    try (MockedStatic<EnchantRolls> ignored = fixedRolls()) {
      EnchantItemEvent e = enchant();
      assertThat(e.enchantsToAdd()).containsKey(UNBREAKING);
      assertThat(e.expLevelCost()).isEqualTo(30);
    }
  }

  @Test
  void shelvesAnotherPlayerPlacedDoNotCount() {
    rig.learn(AbilitySlot.FIRST, 1, GrandLibrary.class);
    FakePlayer stranger = rig.bench.platform.player("Stranger", 30.5D, Y, 30.5D);
    library(stranger);

    assertThat(offerCost()).isEqualTo(5);
    try (MockedStatic<EnchantRolls> ignored = fixedRolls()) {
      assertThat(enchant().enchantsToAdd()).containsOnlyKeys(EFFICIENCY);
    }
  }

  @Test
  void tooFewShelvesForTheLevelDoNothing() {
    rig.learn(AbilitySlot.FIRST, 2, GrandLibrary.class);
    library(rig.bench.player);

    assertThat(offerCost()).isEqualTo(5);
  }

  @Test
  void breakingAShelfInTheRoomDropsTheCachedRoom() {
    GrandLibrary grand = rig.learn(AbilitySlot.FIRST, 1, GrandLibrary.class);
    library(rig.bench.player);
    assertThat(offerCost()).isEqualTo(20);

    owned.own(rig.block(10, Y - 1, 10, "bookshelf"), rig.bench.player);
    BlockRef broken = rig.block(9, Y, 11, "stone");
    owned.own(broken, rig.bench.player);
    assertThat(offerCost()).as("the cached room still lists the old shelf cells").isEqualTo(5);
    rig.bench.breakBlock(broken);
    owned.own(rig.block(9, Y, 11, "stone"), rig.bench.player);

    assertThat(grand.shelves(rig.bench.player, table)).isEqualTo(24);
    assertThat(offerCost()).as("the room is read again and counts the new shelf").isEqualTo(20);
  }
}
