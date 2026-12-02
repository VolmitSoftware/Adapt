package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.viewer.MenuPort;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/** An open backpack window is the only copy of its contents until it closes, on every path that ends it. */
class CraftingBackpacksRuntimeTest {
  private static final Id DIAMOND = Id.minecraft("diamond");
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private final Menus menus = new Menus();
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Packer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class, SkillArchitect.class));
    AdaptPlayer profile = adapt.join(player);
    profile.getData().getSkillLine("crafting").setAdaptation(backpacks(), 1);
    player.onCloseInventory(menus::close);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MenuPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aDoubleClickInYourOwnRowsCannotGatherTheBundleViewsShownStacks() {
    player.holding(backpack(BackpackItem.Mode.BUNDLE, new FakeItem(DIAMOND, 64)));
    player.inventory().setItem(3, new FakeItem(DIAMOND, 1));
    open();
    int viewSize = menus.view.size();

    InventoryClickEvent collect = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.PLAYER, 3,
        viewSize + 30, SlotKind.CONTAINER, ClickKind.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR, -1,
        new FakeItem(DIAMOND, 1), FakeItem.empty()));

    assertThat(collect.isCancelled()).isTrue();
  }

  @Test
  void aSupplyLinePullLeavesAnOpenBackpackAlone() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(STONE, 64)));
    open();
    ArchitectSupplyLine supply = (ArchitectSupplyLine) AdaptApi.content().adaptation(ArchitectSupplyLine.ID).orElseThrow();

    ItemRef pulled = supply.pullFromContainers(player, new FakeItem(STONE, 1));

    assertThat(pulled).isNull();
    assertThat(supply.carried(player, new FakeItem(STONE, 1))).isZero();
    player.closeInventory();
    assertThat(stored(player.inventory().mainHand(), STONE)).isEqualTo(64);
    assertThat(supply.pullFromContainers(player, new FakeItem(STONE, 1))).isNotNull();
    assertThat(stored(player.inventory().mainHand(), STONE)).isZero();
  }

  @Test
  void dyingWithAnOpenBackpackMenuWritesTheWindowIntoTheDroppedBackpack() {
    Port port = new Port();
    AdaptPorts.install(MenuPort.class, port);
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    assertThat(port.contents).isNotNull();
    port.contents.set(0, FakeItem.empty());
    port.contents.set(1, new FakeItem(IRON, 32));
    ItemRef dropped = player.inventory().mainHand();
    player.inventory().clear(player.inventory().heldSlot());
    List<ItemRef> drops = new ArrayList<>(List.of(dropped, new FakeItem(DIAMOND, 64)));

    die(drops);

    assertThat(stored(dropped, IRON)).isEqualTo(32);
    assertThat(stored(dropped, DIAMOND)).isZero();
    assertThat(carriedLoose(IRON)).isZero();
  }

  @Test
  void dyingWithAnOpenBackpackWindowWritesItIntoTheDroppedBackpack() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    menus.view.inventory().clear(0);
    menus.view.inventory().setItem(1, new FakeItem(IRON, 32));
    ItemRef dropped = player.inventory().mainHand();
    player.inventory().clear(player.inventory().heldSlot());
    List<ItemRef> drops = new ArrayList<>(List.of(dropped, new FakeItem(DIAMOND, 64)));

    die(drops);

    assertThat(stored(dropped, IRON)).isEqualTo(32);
    assertThat(stored(dropped, DIAMOND)).isZero();
    assertThat(carriedLoose(IRON)).isZero();
  }

  @Test
  void stacksOverTheCeilingInASlotWindowComeBackOnce() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    backpacks().getConfig().maxStoredBytes = 1;

    clickView(0);
    clickView(0);
    player.closeInventory();

    assertThat(carriedLoose(DIAMOND)).isEqualTo(64);
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isZero();
  }

  @Test
  void stacksOverTheCeilingInABundleWindowComeBackOnce() {
    ItemRef pack = BackpackItem.create(BackpackItem.Data.of("pack", BackpackItem.Mode.BUNDLE, 9, 96));
    BackpackItem.writeContents(pack, new ItemRef[]{new FakeItem(DIAMOND, 64), new FakeItem(IRON, 32)});
    player.holding(pack);
    open();
    backpacks().getConfig().maxStoredBytes = 1;

    clickView(0);
    clickView(0);
    player.closeInventory();

    assertThat(carriedLoose(DIAMOND)).isEqualTo(64);
    assertThat(carriedLoose(IRON)).isEqualTo(32);
    assertThat(stored(player.inventory().mainHand(), IRON)).isZero();
  }

  private void clickView(int slot) {
    ItemRef current = menus.view.inventory().item(slot);
    adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, slot, slot, SlotKind.CONTAINER,
        ClickKind.LEFT, InventoryAction.NOTHING, -1, current == null ? FakeItem.empty() : current, FakeItem.empty()));
    adapt.platform().scheduler().advance(2);
  }

  private void die(List<ItemRef> drops) {
    PlayerDeathEvent death = adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.CUSTOM, drops, 0,
        false, false, 0, 0, 0));
    drops.clear();
    drops.addAll(death.drops());
  }

  private void open() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private int carriedLoose(Id type) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && type.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  private static int stored(ItemRef backpack, Id type) {
    int count = 0;
    for (ItemRef item : BackpackItem.readContents(backpack)) {
      if (item != null && !item.isEmpty() && type.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  private static CraftingBackpacks backpacks() {
    return (CraftingBackpacks) AdaptApi.content().adaptation(CraftingBackpacks.ID).orElseThrow();
  }

  private static ItemRef backpack(BackpackItem.Mode mode, ItemRef stored) {
    ItemRef stack = BackpackItem.create(BackpackItem.Data.of("pack", mode, 9, stored.amount()));
    BackpackItem.writeContents(stack, new ItemRef[]{stored});
    return stack;
  }

  /** The modded registered menu: the window holds copies, and the close hands them back. */
  private final class Port implements MenuPort {
    private List<ItemRef> contents;
    private Consumer<List<ItemRef>> onClose;

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean open(PlayerRef viewer, Id menu, String title, List<ItemRef> opened, Consumer<List<ItemRef>> closed) {
      contents = new ArrayList<>();
      for (ItemRef item : opened) {
        contents.add(item == null ? FakeItem.empty() : item.copy());
      }
      onClose = closed;
      menus.port = this;
      return true;
    }

    private void close() {
      Consumer<List<ItemRef>> closing = onClose;
      onClose = null;
      if (closing != null) {
        closing.accept(contents);
      }
    }
  }

  private static final class Menus implements HostMenus {
    private View view;
    private Port port;

    void close() {
      if (port != null) {
        Port closing = port;
        port = null;
        closing.close();
      }
      View closing = view;
      view = null;
      if (closing != null) {
        closing.onClose().accept(closing);
      }
    }

    @Override
    public MenuSession open(PlayerRef viewer, ChestMenu menu) {
      return null;
    }

    @Override
    public MenuSession current(PlayerRef viewer) {
      return null;
    }

    @Override
    public void closeAll() {
      view = null;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
      view = new View(viewer, new FakeContainer(size), onClose);
      return view;
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return view;
    }
  }

  private record View(PlayerRef viewer, InventoryRef inventory, Consumer<StorageView> onClose) implements StorageView {
    @Override
    public int size() {
      return inventory.size();
    }

    @Override
    public boolean isOpen() {
      return true;
    }

    @Override
    public void close() {
    }
  }
}
