package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.api.internal.SkinData;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GolemWindowSkinDataTest {
  @Test
  void theSkinNamesThePartInEveryPlacedSlotAndCarriesTheWindowsData() {
    GolemWindow window = new GolemWindow(mock(PlayerRef.class)).setViewportHeight(5).setSkin(SkinData.GOLEM)
        .setDecorator((GolemWindow decorated, int position, int row) -> element("bg-" + row + "-" + position));
    window.setElement(0, 0, element("golem-mode"));
    window.setElement(-4, 2, element("golem-core-0"));
    window.setElement(4, 4, element("golem-rune-8"));
    window.setData(SkinData.GOLEM_BODY, "iron");
    window.setData(SkinData.GOLEM_HEALTH, "150");

    MenuSkin skin = window.build().skin();

    assertThat(SkinData.parts(skin)).isEqualTo(Map.of(
        ChestMenu.slot(0, 4), "golem-mode",
        ChestMenu.slot(2, 0), "golem-core-0",
        ChestMenu.slot(4, 8), "golem-rune-8"));
    assertThat(skin.data()).containsEntry(SkinData.GOLEM_BODY, "iron").containsEntry(SkinData.GOLEM_HEALTH, "150");
  }

  @Test
  void removedDataAndElementsBelowTheViewportAreLeftOut() {
    GolemWindow window = new GolemWindow(mock(PlayerRef.class)).setViewportHeight(2).setSkin(SkinData.GOLEM);
    window.setElement(0, 1, element("golem-mode"));
    window.setElement(0, 3, element("golem-release"));
    window.setData(SkinData.GOLEM_STATUS, "Mining");
    window.setData(SkinData.GOLEM_STATUS, null);

    MenuSkin skin = window.build().skin();

    assertThat(SkinData.parts(skin)).isEqualTo(Map.of(ChestMenu.slot(1, 4), "golem-mode"));
    assertThat(skin.data()).doesNotContainKey(SkinData.GOLEM_STATUS);
  }

  private static GolemElement element(String id) {
    return new GolemElement(id).setMaterial(Id.minecraft("stone"));
  }
}
