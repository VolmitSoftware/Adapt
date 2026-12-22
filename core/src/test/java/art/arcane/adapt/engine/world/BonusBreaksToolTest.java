package art.arcane.adapt.engine.world;

import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BonusBreaksToolTest {
  private static final Id FORTUNE = Id.minecraft("fortune");
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final Id DIAMOND = Id.minecraft("diamond");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakeWorld world;
  private FakePlayer player;
  private Probe probe;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Miner", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform);
    probe = new Probe(player);
    adapt.core().getRegistrar().register(probe);
    world.drops(Id.minecraft("diamond_ore"), List.of(new FakeItem(DIAMOND, 2)));
    player.inventory().setMainHand(FakeItem.of("stick"));
  }

  @AfterEach
  void stop() {
    adapt.core().getRegistrar().unregister(probe);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aHotbarFortunePickaxeIsTheToolOfTheBreakAndTheHandComesBack() {
    BlockRef ore = world.set(2, 64, 0, "diamond_ore").blockAt(2, 64, 0);
    FakeItem pickaxe = FakeItem.tool("diamond_pickaxe", 1561).enchant("fortune", 3);

    assertThat(BonusBreaks.breakBlockWith(player, ore, pickaxe, 0, BonusBreaks.Drops.WORLD)).isTrue();

    assertThat(probe.tools).hasSize(1);
    assertThat(probe.tools.getFirst().enchantmentLevel(FORTUNE)).isEqualTo(3);
    assertThat(player.inventory().mainHand().type()).isEqualTo(Id.minecraft("stick"));
    assertThat(ore.isAir()).isTrue();
    assertThat(dropped(DIAMOND)).isEqualTo(2);
  }

  @Test
  void aSilkTouchToolBreaksWithSilkTouch() {
    BlockRef ore = world.set(2, 64, 0, "diamond_ore").blockAt(2, 64, 0);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).enchant("silk_touch", 1);

    assertThat(BonusBreaks.breakBlockWith(player, ore, pickaxe, 0, BonusBreaks.Drops.WORLD)).isTrue();

    assertThat(probe.tools.getFirst().enchantmentLevel(SILK_TOUCH)).isEqualTo(1);
    assertThat(probe.tools.getFirst().enchantmentLevel(FORTUNE)).isZero();
  }

  @Test
  void durabilityStopsAtOneLeft() {
    BlockRef ore = world.set(2, 64, 0, "diamond_ore").blockAt(2, 64, 0);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).withDamage(246);

    assertThat(BonusBreaks.breakBlockWith(player, ore, pickaxe, 10, BonusBreaks.Drops.WORLD)).isTrue();

    assertThat(pickaxe.damage()).isEqualTo(249);
    assertThat(BonusBreaks.canCharge(pickaxe, 1)).isFalse();
  }

  @Test
  void aMainHandToolIsChargedInTheHand() {
    BlockRef ore = world.set(2, 64, 0, "diamond_ore").blockAt(2, 64, 0);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250);
    player.inventory().setMainHand(pickaxe);

    assertThat(BonusBreaks.breakBlockWith(player, ore, player.inventory().mainHand(), 3, BonusBreaks.Drops.WORLD))
        .isTrue();

    assertThat(player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_pickaxe"));
    assertThat(player.inventory().mainHand().damage()).isEqualTo(3);
  }

  @Test
  void aHeldToolKeepsItsStackAndPaysEveryBreakWhenTheCallerHoldsOneRefThroughout() {
    player.setInventory(new FakeInventory().copyingWrites());
    player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250));
    ItemRef held = player.inventory().mainHand();
    ItemRef tool = player.inventory().mainHand();

    for (int x = 2; x <= 5; x++) {
      BlockRef ore = world.set(x, 64, 0, "diamond_ore").blockAt(x, 64, 0);
      assertThat(BonusBreaks.breakBlockWith(player, ore, tool, 1, BonusBreaks.Drops.WORLD)).isTrue();
    }

    assertThat(player.inventory().mainHand()).isSameAs(held);
    assertThat(held.damage()).isEqualTo(4);
    assertThat(tool.damage()).isEqualTo(4);
    assertThat(probe.tools).extracting(ItemRef::damage).containsExactly(0, 1, 2, 3);
  }

  @Test
  void aPlaneOfBonusBreaksWearsTheHeldToolWithoutReplacingIt() {
    player.setInventory(new FakeInventory().copyingWrites());
    player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250));
    ItemRef held = player.inventory().mainHand();

    for (int x = 2; x <= 4; x++) {
      BlockRef stone = world.set(x, 64, 0, "stone").blockAt(x, 64, 0);
      assertThat(BonusBreaks.breakBlock(player, stone, 2)).isTrue();
    }

    assertThat(player.inventory().mainHand()).isSameAs(held);
    assertThat(held.damage()).isEqualTo(6);
  }

  @Test
  void aCopyOfTheHeldToolStaysInStepAndNeverSwapsIntoTheHand() {
    player.setInventory(new FakeInventory().copyingWrites());
    player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250));
    ItemRef held = player.inventory().mainHand();
    ItemRef tool = held.copy();

    for (int x = 2; x <= 4; x++) {
      BlockRef ore = world.set(x, 64, 0, "diamond_ore").blockAt(x, 64, 0);
      assertThat(BonusBreaks.breakBlockWith(player, ore, tool, 2, BonusBreaks.Drops.WORLD)).isTrue();
    }

    assertThat(player.inventory().mainHand()).isSameAs(held);
    assertThat(held.damage()).isEqualTo(6);
    assertThat(tool.damage()).isEqualTo(6);
  }

  @Test
  void collectDropsHandsBackReturnDropsInsteadOfDroppingThem() {
    BlockRef first = world.set(2, 64, 0, "diamond_ore").blockAt(2, 64, 0);
    BlockRef second = world.set(3, 64, 0, "diamond_ore").blockAt(3, 64, 0);
    FakeItem pickaxe = FakeItem.tool("diamond_pickaxe", 1561);

    List<ItemRef> drops = BonusBreaks.collectDrops(player, () -> {
      BonusBreaks.breakBlockWith(player, first, pickaxe, 0, BonusBreaks.Drops.RETURN);
      BonusBreaks.breakBlockWith(player, second, pickaxe, 0, BonusBreaks.Drops.RETURN);
    });

    assertThat(drops).extracting(ItemRef::type).containsExactly(DIAMOND, DIAMOND);
    assertThat(dropped(DIAMOND)).isZero();
  }

  @Test
  void inventoryDropsGoIntoTheInventory() {
    BlockRef ore = world.set(2, 64, 0, "diamond_ore").blockAt(2, 64, 0);

    assertThat(BonusBreaks.breakBlockWith(player, ore, FakeItem.tool("diamond_pickaxe", 1561), 0,
        BonusBreaks.Drops.INVENTORY)).isTrue();

    assertThat(player.inventory().contains(DIAMOND, 2)).isTrue();
    assertThat(dropped(DIAMOND)).isZero();
  }

  @Test
  void theBreakIsABonusBreakWhileItRuns() {
    BlockRef ore = world.set(2, 64, 0, "diamond_ore").blockAt(2, 64, 0);

    BonusBreaks.breakBlockWith(player, ore, FakeItem.tool("diamond_pickaxe", 1561), 0, BonusBreaks.Drops.WORLD);

    assertThat(probe.active).containsExactly(true);
    assertThat(BonusBreaks.isActive(player)).isFalse();
  }

  private int dropped(Id type) {
    int amount = 0;
    for (ItemEntityRef item : world.items()) {
      if (item.isValid() && item.item().type().equals(type)) {
        amount += item.item().amount();
      }
    }
    return amount;
  }

  public static final class Probe {
    private final FakePlayer player;
    private final List<ItemRef> tools = new ArrayList<>();
    private final List<Boolean> active = new ArrayList<>();

    Probe(FakePlayer player) {
      this.player = player;
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockBreakEvent e) {
      tools.add(player.inventory().mainHand().copy());
      active.add(BonusBreaks.isActive(player));
    }
  }
}
