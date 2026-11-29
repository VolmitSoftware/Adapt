package art.arcane.adapt.pack.screen;

import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.value.Id;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Skinned Golemancy windows built on the menu skin API as the golem and node menus lay them out, for coverage and sample
 * sheets. Items are vanilla stand-ins for the Golemancy items.
 */
final class SkinFixtures {
  private static final String KIT = "golemancy";

  private SkinFixtures() {
  }

  /** Every fixture by its sample name. */
  static Map<String, ChestMenu> all() {
    Map<String, ChestMenu> menus = new LinkedHashMap<>();
    menus.put("golem", golem());
    menus.put("golem-carried", carried());
    menus.put("node", node());
    menus.put("confirm", confirm());
    return menus;
  }

  /** The release confirmation from the roster: the question over two rows, then the answers. */
  static ChestMenu confirm() {
    ChestMenu.Builder menu = ChestMenu.builder("Confirm", 3);
    MenuSkin.Builder skin = MenuSkin.builder("golemancy:confirm", KIT);
    skin.cell(4, 0, MenuSkin.Cell.of(MenuSkin.Role.NONE));
    menu.set(4, MenuButton.display(MenuIcon.of(Id.minecraft("paper"), "Release", List.of())));
    skin.label(0, 0, 9, "Release this shattered golem for good? Its Shattered Core will crumble.", MenuSkin.Tone.PLAIN,
        MenuSkin.Align.CENTER);
    button(menu, skin, 0, 2, "lime_stained_glass_pane", "Release", MenuSkin.Tone.BROKEN);
    skin.label(1, 2, 3, "Release", MenuSkin.Tone.BROKEN, MenuSkin.Align.LEFT);
    menu.set(ChestMenu.slot(2, 5), new MenuButton(MenuIcon.of(Id.minecraft("red_stained_glass_pane"), "Cancel", List.of()),
        (MenuClick click) -> { }));
    skin.label(6, 2, 3, "Cancel", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT);
    return menu.skin(skin.build()).build();
  }

  /** The golem window: body and state, orders, health, cores and tabs, runes. */
  static ChestMenu golem() {
    ChestMenu.Builder menu = ChestMenu.builder("Iron Golem", 5);
    MenuSkin.Builder skin = MenuSkin.builder("golemancy:golem", KIT);
    show(menu, skin, 0, 0, "iron_golem_spawn_egg", "Iron Golem", MenuSkin.Tone.ACTIVE, "");
    skin.label(1, 0, 3, "Mining", MenuSkin.Tone.ACTIVE, MenuSkin.Align.LEFT);
    skin.panel(4, 0, 5, 1, "");
    List<String> orders = List.of("comparator", "iron_sword", "yellow_dye", "compass", "chest_minecart");
    List<String> names = List.of("Mode", "Combat", "Channel", "Home", "Chest");
    for (int index = 0; index < orders.size(); index++) {
      button(menu, skin, 4 + index, 0, orders.get(index), names.get(index), MenuSkin.Tone.PLAIN);
    }
    skin.label(4, 1, 5, "Health: 80/100", MenuSkin.Tone.PLAIN, MenuSkin.Align.RIGHT);
    skin.panel(0, 2, 3, 1, "Cores");
    show(menu, skin, 0, 2, "heart_of_the_sea", "Core", MenuSkin.Tone.PLAIN, "");
    socket(menu, skin, 1, 2, null, null, MenuSkin.Tone.PLAIN, "core");
    socket(menu, skin, 2, 2, null, null, MenuSkin.Tone.PLAIN, "heart");
    button(menu, skin, 4, 2, "chest_minecart", "Carried", MenuSkin.Tone.PLAIN);
    button(menu, skin, 5, 2, "snowball", "Toggle", MenuSkin.Tone.PLAIN);
    button(menu, skin, 6, 2, "experience_bottle", "Essence", MenuSkin.Tone.PLAIN);
    button(menu, skin, 7, 2, "iron_golem_spawn_egg", "Pack", MenuSkin.Tone.PLAIN);
    button(menu, skin, 8, 2, "shears", "Release", MenuSkin.Tone.BROKEN);
    skin.panel(2, 4, 5, 1, "Runes");
    socket(menu, skin, 2, 4, "amethyst_shard", "Rune", MenuSkin.Tone.PLAIN, "");
    socket(menu, skin, 3, 4, "echo_shard", "Rune", MenuSkin.Tone.WARNING, "");
    socket(menu, skin, 4, 4, null, null, MenuSkin.Tone.PLAIN, "rune");
    show(menu, skin, 5, 4, "barrier", "Locked", MenuSkin.Tone.PLAIN, "lock");
    show(menu, skin, 6, 4, "barrier", "Locked", MenuSkin.Tone.PLAIN, "lock");
    return menu.skin(skin.build()).build();
  }

  /** The golem's carried items: a count, two rows of stores and the way back. */
  static ChestMenu carried() {
    ChestMenu.Builder menu = ChestMenu.builder("Iron Golem", 4);
    MenuSkin.Builder skin = MenuSkin.builder("golemancy:golem/carried", KIT);
    skin.label(0, 0, 5, "Carrying: 12", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT);
    List<String> items = List.of("cobblestone", "oak_log", "iron_ingot", "wheat", "poppy", "redstone", "flint", "gold_ingot", "diamond",
        "bone", "string", "coal");
    List<Integer> counts = List.of(64, 32, 12, 20, 3, 16, 8, 5, 2, 9, 14, 40);
    for (int index = 0; index < 18; index++) {
      int column = index % 9;
      int row = 1 + (index / 9);
      skin.cell(column, row, MenuSkin.Cell.of(MenuSkin.Role.STORE));
      if (index < items.size()) {
        menu.set(ChestMenu.slot(row, column), new MenuButton(MenuIcon.of(Id.minecraft(items.get(index)), null, List.of())
            .withAmount(counts.get(index)), (MenuClick click) -> { }));
      }
    }
    menu.set(ChestMenu.slot(3, 0), new MenuButton(MenuIcon.of(Id.minecraft("arrow"), "Back", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.navigation("back")));
    return menu.skin(skin.build()).build();
  }

  /**
   * A storage node's main page as the node menu lays it out at a level with every control open and nine filter slots: the
   * header row, the area row, the filter heading with the tag field, two rows of filter cells, and no panel row (storage
   * nodes have none).
   */
  static ChestMenu node() {
    ChestMenu.Builder menu = ChestMenu.builder("Storage Node", 6);
    MenuSkin.Builder skin = MenuSkin.builder("golemancy:node", KIT);
    show(menu, skin, 0, 0, "ender_eye", "Storage Node", MenuSkin.Tone.PLAIN, "");
    implied(menu, 2, 0, "yellow_dye", "Channel: Yellow");
    implied(menu, 3, 0, "gold_nugget", "Priority: 2");
    implied(menu, 4, 0, "redstone", "Redstone: Ignore");
    implied(menu, 5, 0, "white_wool", "Whitelist");
    implied(menu, 7, 0, "writable_book", "Copy");
    implied(menu, 8, 0, "book", "Paste");
    skin.label(0, 1, 2, "Area", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT);
    List<String> axes = List.of("red_concrete", "lime_concrete", "blue_concrete");
    for (int index = 0; index < axes.size(); index++) {
      implied(menu, 2 + index, 1, axes.get(index), "Area " + "XYZ".charAt(index));
    }
    implied(menu, 6, 1, "iron_hoe", "Select Area");
    skin.label(0, 2, 3, "Filter", MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT);
    menu.set(ChestMenu.slot(2, 3), new MenuButton(MenuIcon.of(Id.minecraft("name_tag"), "Add Tag", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.text("", (MenuClick click, String text) -> { })));
    skin.field(3, 2, 6);
    List<String> filters = List.of("iron_ingot", "diamond");
    for (int index = 0; index < 18; index++) {
      int column = index % 9;
      int row = 3 + (index / 9);
      if (index < filters.size()) {
        socket(menu, skin, column, row, filters.get(index), "Filter", MenuSkin.Tone.PLAIN, "");
      } else if (index == filters.size()) {
        socket(menu, skin, column, row, "name_tag", "logs", MenuSkin.Tone.PLAIN, "");
      } else if (index < 9) {
        menu.set(ChestMenu.slot(row, column), new MenuButton(MenuIcon.of(Id.minecraft("lime_stained_glass_pane"), "Empty Filter", List.of()),
            (MenuClick click) -> { }));
        skin.cell(column, row, new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.PLAIN, "filter"));
      } else {
        show(menu, skin, column, row, "black_stained_glass_pane", "Locked", MenuSkin.Tone.PLAIN, "lock");
      }
    }
    return menu.skin(skin.build()).build();
  }

  /** A clickable button whose cell the skin leaves to the button, as the node menu's header and area controls do. */
  private static void implied(ChestMenu.Builder menu, int column, int row, String item, String name) {
    menu.set(ChestMenu.slot(row, column), new MenuButton(MenuIcon.of(Id.minecraft(item), name, List.of()), (MenuClick click) -> { }));
  }

  private static void button(ChestMenu.Builder menu, MenuSkin.Builder skin, int column, int row, String item, String name, MenuSkin.Tone tone) {
    menu.set(ChestMenu.slot(row, column), new MenuButton(MenuIcon.of(Id.minecraft(item), name, List.of()), (MenuClick click) -> { }));
    skin.cell(column, row, new MenuSkin.Cell(MenuSkin.Role.BUTTON, tone, ""));
  }

  private static void show(ChestMenu.Builder menu, MenuSkin.Builder skin, int column, int row, String item, String name, MenuSkin.Tone tone,
                           String ghost) {
    menu.set(ChestMenu.slot(row, column), MenuButton.display(MenuIcon.of(Id.minecraft(item), name, List.of())));
    skin.cell(column, row, new MenuSkin.Cell(MenuSkin.Role.SHOW, tone, ghost));
  }

  /** A socket holding {@code item}, or empty when it is null. */
  private static void socket(ChestMenu.Builder menu, MenuSkin.Builder skin, int column, int row, String item, String name, MenuSkin.Tone tone,
                             String ghost) {
    if (item != null) {
      menu.set(ChestMenu.slot(row, column), new MenuButton(MenuIcon.of(Id.minecraft(item), name, List.of()), (MenuClick click) -> { }));
    }
    skin.cell(column, row, new MenuSkin.Cell(MenuSkin.Role.SOCKET, tone, ghost));
  }
}
