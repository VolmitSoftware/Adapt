package art.arcane.adapt.pack.surface;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlotFrameTest {
  private static final MenuIcon STONE = MenuIcon.of(Id.minecraft("stone"), "Stone", List.of());
  private static final MenuIcon DIRT = MenuIcon.of(Id.minecraft("dirt"), "Dirt", List.of());
  private static final MenuIcon SAND = MenuIcon.of(Id.minecraft("sand"), "Sand", List.of());
  private static final SlotLook LOOK = SlotLook.of(Id.adapt("ui/card"), "adapt:parchment", 0, PageTone.LIGHT);

  @Test
  void chestAndLowerButtonsLandOnWindowSlotsWithTheirLooks() {
    ChestMenu menu = ChestMenu.builder("Test", 3).set(4, MenuButton.display(STONE)).build();
    PackSurface surface = PackSurface.builder()
        .lower(0, MenuButton.display(DIRT))
        .lower(27, MenuButton.display(SAND))
        .look(PackSlot.top(4), LOOK)
        .build();

    Map<Integer, SlotFrame.Shown> frame = SlotFrame.of(menu, surface, true, 0L);

    assertThat(frame).containsOnlyKeys(4, 27, 54);
    assertThat(frame.get(4)).isEqualTo(new SlotFrame.Shown(STONE, LOOK));
    assertThat(frame.get(27).icon()).isEqualTo(DIRT);
    assertThat(frame.get(54).icon()).isEqualTo(SAND);
  }

  @Test
  void lowerButtonsAndLowerCyclesStayOffWindowsWithoutPlayerSlots() {
    ChestMenu menu = ChestMenu.builder("Test", 1).build();
    PackSurface surface = PackSurface.builder()
        .lower(3, MenuButton.display(DIRT))
        .cycle(new SlotCycle(PackSlot.lower(4), 5, List.of(STONE, DIRT)))
        .build();

    assertThat(SlotFrame.of(menu, surface, false, 0L)).isEmpty();
    assertThat(SlotFrame.of(menu, surface, true, 0L)).containsOnlyKeys(12, 13);
  }

  @Test
  void cyclesStepByPeriodAndOverrideTheButtonIcon() {
    ChestMenu menu = ChestMenu.builder("Test", 1).set(2, MenuButton.display(SAND)).build();
    PackSurface surface = PackSurface.builder().cycle(new SlotCycle(PackSlot.top(2), 4, List.of(STONE, DIRT))).build();

    assertThat(SlotFrame.of(menu, surface, true, 0L).get(2).icon()).isEqualTo(STONE);
    assertThat(SlotFrame.of(menu, surface, true, 3L).get(2).icon()).isEqualTo(STONE);
    assertThat(SlotFrame.of(menu, surface, true, 4L).get(2).icon()).isEqualTo(DIRT);
    assertThat(SlotFrame.of(menu, surface, true, 8L).get(2).icon()).isEqualTo(STONE);
  }

  @Test
  void topCyclesOutsideTheChestAreIgnored() {
    ChestMenu menu = ChestMenu.builder("Test", 1).build();
    PackSurface surface = PackSurface.builder().cycle(new SlotCycle(PackSlot.top(20), 4, List.of(STONE, DIRT))).build();

    assertThat(SlotFrame.of(menu, surface, true, 0L)).isEmpty();
  }

  @Test
  void diffListsChangedAddedAndRemovedSlotsOnly() {
    Map<Integer, SlotFrame.Shown> before = Map.of(
        1, new SlotFrame.Shown(STONE, null),
        2, new SlotFrame.Shown(DIRT, null),
        3, new SlotFrame.Shown(SAND, LOOK));
    Map<Integer, SlotFrame.Shown> after = Map.of(
        1, new SlotFrame.Shown(STONE, null),
        3, new SlotFrame.Shown(SAND, null),
        9, new SlotFrame.Shown(DIRT, null));

    assertThat(SlotFrame.changed(before, after)).containsExactly(2, 3, 9);
    assertThat(SlotFrame.changed(after, after)).isEmpty();
  }

  @Test
  void nextFrameIsTheSoonestCycleBoundary() {
    List<SlotCycle> cycles = List.of(
        new SlotCycle(PackSlot.top(0), 10, List.of(STONE, DIRT)),
        new SlotCycle(PackSlot.top(1), 4, List.of(STONE, DIRT)));

    assertThat(SlotFrame.untilNextFrame(cycles, 0L)).isEqualTo(4L);
    assertThat(SlotFrame.untilNextFrame(cycles, 9L)).isEqualTo(1L);
    assertThat(SlotFrame.untilNextFrame(cycles, 12L)).isEqualTo(4L);
    assertThat(SlotFrame.untilNextFrame(List.of(), 7L)).isEqualTo(-1L);
  }

  @Test
  void canvasIsChosenUnlessTheSurfaceOrMenuNeedsTheLiveInventory() {
    ChestMenu plain = ChestMenu.builder("Test", 6).build();
    ChestMenu free = ChestMenu.builder("Test", 6).freePlayerInventory(true).build();
    PackSurface full = PackSurface.builder().title(List.of(new TitleRun("adapt:page", "a", TitleRun.PLAIN))).build();
    PackSurface topOnly = PackSurface.builder().topRowsOnly(true).build();

    assertThat(SlotFrame.wantsCanvas(plain, full)).isTrue();
    assertThat(SlotFrame.wantsCanvas(plain, topOnly)).isFalse();
    assertThat(SlotFrame.wantsCanvas(free, full)).isFalse();
  }

  @Test
  void droppingLowerButtonsKeepsTitleLooksAndCycles() {
    PackSurface surface = PackSurface.builder()
        .title(List.of(new TitleRun("adapt:page", "a", TitleRun.PLAIN)))
        .lower(1, MenuButton.display(DIRT))
        .look(PackSlot.top(0), LOOK)
        .cycle(new SlotCycle(PackSlot.top(0), 4, List.of(STONE, DIRT)))
        .build();

    PackSurface stripped = SlotFrame.withoutLower(surface);

    assertThat(stripped.lower()).isEmpty();
    assertThat(stripped.title()).isEqualTo(surface.title());
    assertThat(stripped.looks()).isEqualTo(surface.looks());
    assertThat(stripped.cycles()).isEqualTo(surface.cycles());
  }

  @Test
  void freeInventoryMenusRefuseLowerButtons() {
    ChestMenu free = ChestMenu.builder("Test", 2).freePlayerInventory(true).build();
    PackSurface lower = PackSurface.builder().lower(0, MenuButton.display(DIRT)).build();

    assertThatThrownBy(() -> SlotFrame.check(free, lower)).isInstanceOf(IllegalArgumentException.class);
    SlotFrame.check(free, PackSurface.builder().build());
  }

  @Test
  void clicksReachChestButtonsThenLowerButtons() {
    MenuButton top = MenuButton.display(STONE);
    MenuButton lowerFirst = MenuButton.display(STONE);
    MenuButton hotbarLast = MenuButton.display(STONE);
    for (int rows = 1; rows <= 6; rows++) {
      ChestMenu menu = ChestMenu.builder("Test", rows).set(0, top).build();
      PackSurface surface = PackSurface.builder().lower(0, lowerFirst).lower(35, hotbarLast).build();
      assertThat(SlotFrame.button(menu, surface, 0)).isSameAs(top);
      assertThat(SlotFrame.button(menu, surface, rows * 9)).isSameAs(lowerFirst);
      assertThat(SlotFrame.button(menu, surface, (rows * 9) + 35)).isSameAs(hotbarLast);
      assertThat(SlotFrame.button(menu, surface, (rows * 9) + 36)).isNull();
      assertThat(SlotFrame.button(menu, surface, (rows * 9) - 1)).isNull();
      assertThat(SlotFrame.button(menu, surface, -999)).isNull();
    }
  }
}
