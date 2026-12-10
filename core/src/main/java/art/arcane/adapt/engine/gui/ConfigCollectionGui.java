package art.arcane.adapt.engine.gui;

import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.ConfigFieldMessages;
import art.arcane.adapt.localization.catalog.ConfigMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuInput;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.inventorygui.GuiCloseSuppression;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiTheme;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.volmlib.util.localization.LanguageAudience;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * The config editor's page for one list, set, array or map setting: every entry with its value, paged; a click edits
 * a typed entry (a switch toggles, a choice steps on), a right click removes one, and the add button types a new
 * element or, for a map, a new key that starts at its type's default. Typed values go through {@link MenuPrompts}; native
 * clients type them into the rows. Back and Escape return to the section the setting sits in.
 */
final class ConfigCollectionGui {
  private static final Id ADD = Id.minecraft("writable_book");
  private static final Id EMPTY = Id.minecraft("paper");

  private ConfigCollectionGui() {
  }

  static void open(PlayerRef player, String path, String sectionPath, int sectionPage, int page) {
    try (LanguageAudience.Scope audience = LanguageAudience.open(player.uuid())) {
      ConfigGui.FieldValue setting = ConfigGui.fieldAt(path);
      ConfigCollection collection = setting == null ? null : ConfigCollection.of(setting.field(), setting.value());
      if (collection == null) {
        ConfigGui.message(player, AdaptLanguage.textStyled(TextFormat.RED.toString(), ConfigMessages.UNABLE_OPEN_SECTION,
            untrusted("path", path)));
        ConfigGui.open(player, sectionPath, sectionPage);
        return;
      }
      new Page(player, path, sectionPath, sectionPage, collection).show(page);
    }
  }

  /** One drawn page of one setting; every action saves the whole new value and draws the page again. */
  private record Page(PlayerRef player, String path, String sectionPath, int sectionPage, ConfigCollection collection) {
    private void show(int requested) {
      List<Integer> indices = new ArrayList<>();
      for (int index = 0; index < collection.entries().size(); index++) {
        indices.add(index);
      }
      GuiFrame.Layout<Integer> layout = GuiFrame.grid(indices, GuiFrame.COLUMNS);
      int page = layout.clampedPage(requested);
      GuiWindow window = new GuiWindow(player);
      GuiFrame.apply(window, "config/adapt/" + path, layout.bodyRows());
      if (indices.isEmpty()) {
        GuiFrame.body(window, 0, GuiFrame.SUBJECT_COLUMN, GuiTheme.element("cfg-entries-empty", EMPTY, "gui", "navigation", "empty")
            .setName(AdaptLanguage.textStyled(TextFormat.GRAY.toString(), ConfigMessages.NO_ENTRIES))
            .setRole(MenuRole.HEADER));
      } else {
        GuiFrame.body(window, layout.page(page), (GuiFrame.Cell<Integer> cell) -> entry(cell.item(), page));
      }
      GuiFrame.subject(window, GuiTheme.element("cfg-entries-overview", Id.minecraft("book"), "gui", "config", "overview")
          .setName(TextFormat.AQUA + ConfigFieldMessages.label(path))
          .addLore(AdaptLanguage.textStyled(TextFormat.GRAY.toString(), ConfigMessages.ENTRIES_COUNT,
              trusted("count", indices.size())))
          .addLore(AdaptLanguage.textStyled(TextFormat.DARK_GRAY.toString(), ConfigMessages.PATH, untrusted("path", path)))
          .setRole(MenuRole.HEADER));
      if (collection.addable()) {
        GuiFrame.footer(window, GuiFrame.Slot.TOOLS, add(page));
      }
      GuiFrame.back(window, () -> ConfigGui.open(player, sectionPath, sectionPage));
      GuiFrame.pager(window, page, layout.pageCount(), indices.size(), (int target) -> show(target));
      window.setLayout(MenuLayout.FORM).setBreadcrumb(ConfigGui.breadcrumb(sectionPath + path.substring(path.lastIndexOf('.'))));
      window.setTitle(AdaptLanguage.text(ConfigMessages.CONFIGURE_PATH, untrusted("path", ConfigFieldMessages.label(path))));
      window.onClosed((GuiWindow closed) -> closed());
      window.open();
    }

    private GuiElement entry(int index, int page) {
      ConfigCollection.Entry entry = collection.entries().get(index);
      String name = collection.map() ? String.valueOf(entry.key()) : "#" + (index + 1);
      String value = entry.value() == null ? "" : String.valueOf(entry.value());
      GuiElement element = GuiTheme.element("cfg-entry-" + index, Id.minecraft("name_tag"), "gui", "config", "entries")
          .setName(TextFormat.WHITE + name)
          .addLore(AdaptLanguage.textStyled(TextFormat.GRAY.toString(), ConfigMessages.VALUE, untrusted("value", value)))
          .setLabel(TextFormat.WHITE + name)
          .setDescription(List.of());
      Class<?> type = ConfigGuiValueCodec.normalizeType(collection.elementType());
      if (collection.editable()) {
        MenuInput typed = (MenuClick click, String text) -> typedValue(index, text, page);
        if (type == Boolean.class) {
          element.setHint(MenuHint.toggle(Boolean.TRUE.equals(entry.value())))
              .addLore(AdaptLanguage.textStyled(TextFormat.GREEN.toString(), ConfigMessages.LEFT_CLICK_TOGGLE))
              .setActionLabel(ClickKind.LEFT, AdaptLanguage.text(ConfigMessages.LEFT_CLICK_TOGGLE))
              .onLeftClick((MenuClick click) -> save(collection.replaced(index, !Boolean.TRUE.equals(entry.value())), page));
        } else if (type.isEnum()) {
          element.setHint(MenuHint.choice(value, choices(type), typed))
              .addLore(AdaptLanguage.textStyled(TextFormat.GREEN.toString(), ConfigMessages.LEFT_CLICK_NEXT_VALUE))
              .setActionLabel(ClickKind.LEFT, AdaptLanguage.text(ConfigMessages.LEFT_CLICK_NEXT_VALUE))
              .onLeftClick((MenuClick click) -> save(collection.replaced(index,
                  ConfigGuiValueCodec.cycleEnum(type, entry.value(), 1)), page));
        } else {
          element.setHint(ConfigGuiValueCodec.isNumericType(type)
                  ? MenuHint.number(value, null, null, ConfigGui.numberStep(type, entry.value()), typed)
                  : MenuHint.text(value, typed))
              .addLore(AdaptLanguage.textStyled(TextFormat.YELLOW.toString(), ConfigMessages.LEFT_CLICK_EDIT))
              .setActionLabel(ClickKind.LEFT, AdaptLanguage.text(ConfigMessages.LEFT_CLICK_EDIT))
              .onLeftClick((MenuClick click) -> ask(name, value, collection.elementType(),
                  (Object parsed) -> save(collection.replaced(index, parsed), page), page));
        }
      } else {
        element.setRole(MenuRole.INFO).setValue(value);
      }
      return element.addLore(AdaptLanguage.textStyled(TextFormat.RED.toString(), ConfigMessages.RIGHT_CLICK_REMOVE))
          .setActionLabel(ClickKind.RIGHT, AdaptLanguage.text(ConfigMessages.RIGHT_CLICK_REMOVE))
          .onRightClick((MenuClick click) -> save(collection.removed(index), page));
    }

    private GuiElement add(int page) {
      Class<?> type = collection.map() ? collection.keyType() : collection.elementType();
      String title = collection.map() ? AdaptLanguage.text(ConfigMessages.NEW_KEY) : AdaptLanguage.text(ConfigMessages.ADD_ENTRY);
      Consumer<Object> added = (Object parsed) -> save(collection.added(parsed), page);
      return GuiTheme.element("cfg-entries-add", ADD, "gui", "config", "add")
          .setName(TextFormat.GREEN + AdaptLanguage.text(ConfigMessages.ADD_ENTRY))
          .setRole(MenuRole.ACTION)
          .setHint(MenuHint.text("", (MenuClick click, String text) -> parse(text, type, added)))
          .setActionLabel(ClickKind.LEFT, AdaptLanguage.text(ConfigMessages.ADD_ENTRY))
          .onLeftClick((MenuClick click) -> ask(title, "", type, added, page));
    }

    private void typedValue(int index, String text, int page) {
      parse(text, collection.elementType(), (Object parsed) -> save(collection.replaced(index, parsed), page));
    }

    /** Asks through the shared prompts until the answer parses; cancelling draws the page again. */
    private void ask(String title, String current, Class<?> type, Consumer<Object> apply, int page) {
      MenuPrompts.current().text(player, title, current, ConfigGui.MAX_INPUT_LENGTH, (String typed) -> {
        ConfigGui.ParseResult parsed = ConfigGui.parseInputValue(type, typed);
        if (!parsed.success()) {
          ConfigGui.message(player, TextFormat.RED + parsed.error());
          ask(title, current, type, apply, page);
          return;
        }
        apply.accept(parsed.value());
      }, () -> open(player, path, sectionPath, sectionPage, page));
    }

    private void parse(String text, Class<?> type, Consumer<Object> apply) {
      ConfigGui.ParseResult parsed = ConfigGui.parseInputValue(type, text);
      if (parsed.success()) {
        apply.accept(parsed.value());
      } else {
        ConfigGui.message(player, TextFormat.RED + parsed.error());
      }
    }

    private void save(Object value, int page) {
      ConfigGui.applyAndSave(player, path, value);
      open(player, path, sectionPath, sectionPage, page);
    }

    private void closed() {
      if (GuiCloseSuppression.consume(player.uuid()) || AdaptConfig.get().isEscClosesAllGuis()) {
        return;
      }
      AdaptApi.scheduler().runEntity(player, () -> {
        if (GuiCloseSuppression.windowFree(player)) {
          ConfigGui.open(player, sectionPath, sectionPage);
        }
      }, 1);
    }

    private static List<String> choices(Class<?> type) {
      List<String> names = new ArrayList<>();
      for (Object constant : type.getEnumConstants()) {
        names.add(String.valueOf(constant));
      }
      return names;
    }
  }
}
