package art.arcane.adapt.platform.menu;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuSkinStorageTest {
  @Test
  void everySlotIsAStoreWellInsideOnePanel() {
    for (int rows = 1; rows <= ChestMenu.MAX_ROWS; rows++) {
      MenuSkin skin = MenuSkin.storage("test:bag", "crafting", rows);

      assertEquals("test:bag", skin.id());
      assertEquals("crafting", skin.kit());
      assertEquals(List.of(new MenuSkin.Panel(0, 0, ChestMenu.COLUMNS, rows, "", MenuSkin.Tone.PLAIN)), skin.panels());
      assertEquals(rows * ChestMenu.COLUMNS, skin.cells().size());
      for (int slot = 0; slot < rows * ChestMenu.COLUMNS; slot++) {
        assertEquals(MenuSkin.Cell.of(MenuSkin.Role.STORE), skin.cells().get(slot));
      }
      assertTrue(skin.labels().isEmpty());
      assertTrue(skin.fields().isEmpty());
    }
  }

  @Test
  void aDispenserStorageIsAStoreForEachOfItsNineSlotsInsideOneThreeByThreePanel() {
    MenuSkin skin = MenuSkin.dispenserStorage("test:bag", "crafting");

    assertEquals("test:bag", skin.id());
    assertEquals("crafting", skin.kit());
    assertEquals(List.of(new MenuSkin.Panel(0, 0, MenuSkin.DISPENSER_SIDE, MenuSkin.DISPENSER_SIDE, "", MenuSkin.Tone.PLAIN)),
        skin.panels());
    assertEquals(MenuSkin.DISPENSER_SIDE * MenuSkin.DISPENSER_SIDE, skin.cells().size());
    for (int slot = 0; slot < 9; slot++) {
      assertEquals(MenuSkin.Cell.of(MenuSkin.Role.STORE), skin.cells().get(slot));
    }
    assertTrue(skin.labels().isEmpty());
    assertTrue(skin.fields().isEmpty());
  }

  @Test
  void aWindowDrawnPlainCarriesTheNoteAfterItsTitle() {
    MenuSkin noted = MenuSkin.builder("test:bag", "crafting").note("5/27").build();
    MenuSkin bare = MenuSkin.storage("test:bag", "crafting", 3);

    assertEquals("Backpack 5/27", noted.vanillaTitle("Backpack"));
    assertEquals("Backpack", bare.vanillaTitle("Backpack"));
  }

  @Test
  void rejectsRowCountsAChestCannotHave() {
    assertThrows(IllegalArgumentException.class, () -> MenuSkin.storage("test:bag", "crafting", 0));
    assertThrows(IllegalArgumentException.class, () -> MenuSkin.storage("test:bag", "crafting", ChestMenu.MAX_ROWS + 1));
  }
}
