package art.arcane.adapt.pack.screen;

import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuMeta;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Menus shaped as the tool menus build them (the Explorer's Atlas, the Rift Anchor list, One Mind, the Tracker's
 * Compass, a settings form), for drawing pack panel pages.
 */
final class PanelSamples {
  private PanelSamples() {
  }

  /** Every sample by name. */
  static Map<String, ChestMenu> all() {
    Map<String, ChestMenu> menus = new LinkedHashMap<>();
    menus.put("panel-atlas", atlas());
    menus.put("panel-rift", rift());
    menus.put("panel-onemind", oneMind());
    menus.put("panel-compass", compass());
    menus.put("panel-settings", settings());
    menus.put("panel-settings-full", settingsFull());
    menus.put("panel-rift-full", riftFull());
    menus.put("panel-onemind-full", oneMindFull());
    return menus;
  }

  static ChestMenu atlas() {
    ChestMenu.Builder menu = ChestMenu.builder("§3Explorer's Atlas", 6).layout(MenuLayout.LIST).theme(Id.adapt("discovery"))
        .breadcrumb(List.of());
    menu.set(0, new MenuButton(MenuIcon.of(Id.minecraft("book"), "§bExplorer's Atlas", List.of("§7Biomes: §f14", "§7Structures: §f6",
        "§7Pins: §f2/3")).withGlint(true), null).withMeta(MenuMeta.role(MenuRole.HEADER).withValue("14 biomes, 6 structures")));
    menu.set(4, action("compass", "§bSearch: §fVillage", ClickKind.LEFT, "Search"));
    menu.set(8, action("name_tag", "§bNew Waypoint", ClickKind.LEFT, "Name").withHint(MenuHint.text("", (MenuClick click, String text) -> { })));
    Object[][] places = {
        {"Pinned", "filled_map", "Ancient City", "NE 412", true}, {"Pinned", "lodestone", "Home", "S 88", true},
        {"Waypoints", "lodestone", "Copper Mine", "W 230", false}, {"Waypoints", "lodestone", "Bamboo Grove Camp", "N 1,204", false},
        {"Structures", "filled_map", "Village", "SE 640", false}, {"Structures", "map", "Desert Pyramid", "E 1,920", false},
        {"Structures", "filled_map", "Trial Chambers", "Elsewhere: nether", false}, {"Structures", "filled_map", "Ocean Monument", "W 3,050", false},
        {"Biomes", "grass_block", "Cherry Grove", "N 310", false}, {"Biomes", "grass_block", "Windswept Gravelly Hills", "S 902", false},
        {"Biomes", "grass_block", "Mangrove Swamp", "E 1,410", false}, {"Biomes", "grass_block", "Old Growth Spruce Taiga", "W 2,800", false},
        {"Biomes", "grass_block", "Frozen Peaks", "N 4,120", false}, {"Biomes", "grass_block", "Badlands", "SW 5,060", false},
        {"Biomes", "grass_block", "Deep Dark", "NE 412", false}, {"Biomes", "grass_block", "Dripstone Caves", "E 77", false},
        {"Biomes", "grass_block", "Sunflower Plains", "S 140", false}, {"Biomes", "grass_block", "Snowy Slopes", "N 3,980", false}};
    for (int index = 0; index < places.length; index++) {
      Object[] place = places[index];
      MenuIcon icon = MenuIcon.of(Id.minecraft((String) place[1]), "§f" + place[2], List.of("§e" + place[3])).withGlint((Boolean) place[4]);
      menu.set(9 + index, new MenuButton(icon, (MenuClick click) -> { }).withMeta(MenuMeta.role(MenuRole.ENTRY)
          .withSection((String) place[0]).withValue((String) place[3]).withActions(Map.of(ClickKind.LEFT, "Pin"))));
    }
    menu.set(53, new MenuButton(MenuIcon.of(Id.minecraft("arrow"), "Next", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.navigation("next")));
    return menu.build();
  }

  static ChestMenu rift() {
    ChestMenu.Builder menu = ChestMenu.builder("Rift Anchors", 1).layout(MenuLayout.LIST).theme(Id.adapt("rift"));
    String[][] anchors = {{"lodestone", "Anchor 1", "world 120, 64, -340"}, {"lodestone", "Anchor 2", "world_nether 14, 70, 8"},
        {"compass", "Portal to the Northern Ice Fields", "world 4,120, 90, -7,700"}, {"lodestone", "Anchor 4", "Here"}};
    for (int index = 0; index < anchors.length; index++) {
      MenuIcon icon = MenuIcon.of(Id.minecraft(anchors[index][0]), "§b" + anchors[index][1], List.of("§7" + anchors[index][2]))
          .withGlint(index == 3);
      menu.set(2 + index, new MenuButton(icon, (MenuClick click) -> { }).withMeta(MenuMeta.role(MenuRole.ENTRY).withValue(anchors[index][2])));
    }
    return menu.build();
  }

  static ChestMenu oneMind() {
    ChestMenu.Builder menu = ChestMenu.builder("Beastmaster's Whistle", 2).layout(MenuLayout.LIST).theme(Id.adapt("taming"));
    menu.set(3, new MenuButton(MenuIcon.of(Id.minecraft("lime_dye"), "§aFetch: on", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.toggle(true)).withMeta(MenuMeta.role(MenuRole.SETTING)));
    menu.set(5, action("saddle", "§6Bond", ClickKind.LEFT, "Bond"));
    String[][] pets = {{"Biscuit", "Guarding you"}, {"Sir Pounce-a-Lot the Third", "Fetching"}, {"Mochi", "Guarding this spot"},
        {"Pepper", "Following"}};
    double[] health = {1.0, 0.62, 0.3, 0.85};
    for (int index = 0; index < pets.length; index++) {
      menu.set(9 + index, new MenuButton(MenuIcon.of(Id.minecraft("name_tag"), "§f" + pets[index][0], List.of("§7" + pets[index][1])),
          (MenuClick click) -> { }).withMeta(MenuMeta.role(MenuRole.ENTRY).withSection("Pets").withValue(pets[index][1])
          .withProgress(health[index]).withActions(Map.of(ClickKind.LEFT, "Next order"))));
    }
    return menu.build();
  }

  static ChestMenu riftFull() {
    ChestMenu.Builder menu = ChestMenu.builder("Rift Anchors", 1).layout(MenuLayout.LIST).theme(Id.adapt("rift"));
    for (int index = 0; index < 9; index++) {
      String name = index % 3 == 2 ? "Waystone by the Sunken Lighthouse " + (index + 1) : "Anchor " + (index + 1);
      String place = "world_the_end " + (1200 * index) + ", 64, -" + (3400 + index);
      menu.set(index, new MenuButton(MenuIcon.of(Id.minecraft(index % 3 == 2 ? "compass" : "lodestone"), "§b" + name, List.of("§7" + place)),
          (MenuClick click) -> { }).withMeta(MenuMeta.role(MenuRole.ENTRY).withValue(place)));
    }
    return menu.build();
  }

  static ChestMenu oneMindFull() {
    ChestMenu.Builder menu = ChestMenu.builder("Beastmaster's Whistle", 4).layout(MenuLayout.LIST).theme(Id.adapt("taming"));
    menu.set(3, new MenuButton(MenuIcon.of(Id.minecraft("gray_dye"), "§7Fetch: off", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.toggle(false)).withMeta(MenuMeta.role(MenuRole.SETTING)));
    String[] roles = {"Guarding you", "Guarding this spot", "Fetching", "Following"};
    for (int index = 0; index < 22; index++) {
      String name = index % 5 == 0 ? "Sir Pounce-a-Lot the " + (index + 1) + "th" : "Pet " + (index + 1);
      menu.set(9 + index, new MenuButton(MenuIcon.of(Id.minecraft("name_tag"), "§f" + name, List.of()), (MenuClick click) -> { })
          .withMeta(MenuMeta.role(MenuRole.ENTRY).withSection("Pets").withValue(roles[index % roles.length]).withProgress((index % 7) / 6.0)));
    }
    return menu.build();
  }

  static ChestMenu compass() {
    ChestMenu.Builder menu = ChestMenu.builder("Tracker's Compass", 2).layout(MenuLayout.LIST).theme(Id.adapt("hunter"));
    String[] kinds = {"Zombie", "Skeleton", "Creeper", "Enderman", "Witch", "Wither Skeleton", "Piglin Brute", "Breeze", "Warden"};
    for (int index = 0; index < kinds.length; index++) {
      boolean tracked = index == 3;
      menu.set(index, new MenuButton(MenuIcon.of(Id.minecraft("compass"), "§f" + kinds[index], List.of()).withGlint(tracked),
          (MenuClick click) -> { }).withMeta(MenuMeta.role(MenuRole.ENTRY).withValue(tracked ? "Tracking" : "")));
    }
    return menu.build();
  }

  static ChestMenu settings() {
    ChestMenu.Builder menu = ChestMenu.builder("Settings", 3).layout(MenuLayout.FORM).breadcrumb(List.of("Skills"));
    menu.set(10, new MenuButton(MenuIcon.of(Id.minecraft("glow_berries"), "Aesthetic effects", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.toggle(true)).withMeta(MenuMeta.role(MenuRole.SETTING)));
    menu.set(11, new MenuButton(MenuIcon.of(Id.minecraft("black_dye"), "Dark pages", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.toggle(false)).withMeta(MenuMeta.role(MenuRole.SETTING)));
    menu.set(12, new MenuButton(MenuIcon.of(Id.minecraft("clock"), "Toast length", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.choice("Normal", List.of("Short", "Normal", "Long"), null)).withMeta(MenuMeta.role(MenuRole.SETTING)));
    menu.set(18, new MenuButton(MenuIcon.of(Id.minecraft("arrow"), "Back", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.navigation("back")));
    return menu.build();
  }

  /** Portable Tables' settings: more rows than one page holds. */
  static ChestMenu settingsFull() {
    ChestMenu.Builder menu = ChestMenu.builder("Portable Tables", 2).layout(MenuLayout.FORM).theme(Id.adapt("crafting"))
        .breadcrumb(List.of("Crafting"));
    String[][] rows = {{"lime_dye", "Adaptation enabled"}, {"leather_boots", "Require sneak to open"}, {"crafting_table", "Crafting table"},
        {"grindstone", "Grindstone"}, {"anvil", "Anvil"}, {"stonecutter", "Stonecutter"}, {"cartography_table", "Cartography table"},
        {"loom", "Loom"}};
    for (int index = 0; index < rows.length; index++) {
      menu.set(index, new MenuButton(MenuIcon.of(Id.minecraft(rows[index][0]), rows[index][1], List.of()), (MenuClick click) -> { })
          .withHint(MenuHint.toggle(index != 1)).withMeta(MenuMeta.role(MenuRole.SETTING)));
    }
    menu.set(17, new MenuButton(MenuIcon.of(Id.minecraft("arrow"), "Back", List.of()), (MenuClick click) -> { })
        .withHint(MenuHint.navigation("back")));
    return menu.build();
  }

  private static MenuButton action(String item, String name, ClickKind kind, String label) {
    return new MenuButton(MenuIcon.of(Id.minecraft(item), name, List.of()), (MenuClick click) -> { })
        .withMeta(MenuMeta.role(MenuRole.ACTION).withActions(Map.of(kind, label)));
  }
}
