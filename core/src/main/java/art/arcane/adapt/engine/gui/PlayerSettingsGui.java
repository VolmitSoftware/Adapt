package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.engine.preference.AestheticEffects;
import art.arcane.adapt.engine.preference.DarkMode;
import art.arcane.adapt.engine.preference.HudLines;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.preference.PlayerSetting;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.common.inventorygui.GuiCloseSuppression;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiLayout;
import art.arcane.adapt.util.common.inventorygui.GuiTheme;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.MenuSounds;
import art.arcane.adapt.util.common.scheduling.Tasks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/** The skills menu's Settings: the player-wide preferences, the aesthetic effects and dark mode switches. Back returns. */
public final class PlayerSettingsGui {
  private static final Id GRAY_PANE = Id.minecraft("gray_stained_glass_pane");

  private PlayerSettingsGui() {
  }

  /** The footer control that opens these settings. */
  public static GuiElement opener(PlayerRef player) {
    return SettingsMenus.opener("player-settings", () -> open(player));
  }

  public static void open(PlayerRef player) {
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    if (adaptPlayer == null) {
      return;
    }
    MenuSounds.play(player, MenuSounds.Action.OPEN);
    GuiWindow window = new GuiWindow(player);
    GuiFrame.apply(window, "/settings", 1);
    window.setLayout(MenuLayout.FORM);
    render(window, adaptPlayer, false);
    GuiFrame.back(window, () -> SkillsGui.open(player));
    window.setTitle(AdaptLanguage.text(GuiMessages.PACK_SETTINGS));
    window.onClosed((GuiWindow closed) -> Tasks.runEntity(player, () -> onClosed(player)));
    window.open();
  }

  private static void render(GuiWindow window, AdaptPlayer player, boolean update) {
    List<PlayerSetting<CommonPreferences.Toggle>> toggles = new ArrayList<>();
    toggles.add(AestheticEffects.SETTING);
    toggles.addAll(HudLines.settings());
    int count = toggles.size() + 1;
    for (int index = 0; index < toggles.size(); index++) {
      window.setElement(GuiLayout.centeredPosition(index, count), 1, element(window, player, toggles.get(index),
          CommonPreferences.Toggle.ON, CommonPreferences.Toggle.OFF));
    }
    window.setElement(GuiLayout.centeredPosition(toggles.size(), count), 1, element(window, player, DarkMode.SETTING, PageTone.DARK, PageTone.LIGHT));
    if (update) {
      window.update();
    }
  }

  /** The switch of a two-way player-wide preference: {@code on} lit, {@code off} not; read-only while the server sets it. */
  private static <E extends Enum<E>> GuiElement element(GuiWindow window, AdaptPlayer player, PlayerSetting<E> setting, E on, E off) {
    PlayerPreference<E> preference = setting.preference();
    E value = setting.resolve(player.getData());
    boolean locked = !setting.editable();
    String current = PlayerPreferences.shown(PlayerPreferences.label("", preference, value));
    GuiElement toggle = GuiTheme.element("player-preference-" + preference.id(), locked ? GRAY_PANE
            : PlayerPreferences.shownIcon(preference.choice(value)),
            "gui", "preferences", "player", preference.id(), locked ? "locked" : value.name().toLowerCase(Locale.ROOT))
        .setName(PlayerPreferences.shown(C.WHITE.toString(), PlayerPreferences.label("", preference)))
        .addLore(AdaptLanguage.textStyled(C.WHITE.toString(), GuiMessages.PREFERENCE_CURRENT, trusted("value", current)));
    if (locked) {
      toggle.addLore(AdaptLanguage.textStyled(C.GRAY.toString(), GuiMessages.PREFERENCE_SERVER_CONTROLLED))
          .setRole(MenuRole.INFO)
          .setValue(current)
          .setDescription(List.of(AdaptLanguage.textStyled(C.GRAY.toString(), GuiMessages.PREFERENCE_SERVER_CONTROLLED)));
    } else {
      E next = value == on ? off : on;
      toggle.setHint(MenuHint.toggle(value == on))
          .setRole(MenuRole.SETTING)
          .setDescription(List.of())
          .onLeftClick((MenuClick click) -> flip(window, player, setting, next))
          .onRightClick((MenuClick click) -> flip(window, player, setting, next));
    }
    return toggle;
  }

  private static <E extends Enum<E>> void flip(GuiWindow window, AdaptPlayer player, PlayerSetting<E> setting, E next) {
    boolean accepted = setting.set(player, next);
    MenuSounds.play(window.getViewer(), accepted ? MenuSounds.Action.TOGGLE : MenuSounds.Action.REFUSE);
    render(window, player, true);
  }

  private static void onClosed(PlayerRef player) {
    if (player == null || GuiCloseSuppression.consume(player)) {
      return;
    }
    MenuSounds.play(player, MenuSounds.Action.BACK);
    if (AdaptConfig.get().isEscClosesAllGuis()) {
      return;
    }
    Tasks.runEntity(player, () -> {
      if (GuiCloseSuppression.windowFree(player)) {
        SkillsGui.open(player);
      }
    }, 1);
  }
}
