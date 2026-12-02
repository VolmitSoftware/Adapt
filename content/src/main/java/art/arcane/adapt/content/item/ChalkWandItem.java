/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.item;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.VanillaUse;
import art.arcane.adapt.api.text.Text;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.item.ItemArt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class ChalkWandItem {
  public static final Id MATERIAL = Id.minecraft("stick");
  private static final DataKey<String> TOOL_KEY = DataKey.adapt("architect_chalk_tool", DataCodecs.STRING);
  private static final DataKey<String> WORLD_KEY = DataKey.adapt("architect_chalk_world", DataCodecs.STRING);
  private static final DataKey<int[]> POINTS_KEY = DataKey.adapt("architect_chalk_points", DataCodecs.INT_ARRAY);
  private static final DataKey<String> PLANE_KEY = DataKey.adapt("architect_chalk_plane", DataCodecs.STRING);
  private static final int MAX_CONTROL_POINTS = 32;
  private static final int MAX_HORIZONTAL_COORDINATE = 30_000_000;
  private static final int MAX_VERTICAL_COORDINATE = 4_096;
  private static final Map<Tool, CustomItem.Definition<CustomItem.Plain>> REGISTERED = registeredItems();

  private ChalkWandItem() {
  }

  /** The registered item of each chalk tool, which modded platforms make in place of a marked stick. */
  public static List<CustomItem.Definition<CustomItem.Plain>> items() {
    return List.copyOf(REGISTERED.values());
  }

  public static ItemRef create(Tool tool) {
    boolean registered = Declarations.registered();
    ItemRef item = registered ? REGISTERED.get(tool).create(1) : AdaptApi.platform().host().items().create(MATERIAL, 1);
    item.setDisplayName(TextFormat.AQUA + tool.nameKey().resolve());
    item.setLore(List.of(
        TextFormat.GRAY + tool.usageKey().resolve(),
        TextFormat.GRAY + Text.key("adapt.architect.chalk_line.tool.clear").resolve(),
        TextFormat.DARK_GRAY + Text.key("adapt.architect.chalk_line.tool.persistent").resolve()
    ));
    item.setMaxStackSize(1);
    item.setGlintOverride(true);
    if (!registered) {
      ItemArt.applyLook(item, "chalk-" + tool.id().replace('_', '-'));
    }
    item.data().set(TOOL_KEY, tool.id());
    return item;
  }

  public static WandData read(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return null;
    }
    Tool registered = registeredTool(item.type());
    if (registered == null && !MATERIAL.equals(item.type())) {
      return null;
    }

    DataHolder data = item.data();
    Tool tool = registered != null ? registered : Tool.fromId(data.get(TOOL_KEY));
    if (tool == null) {
      return null;
    }

    String worldValue = data.get(WORLD_KEY);
    int[] encodedPoints = data.get(POINTS_KEY);
    if (worldValue == null || encodedPoints == null) {
      return new WandData(tool, Plan.empty());
    }

    UUID worldId = parseWorldId(worldValue);
    List<Point> points = decodePoints(encodedPoints);
    if (worldId == null || points == null || points.isEmpty()) {
      return new WandData(tool, Plan.empty());
    }

    Plane plane = Plane.fromId(data.get(PLANE_KEY));
    return new WandData(tool, new Plan(worldId, points, plane == null ? Plane.XZ : plane));
  }

  /** Writes the plan onto the stack; write the stack back to its slot afterwards. */
  public static boolean writePlan(ItemRef item, Plan plan) {
    if (item == null || plan == null || read(item) == null) {
      return false;
    }

    DataHolder data = item.data();
    if (plan.isEmpty()) {
      data.remove(WORLD_KEY);
      data.remove(POINTS_KEY);
      data.remove(PLANE_KEY);
    } else {
      if (plan.worldId() == null || plan.points().size() > MAX_CONTROL_POINTS) {
        return false;
      }
      for (Point point : plan.points()) {
        if (!isValid(point)) {
          return false;
        }
      }
      data.set(WORLD_KEY, plan.worldId().toString());
      data.set(POINTS_KEY, encodePoints(plan.points()));
      data.set(PLANE_KEY, plan.plane().id());
    }
    return true;
  }

  static int[] encodePoints(List<Point> points) {
    int[] encoded = new int[points.size() * 3];
    for (int index = 0; index < points.size(); index++) {
      Point point = points.get(index);
      int offset = index * 3;
      encoded[offset] = point.x();
      encoded[offset + 1] = point.y();
      encoded[offset + 2] = point.z();
    }
    return encoded;
  }

  static List<Point> decodePoints(int[] encoded) {
    if (encoded == null || encoded.length == 0 || encoded.length % 3 != 0
        || encoded.length / 3 > MAX_CONTROL_POINTS) {
      return null;
    }

    List<Point> points = new ArrayList<>(encoded.length / 3);
    for (int offset = 0; offset < encoded.length; offset += 3) {
      Point point = new Point(encoded[offset], encoded[offset + 1], encoded[offset + 2]);
      if (!isValid(point)) {
        return null;
      }
      points.add(point);
    }
    return List.copyOf(points);
  }

  private static UUID parseWorldId(String value) {
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  private static boolean isValid(Point point) {
    return Math.abs((long) point.x()) <= MAX_HORIZONTAL_COORDINATE
        && Math.abs((long) point.z()) <= MAX_HORIZONTAL_COORDINATE
        && Math.abs((long) point.y()) <= MAX_VERTICAL_COORDINATE;
  }

  private static Tool registeredTool(Id type) {
    for (Map.Entry<Tool, CustomItem.Definition<CustomItem.Plain>> entry : REGISTERED.entrySet()) {
      if (entry.getValue().id().equals(type)) {
        return entry.getKey();
      }
    }
    return null;
  }

  private static Map<Tool, CustomItem.Definition<CustomItem.Plain>> registeredItems() {
    Map<Tool, CustomItem.Definition<CustomItem.Plain>> items = new EnumMap<>(Tool.class);
    for (Tool tool : Tool.values()) {
      items.put(tool, CustomItem.builder(Id.adapt("chalk/" + tool.id()), MATERIAL).maxStackSize(1).allow(VanillaUse.USE).build());
    }
    return Collections.unmodifiableMap(items);
  }

  public enum Tool {
    STRAIGHTEDGE("straightedge", "architect-chalk-straightedge", 1),
    POLYLINE("polyline", "architect-chalk-polyline", 2),
    COMPASS("compass", "architect-chalk-compass", 3),
    ARC_BOW("arc_bow", "architect-chalk-arc-bow", 4);

    private final String id;
    private final String recipeKey;
    private final int requiredLevel;

    Tool(String id, String recipeKey, int requiredLevel) {
      this.id = id;
      this.recipeKey = recipeKey;
      this.requiredLevel = requiredLevel;
    }

    public String id() {
      return id;
    }

    public String recipeKey() {
      return recipeKey;
    }

    public int requiredLevel() {
      return requiredLevel;
    }

    public Text nameKey() {
      return switch (this) {
        case STRAIGHTEDGE -> Text.key("adapt.architect.chalk_line.tool.straightedge.name");
        case POLYLINE -> Text.key("adapt.architect.chalk_line.tool.polyline.name");
        case COMPASS -> Text.key("adapt.architect.chalk_line.tool.compass.name");
        case ARC_BOW -> Text.key("adapt.architect.chalk_line.tool.arc_bow.name");
      };
    }

    public Text usageKey() {
      return switch (this) {
        case STRAIGHTEDGE -> Text.key("adapt.architect.chalk_line.tool.straightedge.usage");
        case POLYLINE -> Text.key("adapt.architect.chalk_line.tool.polyline.usage");
        case COMPASS -> Text.key("adapt.architect.chalk_line.tool.compass.usage");
        case ARC_BOW -> Text.key("adapt.architect.chalk_line.tool.arc_bow.usage");
      };
    }

    public static Tool fromId(String id) {
      if (id == null) {
        return null;
      }
      for (Tool tool : values()) {
        if (tool.id.equals(id)) {
          return tool;
        }
      }
      return null;
    }

    public static Tool fromRecipeKey(String recipeKey) {
      if (recipeKey == null) {
        return null;
      }
      for (Tool tool : values()) {
        if (tool.recipeKey.equals(recipeKey)) {
          return tool;
        }
      }
      return null;
    }
  }

  public enum Plane {
    XY,
    XZ,
    YZ;

    public String id() {
      return name().toLowerCase(Locale.ROOT);
    }

    public static Plane fromId(String id) {
      if (id == null) {
        return null;
      }
      try {
        return valueOf(id.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException ignored) {
        return null;
      }
    }

    public static Plane fromFace(BlockFace face) {
      if (face == BlockFace.EAST || face == BlockFace.WEST) {
        return YZ;
      }
      if (face == BlockFace.NORTH || face == BlockFace.SOUTH) {
        return XY;
      }
      return XZ;
    }
  }

  public record Point(int x, int y, int z) {
  }

  public record Plan(UUID worldId, List<Point> points, Plane plane) {
    public Plan {
      points = points == null ? List.of() : List.copyOf(points);
      plane = plane == null ? Plane.XZ : plane;
    }

    public static Plan empty() {
      return new Plan(null, List.of(), Plane.XZ);
    }

    public boolean isEmpty() {
      return worldId == null || points.isEmpty();
    }
  }

  public record WandData(Tool tool, Plan plan) {
  }
}
