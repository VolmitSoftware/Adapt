package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.golem.ChannelMask;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.TooltipPart;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.RecordedLooks;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.misc.ItemLooks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

class GolemWindowLooksTest {
  @TempDir
  Path dataFolder;

  @Test
  void theHomeChestAndCarriedControlsCarryTheirLookNumbers() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    Map<String, ItemRef> stamped = new LinkedHashMap<>();
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon());
         MockedStatic<ItemArt> art = mockStatic(ItemArt.class, CALLS_REAL_METHODS)) {
      RecordedLooks looks = RecordedLooks.install();
      art.when(() -> ItemArt.modelledWithLook(anyString(), any(Id.class), any(String[].class))).thenAnswer(call -> {
        ItemRef made = (ItemRef) call.callRealMethod();
        stamped.put(call.getArgument(0), made);
        return made;
      });
      GolemElement chest = GolemTheme.element("golem-chest", GolemGui.HOME_CHEST_LOOK, Id.minecraft("chest"), "gui", "golemancy", "chest");
      GolemElement carried = GolemTheme.element("golem-carried", GolemGui.CARRIED_LOOK, Id.minecraft("chest"), "gui", "golemancy", "carried");

      ItemRef chestStack = stamped.get(GolemGui.HOME_CHEST_LOOK);
      ItemRef carriedStack = stamped.get(GolemGui.CARRIED_LOOK);
      assertThat(looks.number(chestStack)).isEqualTo(ItemLooks.number("golemancy-home-chest")).isNotZero();
      assertThat(looks.number(carriedStack)).isEqualTo(ItemLooks.number("golemancy-carried")).isNotZero();
      assertThat(looks.look(chestStack).material()).isEqualTo(chest.getMaterial());
      assertThat(looks.look(carriedStack).material()).isEqualTo(carried.getMaterial());
    }
  }

  @Test
  void anIconDrawnOnArmorHidesTheArmorAttributes() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      GolemElement equipment = GolemTheme.element("golem-carried", Id.minecraft("iron_chestplate"), "gui", "golemancy", "equipment");

      FakeItem shown = (FakeItem) equipment.icon().item();

      assertThat(shown.hiddenTooltip()).contains(TooltipPart.ATTRIBUTES);
    }
  }

  @Test
  void everyGolemancyControlCarriesItsOwnLookOnItsMaterial() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    List<Case> cases = new ArrayList<>();
    for (GolemBody body : GolemBody.values()) {
      Id block = GolemGuiActions.bodyIcon(body);
      cases.add(new Case(block, "golemancy-ui-golem-" + body.id(), "golemancy", "body", body.id()));
      cases.add(new Case(block, "golemancy-ui-golem-" + body.id(), "golemancy", "roster_" + body.id()));
      cases.add(new Case(block, body == GolemBody.COPPER ? "golemancy-dormant-copper-0" : "golemancy-dormant-" + body.id(), "golemancy", "pack", body.id()));
    }
    for (GolemMode mode : GolemMode.values()) {
      cases.add(new Case(GolemGuiActions.modeIcon(mode), "golemancy-ui-mode-" + mode.id(), "golemancy", "mode", mode.id()));
    }
    for (DyeColor color : DyeColor.values()) {
      Id dye = GolemGuiActions.channelIcon(ChannelMask.of(color));
      cases.add(new Case(dye, "golemancy-ui-channel-" + color.id(), "golemancy", "channel", dye.path()));
    }
    cases.add(new Case(GolemGuiActions.channelIcon(ChannelMask.NONE), "golemancy-ui-channel-none", "golemancy", "channel", "glass_bottle"));
    for (boolean on : new boolean[] {true, false}) {
      String state = on ? "on" : "off";
      cases.add(new Case(GolemGuiActions.combatIcon(on, false), "golemancy-ui-combat-" + state, "golemancy", "combat", state));
      cases.add(new Case(GolemGuiActions.colossusIcon(on), "golemancy-ui-colossus-" + state, "golemancy", "colossus", state));
      cases.add(new Case(GolemGuiActions.snowTrailIcon(on), "golemancy-ui-snow-trail-" + state, "golemancy", "snow_trail", state));
    }
    cases.add(new Case(GolemGuiActions.combatIcon(true, true), "golemancy-ui-combat-locked", "golemancy", "combat", "locked"));
    cases.add(plain("glass_bottle", "channels-clear", "golemancy", "channels_clear"));
    cases.add(plain("compass", "home", "golemancy", "home"));
    cases.add(plain("experience_bottle", "essence", "golemancy", "essence"));
    cases.add(plain("shears", "release", "golemancy", "release"));
    cases.add(plain("knowledge_book", "guide", "golemancy", "guide"));
    cases.add(plain("arrow", "back", "golemancy", "back"));
    cases.add(plain("arrow", "previous", "navigation", "previous"));
    cases.add(plain("arrow", "next", "navigation", "next"));
    cases.add(plain("paper", "carried-more", "golemancy", "carried_more"));
    cases.add(plain("iron_chestplate", "equipment", "golemancy", "equipment"));
    cases.add(plain("paper", "roster-empty", "golemancy", "roster_empty"));
    cases.add(plain("paper", "fetch-empty", "golemancy", "fetch_empty"));
    cases.add(plain("bone_block", "bone-lattice", "golemancy", "bone_lattice"));
    cases.add(plain("paper", "confirm-message", "confirmation", "message"));
    cases.add(plain("lime_stained_glass_pane", "confirm-yes", "confirmation", "confirm"));
    cases.add(plain("red_stained_glass_pane", "confirm-no", "confirmation", "cancel"));
    cases.add(plain("writable_book", "node-copy", "golemancy", "copy"));
    cases.add(plain("book", "node-paste", "golemancy", "paste"));
    cases.add(plain("gold_nugget", "priority", "golemancy", "priority"));
    cases.add(plain("redstone", "redstone-ignore", "golemancy", "redstone_ignore"));
    cases.add(plain("redstone_torch", "redstone-powered", "golemancy", "redstone_powered"));
    cases.add(plain("lever", "redstone-unpowered", "golemancy", "redstone_unpowered"));
    cases.add(plain("white_wool", "whitelist", "golemancy", "whitelist"));
    cases.add(plain("black_wool", "blacklist", "golemancy", "blacklist"));
    cases.add(plain("name_tag", "tag-add", "golemancy", "tag_add"));
    cases.add(plain("name_tag", "filter-tag", "golemancy", "filter_tag"));
    cases.add(plain("red_concrete", "area-x", "golemancy", "area_x"));
    cases.add(plain("lime_concrete", "area-y", "golemancy", "area_y"));
    cases.add(plain("blue_concrete", "area-z", "golemancy", "area_z"));
    cases.add(new Case(Id.minecraft("iron_hoe"), "golemancy-crook", "golemancy", "area_select"));
    cases.add(plain("barrier", "area-select-stop", "golemancy", "area_select_stop"));
    cases.add(plain("gold_nugget", "fetch-amount-selected", "golemancy", "fetch", "amount_selected"));
    cases.add(plain("gold_nugget", "fetch-amount-available", "golemancy", "fetch", "amount_available"));

    ItemRef[] made = new ItemRef[1];
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon());
         MockedStatic<ItemArt> art = mockStatic(ItemArt.class, CALLS_REAL_METHODS)) {
      RecordedLooks looks = RecordedLooks.install();
      art.when(() -> ItemArt.modelledWithLook(anyString(), any(Id.class), any(String[].class))).thenAnswer(call -> {
        made[0] = (ItemRef) call.callRealMethod();
        return made[0];
      });
      Set<String> seen = new HashSet<>();
      for (Case control : cases) {
        made[0] = null;
        GolemElement element = GolemTheme.element("control", control.fallback(), control.path());
        ItemRef stack = made[0];
        assertThat(looks.look(stack)).as(String.join("/", control.path())).isNotNull();
        assertThat(looks.look(stack).id().path()).as(String.join("/", control.path())).isEqualTo(control.look());
        assertThat(looks.look(stack).material()).isEqualTo(element.getMaterial()).isEqualTo(control.fallback());
        seen.add(control.look());
      }
      assertThat(seen).hasSize(cases.size() - GolemBody.values().length);
      made[0] = null;
      GolemTheme.element("bg", Id.minecraft("black_stained_glass_pane"), "gui", "golemancy", "background");
      assertThat(made[0]).as("the background pane has no look").isNull();
    }
  }

  private static Case plain(String material, String look, String... path) {
    return new Case(Id.minecraft(material), "golemancy-ui-" + look, path);
  }

  private record Case(Id fallback, String look, String... path) {
    Case {
      String[] full = new String[path.length + 1];
      full[0] = "gui";
      System.arraycopy(path, 0, full, 1, path.length);
      path = full;
    }
  }
}
