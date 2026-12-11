package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * The item look each Golemancy menu control draws with, found by the control's model path and its vanilla item. The
 * item is part of the key because a look only draws over the material it is registered on.
 */
public final class GolemIconLooks {
  private static final Map<String, String> LOOKS = table();

  private GolemIconLooks() {
  }

  /** The look for a control at {@code path} (with its leading {@code "gui"}) showing {@code fallback}, or null. */
  public static String of(Id fallback, String... path) {
    if (path.length < 2 || !"gui".equals(path[0])) {
      return null;
    }
    return LOOKS.get(key(String.join("/", Arrays.copyOfRange(path, 1, path.length)), fallback.path()));
  }

  private static String key(String path, String material) {
    return path + "|" + material;
  }

  private static Map<String, String> table() {
    Map<String, String> looks = new HashMap<>();
    for (GolemBody body : GolemBody.values()) {
      String material = GolemGuiActions.bodyIcon(body).path();
      looks.put(key("golemancy/body/" + body.id(), material), "golemancy-ui-golem-" + body.id());
      looks.put(key("golemancy/roster_" + body.id(), material), "golemancy-ui-golem-" + body.id());
      looks.put(key("golemancy/pack/" + body.id(), material), body == GolemBody.COPPER ? "golemancy-dormant-copper-0" : "golemancy-dormant-" + body.id());
    }
    for (GolemMode mode : GolemMode.values()) {
      looks.put(key("golemancy/mode/" + mode.id(), GolemGuiActions.modeIcon(mode).path()), "golemancy-ui-mode-" + mode.id());
    }
    for (DyeColor color : DyeColor.values()) {
      String dye = color.id() + "_dye";
      looks.put(key("golemancy/channel/" + dye, dye), "golemancy-ui-channel-" + color.id());
    }
    put(looks, "golemancy/channel/glass_bottle", "glass_bottle", "channel-none");
    put(looks, "golemancy/channels_clear", "glass_bottle", "channels-clear");
    put(looks, "golemancy/combat/on", "iron_sword", "combat-on");
    put(looks, "golemancy/combat/off", "barrier", "combat-off");
    put(looks, "golemancy/combat/locked", "shield", "combat-locked");
    put(looks, "golemancy/colossus/on", "iron_block", "colossus-on");
    put(looks, "golemancy/colossus/off", "iron_ingot", "colossus-off");
    put(looks, "golemancy/snow_trail/on", "snow_block", "snow-trail-on");
    put(looks, "golemancy/snow_trail/off", "snowball", "snow-trail-off");
    put(looks, "golemancy/home", "compass", "home");
    put(looks, "golemancy/essence", "experience_bottle", "essence");
    put(looks, "golemancy/release", "shears", "release");
    put(looks, "golemancy/guide", "knowledge_book", "guide");
    put(looks, "golemancy/back", "arrow", "back");
    put(looks, "navigation/previous", "arrow", "previous");
    put(looks, "navigation/next", "arrow", "next");
    put(looks, "golemancy/carried_more", "paper", "carried-more");
    put(looks, "golemancy/equipment", "iron_chestplate", "equipment");
    put(looks, "golemancy/roster_empty", "paper", "roster-empty");
    put(looks, "golemancy/fetch_empty", "paper", "fetch-empty");
    put(looks, "golemancy/bone_lattice", "bone_block", "bone-lattice");
    put(looks, "confirmation/message", "paper", "confirm-message");
    put(looks, "confirmation/confirm", "lime_stained_glass_pane", "confirm-yes");
    put(looks, "confirmation/cancel", "red_stained_glass_pane", "confirm-no");
    put(looks, "golemancy/copy", "writable_book", "node-copy");
    put(looks, "golemancy/paste", "book", "node-paste");
    put(looks, "golemancy/priority", "gold_nugget", "priority");
    put(looks, "golemancy/redstone_ignore", "redstone", "redstone-ignore");
    put(looks, "golemancy/redstone_powered", "redstone_torch", "redstone-powered");
    put(looks, "golemancy/redstone_unpowered", "lever", "redstone-unpowered");
    put(looks, "golemancy/whitelist", "white_wool", "whitelist");
    put(looks, "golemancy/blacklist", "black_wool", "blacklist");
    put(looks, "golemancy/tag_add", "name_tag", "tag-add");
    put(looks, "golemancy/filter_tag", "name_tag", "filter-tag");
    put(looks, "golemancy/area_x", "red_concrete", "area-x");
    put(looks, "golemancy/area_y", "lime_concrete", "area-y");
    put(looks, "golemancy/area_z", "blue_concrete", "area-z");
    looks.put(key("golemancy/area_select", "iron_hoe"), "golemancy-crook");
    put(looks, "golemancy/area_select_stop", "barrier", "area-select-stop");
    put(looks, "golemancy/fetch/amount_selected", "gold_nugget", "fetch-amount-selected");
    put(looks, "golemancy/fetch/amount_available", "gold_nugget", "fetch-amount-available");
    return Map.copyOf(looks);
  }

  private static void put(Map<String, String> looks, String path, String material, String look) {
    looks.put(key(path, material), "golemancy-ui-" + look);
  }
}
