package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.engine.protection.ProtectionProbePort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Crafting, first ability: Remembered Stores fills recipe book clicks from opened containers. */
class RememberedStoresTest {
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id STICKS = Id.adapt("test_sticks");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillCrafting.class));
    bench.platform.recipes().serverRecipe(new EngineRecipeView(STICKS, RecipeView.Kind.SHAPED, List.of("P", "P"),
        Map.of('P', RecipeChoice.ofTypes(List.of(PLANKS))), List.of(), new FakeItem(STICK, 4)));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ProtectionProbePort.class);
    bench.close();
  }

  @Test
  void aMissingIngredientIsPulledFromARememberedChest() {
    learn(1);
    BlockRef chest = chest(5, 16);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "remembered_stores");
    open(chest);

    click(false);

    assertThat(bench.player.inventory().contains(PLANKS, 2)).isTrue();
    assertThat(chest.container().item(0).amount()).isEqualTo(14);
    assertThat(cues).hasSize(1);
  }

  @Test
  void aChestNeverOpenedIsLeftAlone() {
    learn(3);
    BlockRef chest = chest(5, 16);

    click(false);

    assertThat(bench.count(PLANKS)).isZero();
    assertThat(chest.container().item(0).amount()).isEqualTo(16);
  }

  @Test
  void aChestPastTheLevelsReachIsLeftAloneUntilTheReachGrows() {
    learn(1);
    BlockRef chest = chest(48, 16);
    open(chest);

    click(false);
    assertThat(bench.count(PLANKS)).isZero();

    bench.kit.learn("discovery", "crafting", AbilitySlot.FIRST, 2);
    click(false);
    assertThat(bench.count(PLANKS)).isEqualTo(2);
  }

  @Test
  void aChestTheClaimNoLongerLetsYouOpenIsSkipped() {
    learn(3);
    BlockRef chest = chest(5, 16);
    open(chest);
    AdaptPorts.install(ProtectionProbePort.class, new ProtectionProbePort() {
      @Override
      public boolean probeUse(PlayerRef actor, BlockRef target) {
        return false;
      }
    });

    click(false);

    assertThat(bench.count(PLANKS)).isZero();
    assertThat(chest.container().item(0).amount()).isEqualTo(16);
  }

  @Test
  void itemsAreMovedNeverCopied() {
    learn(3);
    BlockRef chest = chest(5, 16);
    open(chest);

    click(true);

    int pulled = bench.count(PLANKS);
    assertThat(pulled).isPositive();
    assertThat(pulled + chest.container().item(0).amount()).isEqualTo(16);
  }

  @Test
  void aFullInventoryLeavesTheChestAsItWas() {
    learn(3);
    BlockRef chest = chest(5, 16);
    open(chest);
    for (int slot = 0; slot < 36; slot++) {
      bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("dirt"), 64));
    }

    click(false);

    assertThat(chest.container().item(0).amount()).isEqualTo(16);
    assertThat(bench.count(PLANKS)).isZero();
  }

  @Test
  void shiftClickRefillsWaitASecondBetweenThem() {
    learn(3);
    BlockRef chest = chest(5, 64);
    chest.container().setItem(1, new FakeItem(PLANKS, 64));
    chest.container().setItem(2, new FakeItem(PLANKS, 64));
    open(chest);
    Clock clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);

    click(true);
    int first = stored(chest);
    clearInventory();
    click(true);
    int second = stored(chest);
    clock.millis += 1_000L;
    clearInventory();
    click(true);

    assertThat(first).isLessThan(192);
    assertThat(second).isEqualTo(first);
    assertThat(stored(chest)).isLessThan(second);
  }

  private static int stored(BlockRef chest) {
    int total = 0;
    for (int slot = 0; slot < chest.container().size(); slot++) {
      ItemRef item = chest.container().item(slot);
      if (item != null && !item.isEmpty()) {
        total += item.amount();
      }
    }
    return total;
  }

  @Test
  void theMemoryKeepsOnlyTheNewestContainersUpToTheLevelCap() {
    learn(1);
    RememberedStores stores = bench.handler("discovery", "crafting", AbilitySlot.FIRST, RememberedStores.class);
    BlockRef first = chest(3, 16);
    open(first);
    assertThat(positions(stores)).contains(first.pos());
    for (int index = 0; index < stores.remembered(1); index++) {
      BlockPos at = new BlockPos(4 + index % 8, SignatureBench.Y + 1 + index / 8, 3);
      bench.world.set(at, FakeBlockState.of("barrel"));
      open(bench.world.blockAt(at));
    }

    assertThat(positions(stores)).doesNotContain(first.pos()).isNotEmpty();
  }

  private List<BlockPos> positions(RememberedStores stores) {
    return stores.reachable(bench.player, 1).stream().map(BlockRef::pos).toList();
  }

  @Test
  void aPlayerWithoutTheAbilityPullsNothing() {
    bench.kit.mutate("discovery", "crafting");
    BlockRef chest = chest(5, 16);
    open(chest);

    click(false);

    assertThat(bench.count(PLANKS)).isZero();
  }

  private void learn(int level) {
    bench.ability("discovery", "crafting", AbilitySlot.FIRST, level);
  }

  private BlockRef chest(int x, int planks) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("chest"));
    BlockRef chest = bench.world.blockAt(x, SignatureBench.Y, 0);
    if (planks > 0) {
      chest.container().setItem(0, new FakeItem(PLANKS, planks));
    }
    return chest;
  }

  private void open(BlockRef block) {
    bench.adapt.post(new InventoryOpenEvent(bench.player, InventoryKind.CHEST, block.container(), block, null));
  }

  private void click(boolean makeAll) {
    bench.adapt.post(new PlayerRecipeBookClickEvent(bench.player, STICKS, makeAll));
  }

  private void clearInventory() {
    for (int slot = 0; slot < 36; slot++) {
      ItemRef item = bench.player.inventory().item(slot);
      if (item != null && !item.isEmpty()) {
        bench.player.inventory().clear(slot);
      }
    }
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
