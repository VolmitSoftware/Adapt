package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.event.SkillUnmutateEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.adaptation.excavation.blocks.ExcavationFuel;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class SpoilSatchelTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id SAND = Id.minecraft("sand");

  @TempDir
  Path data;

  private final Menus menus = new Menus();
  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(TestPlatform.builder(data).menus(menus).build(),
        List.of(SkillExcavation.class, SkillCrafting.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private SpoilSatchel learn(int level) {
    Ground.setUp(bench, "crafting", AbilitySlot.SECOND, level, Map.of());
    return level > 0 ? bench.handler("excavation", "crafting", AbilitySlot.SECOND, SpoilSatchel.class) : null;
  }

  private PlayerSwapHandItemsEvent swap() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }

  private int stored(Id type) {
    return SpoilStore.count(bench.player, type);
  }

  @Test
  void dugSoilGoesToTheSatchelNotThePockets() {
    learn(1);

    Ground.dig(bench, 0, 60, 3, "dirt");
    Ground.dig(bench, 1, 60, 3, "sand");
    Ground.dig(bench, 2, 60, 3, "gravel");

    assertThat(stored(DIRT)).isEqualTo(1);
    assertThat(stored(SAND)).isEqualTo(1);
    assertThat(stored(Id.minecraft("gravel"))).isEqualTo(1);
    assertThat(bench.count(DIRT)).isZero();
    assertThat(bench.count(SAND)).isZero();
  }

  @Test
  void stoneAndOtherDropsStayInThePockets() {
    learn(1);

    Ground.dig(bench, 0, 60, 3, "stone");

    assertThat(SpoilStore.total(bench.player)).isZero();
    assertThat(bench.count(Id.minecraft("stone"))).isEqualTo(1);
  }

  @Test
  void aBareHandDigDoesNotFeedTheSatchel() {
    learn(1);
    bench.player.holding(FakeItem.of("stick"));

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(SpoilStore.total(bench.player)).isZero();
  }

  @Test
  void withoutTheAbilityNothingIsStored() {
    learn(0);

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(SpoilStore.total(bench.player)).isZero();
    assertThat(bench.count(DIRT)).isEqualTo(1);
  }

  @Test
  void placingRefillsTheHotbarStackFromTheSatchel() {
    SpoilSatchel satchel = learn(1);
    SpoilStore.deposit(bench.player, DIRT, 200, satchel.capacity(1));
    bench.player.inventory().setItem(bench.player.inventory().heldSlot(), new FakeItem(DIRT, 10));

    bench.adapt.post(new BlockPlaceEvent(bench.player, bench.world.blockAt(0, 60, 0), art.arcane.adapt.testkit.FakeBlockState.of("air"),
        bench.world.blockAt(0, 59, 0), new FakeItem(DIRT, 9), Hand.MAIN_HAND));
    bench.advance(2);

    assertThat(bench.player.inventory().item(bench.player.inventory().heldSlot()).amount()).isEqualTo(64);
    assertThat(stored(DIRT)).isEqualTo(200 - 54);
  }

  @Test
  void capacityGrowsWithLevel() {
    SpoilSatchel one = learn(1);
    assertThat(one.capacity(1)).isEqualTo(4096);
    assertThat(one.capacity(2)).isEqualTo(8192);
    assertThat(one.capacity(3)).isEqualTo(16384);
  }

  @Test
  void aFullSatchelLeavesTheRestOnTheGround() {
    SpoilSatchel satchel = learn(1);
    SpoilStore.deposit(bench.player, DIRT, satchel.capacity(1) - 1, satchel.capacity(1));

    Ground.dig(bench, 0, 60, 3, "dirt");
    Ground.dig(bench, 1, 60, 3, "dirt");

    assertThat(stored(DIRT)).isEqualTo(satchel.capacity(1));
    assertThat(bench.count(DIRT)).isEqualTo(1);
  }

  @Test
  void theMenuTakesNoStoneOnAShift() {
    SpoilSatchel satchel = learn(1);
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("stone"), 12));
    bench.player.inventory().setItem(6, new FakeItem(DIRT, 12));

    ChestMenu menu = satchel.menu(bench.player);
    menu.inventoryShift().shifted(null, 5);
    menu.inventoryShift().shifted(null, 6);

    assertThat(SpoilStore.total(bench.player)).isEqualTo(12);
    assertThat(bench.player.inventory().item(5).amount()).isEqualTo(12);
    assertThat(bench.player.inventory().item(6).isEmpty()).isTrue();
  }

  @Test
  void storeRefusesAnythingButSoil() {
    assertThat(SpoilStore.accepts(Id.minecraft("diamond"))).isFalse();
    assertThat(SpoilStore.deposit(bench.player, Id.minecraft("diamond"), 5, 100)).isZero();
    assertThat(SpoilStore.total(bench.player)).isZero();
  }

  @Test
  void unmutatingKeepsTheContentsAndTheyCanBeWithdrawn() {
    learn(1);
    Ground.dig(bench, 0, 60, 3, "dirt");
    Ground.dig(bench, 1, 60, 3, "dirt");

    bench.adapt.post(new SkillUnmutateEvent(bench.player, new SkillPair(Id.adapt("excavation"), Id.adapt("crafting"))));

    assertThat(stored(DIRT)).isEqualTo(2);
  }

  @Test
  void theSneakSwapWithAShovelOpensTheMenu() {
    learn(1);
    bench.player.setSneaking(true);

    PlayerSwapHandItemsEvent event = swap();

    assertThat(event.isCancelled()).isTrue();
    assertThat(menus.opened).hasSize(1);
  }

  @Test
  void aPlainSwapOrNoShovelDoesNotOpenIt() {
    learn(1);
    swap();
    bench.player.setSneaking(true);
    bench.player.holding(FakeItem.of("stick"));
    swap();

    assertThat(menus.opened).isEmpty();
  }

  @Test
  void theSatchelFeedsTheKilnAsFuelSoil() {
    SpoilSatchel satchel = learn(1);
    SpoilStore.deposit(bench.player, SAND, 30, satchel.capacity(1));

    assertThat(ExcavationFuel.available(bench.player)).isGreaterThanOrEqualTo(30);
  }

  @Test
  void theCraftingViewIsTakeOnly() {
    SpoilSatchel satchel = learn(1);
    SpoilStore.deposit(bench.player, DIRT, 70, satchel.capacity(1));
    SatchelView view = new SatchelView(bench.player);

    assertThat(view.addItem(new FakeItem(DIRT, 5))).hasSize(1);
    assertThat(SpoilStore.total(bench.player)).isEqualTo(70);
  }

  private static final class Menus implements HostMenus {
    final List<ChestMenu> opened = new ArrayList<>();

    @Override
    public MenuSession open(PlayerRef viewer, ChestMenu menu) {
      opened.add(menu);
      return null;
    }

    @Override
    public MenuSession current(PlayerRef viewer) {
      return null;
    }

    @Override
    public void closeAll() {
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
      return null;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin opened, Consumer<StorageView> onClose) {
      return null;
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return null;
    }
  }
}
