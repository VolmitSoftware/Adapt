package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSkin;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CraftingBackpackSkinTest {
  private static MenuSkin fixed(BackpackItem.Mode mode, int size) {
    return CraftingBackpacks.skin(mode, size, BackpackItem.BundleLayout.fixed(size), "");
  }

  @Test
  void slotBackpacksAreAStoreForEverySlot() {
    for (int rows = 2; rows <= ChestMenu.MAX_ROWS; rows++) {
      MenuSkin skin = fixed(BackpackItem.Mode.SLOTS, rows * ChestMenu.COLUMNS);

      assertThat(skin).isEqualTo(MenuSkin.storage(CraftingBackpacks.SKIN, CraftingBackpacks.KIT, rows));
    }
  }

  @Test
  void aNineSlotBackpackWearsTheKitOnItsDispenserGrid() {
    assertThat(fixed(BackpackItem.Mode.SLOTS, 9))
        .isEqualTo(MenuSkin.dispenserStorage(CraftingBackpacks.SKIN, CraftingBackpacks.KIT));
  }

  @Test
  void sizesNoWindowShapeTakesHaveNoSkin() {
    assertThat(fixed(BackpackItem.Mode.SLOTS, 20)).isNull();
    assertThat(fixed(BackpackItem.Mode.SLOTS, 63)).isNull();
    assertThat(fixed(BackpackItem.Mode.BUNDLE, 9)).isNull();
  }

  @Test
  void bundleBackpacksStoreTheirShownStacksAboveTheNavRow() {
    int size = BackpackItem.bundleViewSize(30);
    int display = BackpackItem.pageCapacity(size);

    MenuSkin skin = fixed(BackpackItem.Mode.BUNDLE, size);

    assertThat(skin.kit()).isEqualTo(CraftingBackpacks.KIT);
    assertThat(skin.panels()).containsExactly(new MenuSkin.Panel(0, 0, ChestMenu.COLUMNS, display / ChestMenu.COLUMNS, "",
        MenuSkin.Tone.PLAIN));
    for (int slot = 0; slot < display; slot++) {
      assertThat(skin.cells().get(slot)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.STORE));
    }
    assertThat(skin.cells().get(display)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.BUTTON));
    assertThat(skin.cells().get(display + 4)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.SHOW));
    assertThat(skin.cells().get(display + 8)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.BUTTON));
    for (int index : new int[]{1, 2, 3, 5, 6, 7}) {
      assertThat(skin.cells().get(display + index)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.NONE));
    }
    assertThat(skin.cells()).hasSize(size);
  }
}
