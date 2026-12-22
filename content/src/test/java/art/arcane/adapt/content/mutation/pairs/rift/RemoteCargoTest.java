package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryDragEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.ThrowingPresentation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Rift leading Golemancy, third ability: Remote Cargo binds a Portkey to a golem and opens its cargo from afar. */
class RemoteCargoTest {
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id DIAMOND = Id.minecraft("diamond");

  @TempDir
  Path data;

  private final Menus menus = new Menus();
  private final List<GolemHandle> golems = new ArrayList<>();
  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private MutationKit kit;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Foreman", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class, SkillGolemancy.class));
    AdaptPlayer profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> golems.stream()
        .filter((GolemHandle handle) -> handle.entity() == invocation.getArgument(0)).findFirst());
    player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    runtime.close();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBoundGolemsCargoOpensFromAfarAndWhatYouTakeLeavesIt() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10), encode(DIRT, 5)));
    MobRef golem = golem(cargo, 300D);
    bind(golem);

    open();
    assertThat(menus.view).isNotNull();
    assertThat(menus.view.inventory().item(0).amount()).isEqualTo(10);
    ItemRef taken = menus.view.inventory().item(0).copy();
    menus.view.inventory().clear(0);
    player.inventory().addItem(taken);
    menus.close();
    platform.scheduler().advance(1);

    assertThat(cargo).containsExactly(encode(DIRT, 5));
    assertThat(player.inventory().contains(IRON, 10)).isTrue();
  }

  @Test
  void playerQuickMoveCannotDepositAndAWithdrawalSurvivesCloseAndReopen() {
    List<String> cargo = openCargo();
    int playerSlot = menus.view.size() + 1;
    ItemRef foreign = new FakeItem(DIRT, 1);
    assertThat(click(playerSlot, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY,
        -1, foreign, FakeItem.empty())).as("shift transfer from player inventory").isTrue();
    assertThat(click(playerSlot, ClickKind.LEFT, InventoryAction.PLACE_ONE,
        -1, FakeItem.empty(), foreign)).as("ordinary place within player inventory").isFalse();
    assertThat(click(0, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY,
        -1, menus.view.inventory().item(0), FakeItem.empty())).as("shift withdrawal from cargo").isFalse();

    take(0);
    menus.close();
    platform.scheduler().advance(10);
    assertThat(cargo).containsExactly(encode(DIAMOND, 10));
    assertThat(held(IRON)).isEqualTo(10);
    open();
    assertThat(menus.view.inventory().item(0).amount()).isEqualTo(10);
    assertThat(menus.view.inventory().item(0).type()).isEqualTo(DIAMOND);
    assertThat(held(IRON)).isEqualTo(10);
  }

  @Test
  void cursorPlacementAndMergeCannotDepositIntoCargo() {
    openCargo();
    ItemRef current = menus.view.inventory().item(0);
    ItemRef foreign = new FakeItem(DIRT, 1);
    assertThat(click(2, ClickKind.LEFT, InventoryAction.PLACE_ALL,
        -1, FakeItem.empty(), foreign)).as("placement in an empty cargo slot").isTrue();
    assertThat(click(0, ClickKind.LEFT, InventoryAction.PLACE_SOME,
        -1, current, new FakeItem(IRON, 64))).as("same-item merge into occupied cargo").isTrue();
    assertThat(click(0, ClickKind.RIGHT, InventoryAction.PLACE_ONE,
        -1, current, new FakeItem(IRON, 2))).as("placing one into an occupied cargo stack").isTrue();
    assertThat(click(0, ClickKind.LEFT, InventoryAction.SWAP_WITH_CURSOR,
        -1, current, foreign)).as("replacing occupied cargo").isTrue();
    assertThat(click(0, ClickKind.RIGHT, InventoryAction.PICKUP_HALF,
        -1, current, FakeItem.empty())).as("ordinary withdrawal").isFalse();
  }

  @Test
  void hotbarAndOffhandReplacementCannotDepositIntoCargo() {
    openCargo();
    ItemRef current = menus.view.inventory().item(0);
    player.inventory().setItem(3, new FakeItem(IRON, 1));
    player.inventory().setOffHand(new FakeItem(DIRT, 1));
    assertThat(click(0, ClickKind.NUMBER_KEY, InventoryAction.HOTBAR_SWAP,
        3, current, FakeItem.empty())).as("occupied hotbar replacement").isTrue();
    assertThat(click(0, ClickKind.SWAP_OFFHAND, InventoryAction.HOTBAR_SWAP,
        -1, current, FakeItem.empty())).as("occupied offhand replacement").isTrue();
    assertThat(click(0, ClickKind.NUMBER_KEY, InventoryAction.HOTBAR_SWAP,
        4, current, FakeItem.empty())).as("withdrawal into an empty hotbar slot").isFalse();
    player.inventory().setOffHand(FakeItem.empty());
    assertThat(click(0, ClickKind.SWAP_OFFHAND, InventoryAction.HOTBAR_SWAP,
        -1, current, FakeItem.empty())).as("withdrawal into the empty offhand").isFalse();
  }

  @Test
  void mixedDragCannotMoveItemsIntoCargoButPlayerRowsStillAcceptDrags() {
    openCargo();
    int playerSlot = menus.view.size();
    ItemRef dragged = new FakeItem(IRON, 5);
    ItemRef remaining = new FakeItem(IRON, 1);
    assertThat(adapt.post(new InventoryDragEvent(player, InventoryKind.DISPENSER, playerSlot,
        Set.of(0, playerSlot), dragged, remaining)).isCancelled()).as("drag touching occupied cargo").isTrue();
    assertThat(adapt.post(new InventoryDragEvent(player, InventoryKind.DISPENSER, playerSlot,
        Set.of(2, 3), new FakeItem(DIRT, 2), null)).isCancelled()).as("drag that would empty the cursor").isTrue();
    assertThat(adapt.post(new InventoryDragEvent(player, InventoryKind.DISPENSER, playerSlot,
        Set.of(playerSlot, playerSlot + 1), dragged, remaining)).isCancelled()).as("drag within player inventory").isFalse();
  }

  @Test
  void bundlesCanTakeContentsOutButCannotMoveContentsIntoCargo() {
    openCargo();
    ItemRef bundle = new FakeItem(Id.minecraft("bundle"), 1);
    ItemRef iron = menus.view.inventory().item(0);
    InventoryClickEvent take = new InventoryClickEvent(player, InventoryKind.DISPENSER, InventoryKind.DISPENSER,
        0, 0, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.UNKNOWN, -1, iron, bundle);
    take.setBundleTransfer(InventoryClickEvent.BundleTransfer.TO_CURSOR);
    assertThat(adapt.post(take).isCancelled()).as("withdrawal into a bundle on the cursor").isFalse();

    InventoryClickEvent place = new InventoryClickEvent(player, InventoryKind.DISPENSER, InventoryKind.DISPENSER,
        0, 0, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, bundle, iron);
    place.setBundleTransfer(InventoryClickEvent.BundleTransfer.TO_SLOT);
    assertThat(adapt.post(place).isCancelled()).as("deposit into a bundle in cargo").isTrue();
  }

  @Test
  void aDifferentCurrentStorageViewKeepsItsOrdinaryMoveRules() {
    openCargo();
    View cargo = menus.view;
    menus.view = new View(player, new FakeContainer(9), close -> {}, new ArrayList<>());
    try {
      assertThat(click(9, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY,
          -1, new FakeItem(DIRT, 1), FakeItem.empty())).as("shift transfer in unrelated storage").isFalse();
      assertThat(adapt.post(new InventoryDragEvent(player, InventoryKind.DISPENSER, 9, Set.of(0),
          new FakeItem(DIRT, 2), new FakeItem(DIRT, 1))).isCancelled()).as("drag in unrelated storage").isFalse();
    } finally {
      menus.view = cargo;
    }
  }

  @Test
  void itemsPutIntoTheViewComeBackToYou() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10)));
    bind(golem(cargo, 300D));

    open();
    menus.view.inventory().setItem(5, new FakeItem(DIRT, 3));
    menus.close();
    platform.scheduler().advance(1);

    assertThat(cargo).containsExactly(encode(IRON, 10));
    assertThat(player.inventory().contains(DIRT, 3)).isTrue();
  }

  @Test
  void cargoDroppedFromTheViewIsNotAlsoDeliveredByTheGolem() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(DIAMOND, 64)));
    bind(golem(cargo, 300D));

    open();
    ItemRef dropped = menus.view.inventory().item(0).copy();
    menus.view.inventory().clear(0);
    platform.world().dropItem(player.location().position(), dropped);
    List<String> chest = new ArrayList<>(cargo);
    cargo.clear();
    menus.close();
    platform.scheduler().advance(1);

    assertThat(count(cargo) + count(chest) + held(DIAMOND) + onGround(DIAMOND)).isEqualTo(64);
  }

  @Test
  void whatIsLeftInTheViewComesBackToYouWhenTheGolemIsGone() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10)));
    MobRef body = golem(cargo, 300D);
    bind(body);

    open();
    when(body.isValid()).thenReturn(false);
    menus.close();
    platform.scheduler().advance(1);

    assertThat(cargo).isEmpty();
    assertThat(held(IRON)).isEqualTo(10);
    assertThat(onGround(IRON)).isZero();
  }

  @Test
  void everyCargoCellIsMarkedTakeOnlyOnClientsThatDrawSkins() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    bind(golem(new ArrayList<>(List.of(encode(IRON, 10), encode(DIRT, 5))), 300D));

    open();

    assertThat(menus.view.size()).isEqualTo(9);
    assertThat(menus.skin.cells()).hasSize(9);
    assertThat(menus.skin.cells().values()).allSatisfy((MenuSkin.Cell cell) ->
        assertThat(cell).isEqualTo(new MenuSkin.Cell(MenuSkin.Role.STORE, MenuSkin.Tone.IDLE, "")));
    assertThat(menus.title).isEqualTo(Text.key("adapt.mutated.signature.rift.golemancy.third.title").resolve());
  }

  @Test
  void cargoPastOneDoubleChestPagesAndWhatYouTakeOnEveryPageLeavesIt() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>();
    for (int index = 0; index < 60; index++) {
      cargo.add(encode(index < 45 ? IRON : DIRT, 1));
    }
    bind(golem(cargo, 300D));

    open();
    assertThat(menus.view.size()).isEqualTo(54);
    assertThat(menus.view.inventory().item(44).type()).isEqualTo(IRON);
    assertThat(menus.view.inventory().item(45).type()).isNotEqualTo(DIRT);
    assertThat(menus.skin.cells().get(45)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.NONE));
    assertThat(menus.skin.cells().get(49)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.SHOW));
    assertThat(menus.skin.cells().get(53)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.BUTTON));
    assertThat(click(54, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY,
        -1, new FakeItem(DIAMOND, 1), FakeItem.empty())).as("no inbound shift transfer in paged cargo").isTrue();
    assertThat(click(49)).as("nav click 49 refused").isTrue();

    take(0);
    assertThat(click(53)).as("nav click 53 refused").isTrue();
    assertThat(menus.view.inventory().item(0).type()).isEqualTo(DIRT);
    assertThat(menus.view.inventory().item(15)).satisfiesAnyOf(
        (ItemRef item) -> assertThat(item).isNull(), (ItemRef item) -> assertThat(item.isEmpty()).isTrue());
    assertThat(menus.reskins.getLast().cells().get(45)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.BUTTON));
    take(0);

    click(45);
    assertThat(menus.view.inventory().item(0).type()).isEqualTo(IRON);
    assertThat(menus.view.inventory().item(44)).satisfiesAnyOf(
        (ItemRef item) -> assertThat(item).isNull(), (ItemRef item) -> assertThat(item.isEmpty()).isTrue());
    menus.close();
    platform.scheduler().advance(1);

    assertThat(cargo).hasSize(58);
    assertThat(player.inventory().contains(IRON, 1)).as("took IRON").isTrue();
    assertThat(player.inventory().contains(DIRT, 1)).as("took DIRT").isTrue();
    assertThat(player.inventory().contains(Id.minecraft("arrow"), 1)).isFalse();
    assertThat(player.inventory().contains(Id.minecraft("gray_stained_glass_pane"), 1)).isFalse();
  }

  @Test
  void cargoDroppedFromAnyPageIsNeverAlsoInTheGolem() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>();
    for (int index = 0; index < 60; index++) {
      cargo.add(encode(index < 45 ? IRON : DIAMOND, 2));
    }
    bind(golem(cargo, 300D));

    open();
    assertThat(cargo).isEmpty();
    drop(0);
    assertThat(click(53)).isTrue();
    assertThat(cargo).isEmpty();
    drop(0);
    drop(1);
    assertThat(click(45)).isTrue();
    assertThat(cargo).isEmpty();
    menus.close();
    platform.scheduler().advance(1);

    assertThat(cargo).hasSize(57);
    assertThat(count(cargo) + held(IRON) + held(DIAMOND) + onGround(IRON) + onGround(DIAMOND)).isEqualTo(120);
    assertThat(onGround(IRON)).isEqualTo(2);
    assertThat(onGround(DIAMOND)).isEqualTo(4);
  }

  @Test
  void aSecondUseWhileTheCargoOpensKeepsTheFirstView() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10), encode(DIRT, 5)));
    bind(golem(cargo, 300D));

    open();
    open();

    assertThat(menus.view.inventory().item(0).type()).isEqualTo(IRON);
    assertThat(cargo).isEmpty();
    menus.close();
    platform.scheduler().advance(1);
    assertThat(count(cargo)).isEqualTo(15);
  }

  @Test
  void aCloseReportedTwiceReturnsTheCargoOnce() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10), encode(DIRT, 5)));
    bind(golem(cargo, 300D));

    open();
    View shown = menus.view;
    menus.close();
    shown.onClose().accept(shown);
    platform.scheduler().advance(1);

    assertThat(count(cargo) + held(IRON) + held(DIRT)).isEqualTo(15);
  }

  @Test
  void cargoLiftedForAViewerWhoIsGoneBeforeItShowsGoesBackOnce() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10), encode(DIRT, 5)));
    bind(golem(cargo, 300D));

    player.setValid(false);
    open();
    platform.scheduler().advance(1);

    assertThat(menus.view).isNull();
    assertThat(count(cargo)).isEqualTo(15);
    assertThat(held(IRON) + held(DIRT) + onGround(IRON) + onGround(DIRT)).isZero();
  }

  @Test
  void cargoRefusedAtStopByAGolemInAnotherRegionComesToTheViewer() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10), encode(DIRT, 5)));
    MobRef body = golem(cargo, 300D);
    bind(body);

    open();
    platform.scheduler().foreign(body);
    platform.scheduler().disabling(true);
    menus.close();

    assertThat(held(IRON) + held(DIRT)).isEqualTo(15);
    assertThat(count(cargo) + onGround(IRON) + onGround(DIRT)).isZero();
  }

  @Test
  void theCargoOpensAgainAfterItsViewCloses() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10)));
    bind(golem(cargo, 300D));

    open();
    menus.close();
    platform.scheduler().advance(1);
    open();

    assertThat(menus.view.inventory().item(0).type()).isEqualTo(IRON);
  }

  @Test
  void theBindsItemUseOpensNothing() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10)));
    MobRef golem = golem(cargo, 300D);
    bindGesture(golem);

    open();
    platform.scheduler().advance(1);
    open();

    assertThat(menus.view).isNull();
    assertThat(count(cargo)).isEqualTo(10);
  }

  @Test
  void aHeldBindNeverOpensAndAFreshClickOpensThePagedCargo() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>();
    MobRef golem = golem(cargo, 300D);
    bindGesture(golem);
    open();
    for (int tick = 4; tick <= 40; tick += 4) {
      platform.scheduler().advance(4);
      adapt.post(new PlayerInteractEntityEvent(player, golem, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
      open();
    }
    assertThat(menus.view).isNull();

    for (int index = 0; index < 56; index++) {
      cargo.add(encode(IRON, 1));
    }
    platform.scheduler().advance(6);
    open();

    assertThat(menus.view).isNotNull();
    assertThat(menus.view.size()).isEqualTo(54);
    assertThat(menus.view.inventory().item(0).type()).isEqualTo(IRON);
    assertThat(cargo).isEmpty();
  }

  @Test
  void anEmptyCargoOpensNoWindowAndSaysSo() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>();
    bind(golem(cargo, 300D));

    open();
    platform.scheduler().advance(1);

    assertThat(menus.view).isNull();
    assertThat(player.actionBars()).anySatisfy((String line) ->
        assertThat(line).contains(Text.key("adapt.mutated.signature.rift.golemancy.third.empty").resolve()));
    cargo.add(encode(IRON, 10));
    open();
    assertThat(menus.view).isNotNull();
    assertThat(menus.view.inventory().item(0).amount()).isEqualTo(10);
  }

  @Test
  void anEmptyCargoWhoseNoticeFailsStillFreesTheNextUse() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>();
    bind(golem(cargo, 300D));
    RuntimeException failure = ThrowingPresentation.on(player);

    open();
    platform.scheduler().advance(1);

    assertThat(menus.view).isNull();
    assertThat(platform.log().errors()).contains(failure);
    cargo.add(encode(IRON, 10));
    open();
    assertThat(menus.view).isNotNull();
    assertThat(menus.view.inventory().item(0).amount()).isEqualTo(10);
  }

  @Test
  void cargoTheGolemPicksUpWhileTheViewIsOpenStaysWithTheGolem() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10)));
    bind(golem(cargo, 300D));

    open();
    cargo.add(encode(DIRT, 5));
    menus.close();
    platform.scheduler().advance(1);

    assertThat(cargo).containsExactlyInAnyOrder(encode(IRON, 10), encode(DIRT, 5));
    open();
    assertThat(menus.view.inventory().item(0).type()).isEqualTo(DIRT);
    assertThat(menus.view.inventory().item(1).type()).isEqualTo(IRON);
  }

  @Test
  void theFirstLevelKeepsTwoGolemsAndTheTopLevelFive() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    MobRef first = golem(new ArrayList<>(List.of(encode(IRON, 1))), 30D);
    ItemRef firstPortkey = bind(first);
    bind(golem(new ArrayList<>(List.of(encode(DIRT, 1))), 60D));
    bind(golem(new ArrayList<>(List.of(encode(DIRT, 1))), 90D));

    player.holding(firstPortkey);
    open();
    assertThat(menus.view).isNull();

    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 3);
    firstPortkey = bind(first);
    player.holding(firstPortkey);
    open();
    assertThat(menus.view).isNotNull();
  }

  @Test
  void aClickFourTicksAfterABindOpensTheCargo() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10)));
    MobRef golem = golem(cargo, 300D);
    bindGesture(golem);
    open();

    platform.scheduler().advance(4);
    open();

    assertThat(menus.view).isNotNull();
  }

  @Test
  void withoutTheAbilityAPortkeyDoesNotBindAGolem() {
    kit.mutate("rift", "golemancy");
    MobRef golem = golem(new ArrayList<>(List.of(encode(IRON, 10))), 30D);

    bind(golem);
    open();

    assertThat(menus.view).isNull();
  }

  /** A bind, then a pause long enough that the next use is a click of its own. */
  private ItemRef bind(MobRef golem) {
    ItemRef portkey = bindGesture(golem);
    platform.scheduler().advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
    return portkey;
  }

  private ItemRef bindGesture(MobRef golem) {
    ItemRef portkey = BoundEnderPearl.create(new BoundEnderPearl.Data(null));
    player.holding(portkey);
    adapt.post(new PlayerInteractEntityEvent(player, golem, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
    return player.inventory().mainHand();
  }

  private void open() {
    ItemRef hand = player.inventory().mainHand();
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, hand, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
  }

  private MobRef golem(List<String> cargo, double x) {
    MobRef body = mock(MobRef.class);
    when(body.isValid()).thenReturn(true);
    when(body.type()).thenReturn(Id.minecraft("iron_golem"));
    when(body.uuid()).thenReturn(UUID.randomUUID());
    when(body.location()).thenReturn(new Loc(platform.world(), x, 61D, 0.5D));
    when(body.world()).thenReturn(platform.world());
    GolemState state = mock(GolemState.class);
    when(state.carried()).thenAnswer(invocation -> List.copyOf(cargo));
    GolemHandle handle = mock(GolemHandle.class);
    UUID id = UUID.randomUUID();
    when(handle.id()).thenReturn(id);
    when(handle.owner()).thenReturn(player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(state);
    doAnswer(invocation -> {
      cargo.clear();
      cargo.addAll(invocation.getArgument(0));
      return null;
    }).when(handle).setCarriedEncoded(anyList());
    golems.add(handle);
    return body;
  }

  private static int count(List<String> encoded) {
    int total = 0;
    for (String stack : encoded) {
      total += AdaptApi.platform().host().items().decode(stack).amount();
    }
    return total;
  }

  private int held(Id type) {
    int total = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && type.equals(item.type())) {
        total += item.amount();
      }
    }
    return total;
  }

  private int onGround(Id type) {
    int total = 0;
    for (FakeItemEntity entity : platform.world().items()) {
      if (type.equals(entity.item().type())) {
        total += entity.item().amount();
      }
    }
    return total;
  }

  private static String encode(Id type, int amount) {
    return AdaptApi.platform().host().items().encode(new FakeItem(type, amount));
  }

  private List<String> openCargo() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10), encode(DIAMOND, 10)));
    bind(golem(cargo, 300D));
    open();
    return cargo;
  }

  private boolean click(int rawSlot, ClickKind gesture, InventoryAction action, int hotbar, ItemRef current, ItemRef cursor) {
    int size = menus.view.size();
    boolean top = rawSlot < size;
    InventoryKind kind = size == 9 ? InventoryKind.DISPENSER : InventoryKind.CHEST;
    return adapt.post(new InventoryClickEvent(player, kind, top ? kind : InventoryKind.PLAYER,
        top ? rawSlot : rawSlot - size, rawSlot, SlotKind.CONTAINER, gesture, action, hotbar, current, cursor)).isCancelled();
  }

  private boolean click(int slot) {
    ItemRef current = menus.view.inventory().item(slot);
    InventoryClickEvent click = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, slot,
        slot, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1,
        current == null ? FakeItem.empty() : current, FakeItem.empty()));
    return click.isCancelled();
  }

  private void drop(int slot) {
    ItemRef dropped = menus.view.inventory().item(slot).copy();
    menus.view.inventory().clear(slot);
    platform.world().dropItem(player.location().position(), dropped);
  }

  private void take(int slot) {
    ItemRef taken = menus.view.inventory().item(slot).copy();
    menus.view.inventory().clear(slot);
    player.inventory().addItem(taken);
  }

  private static final class Menus implements HostMenus {
    private View view;
    private MenuSkin skin;
    private String title;
    private final List<MenuSkin> reskins = new ArrayList<>();

    void close() {
      View closing = view;
      view = null;
      closing.onClose.accept(closing);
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
      if (view != null) {
        close();
      }
      this.title = title;
      view = new View(viewer, new FakeContainer(size), onClose, reskins);
      return view;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin opened, Consumer<StorageView> onClose) {
      skin = opened;
      return openStorage(viewer, title, size, onClose);
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return view;
    }
  }

  private record View(PlayerRef viewer, InventoryRef inventory, Consumer<StorageView> onClose, List<MenuSkin> reskins)
      implements StorageView {
    @Override
    public int size() {
      return inventory.size();
    }

    @Override
    public void reskin(MenuSkin skin) {
      reskins.add(skin);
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
