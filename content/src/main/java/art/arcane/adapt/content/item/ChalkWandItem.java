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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class ChalkWandItem {
  public static final Id MATERIAL = Id.minecraft("stick");
  public static final String WAND_LOOK = "chalk-wand";
  public static final String TAPE_LOOK = "measuring-tape";
  private static final DataKey<String> MODE_KEY = DataKey.adapt("architect_chalk_mode", DataCodecs.STRING);
  private static final DataKey<String> LEGACY_TOOL_KEY = DataKey.adapt("architect_chalk_tool", DataCodecs.STRING);
  private static final DataKey<String> TAPE_KEY = DataKey.adapt("architect_measuring_tape", DataCodecs.STRING);
  private static final DataKey<String> WORLD_KEY = DataKey.adapt("architect_chalk_world", DataCodecs.STRING);
  private static final DataKey<int[]> POINTS_KEY = DataKey.adapt("architect_chalk_points", DataCodecs.INT_ARRAY);
  private static final DataKey<String> PLANE_KEY = DataKey.adapt("architect_chalk_plane", DataCodecs.STRING);
  private static final int MAX_CONTROL_POINTS = 32;
  private static final int MAX_HORIZONTAL_COORDINATE = 30_000_000;
  private static final int MAX_VERTICAL_COORDINATE = 4_096;
  private static final CustomItem.Definition<CustomItem.Plain> WAND = registered("chalk/wand");
  private static final CustomItem.Definition<CustomItem.Plain> TAPE = registered("chalk/measuring_tape");
  private static final List<CustomItem.Definition<CustomItem.Plain>> LEGACY = List.of(
      registered("chalk/straightedge"), registered("chalk/polyline"), registered("chalk/compass"),
      registered("chalk/arc_bow"));
  private static final Map<Id, Mode> LEGACY_ITEMS = Map.of(
      LEGACY.get(0).id(), Mode.LINE,
      LEGACY.get(1).id(), Mode.POLYLINE,
      LEGACY.get(2).id(), Mode.CIRCLE,
      LEGACY.get(3).id(), Mode.ARC);
  private static final Map<String, Mode> LEGACY_TOOLS = Map.of(
      "straightedge", Mode.LINE,
      "polyline", Mode.POLYLINE,
      "compass", Mode.CIRCLE,
      "arc_bow", Mode.ARC);

  private ChalkWandItem() {
  }

  /**
   * The registered items modded platforms make in place of marked sticks: the wand, the tape, and the four retired
   * single-shape wands, kept so stacks already in worlds load and turn into the wand when held.
   */
  public static List<CustomItem.Definition<CustomItem.Plain>> items() {
    List<CustomItem.Definition<CustomItem.Plain>> items = new ArrayList<>();
    items.add(WAND);
    items.add(TAPE);
    items.addAll(LEGACY);
    return List.copyOf(items);
  }

  public static ItemRef create(Mode mode) {
    boolean registered = Declarations.registered();
    ItemRef item = registered ? WAND.create(1) : AdaptApi.platform().host().items().create(MATERIAL, 1);
    item.setMaxStackSize(1);
    item.setGlintOverride(true);
    if (!registered) {
      ItemArt.applyLook(item, WAND_LOOK);
    }
    label(item, mode);
    return item;
  }

  public static ItemRef createTape() {
    boolean registered = Declarations.registered();
    ItemRef item = registered ? TAPE.create(1) : AdaptApi.platform().host().items().create(MATERIAL, 1);
    item.setDisplayName(TextFormat.AQUA + Text.key("adapt.architect.chalk_line.tool.tape.name").resolve());
    item.setLore(List.of(TextFormat.GRAY + Text.key("adapt.architect.chalk_line.tool.tape.usage").resolve()));
    item.setMaxStackSize(1);
    item.setGlintOverride(true);
    if (!registered) {
      ItemArt.applyLook(item, TAPE_LOOK);
    }
    item.data().set(TAPE_KEY, "1");
    return item;
  }

  /** Whether {@code item} is a measuring tape. */
  public static boolean isTape(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    return TAPE.id().equals(item.type()) || MATERIAL.equals(item.type()) && item.data().get(TAPE_KEY) != null;
  }

  /** Whether {@code item} is a chalk wand, current or retired, or a measuring tape. */
  public static boolean isChalkItem(ItemRef item) {
    return read(item) != null || isTape(item);
  }

  /** Sets the wand's mode and the name and lore that show it; write the stack back to its slot afterwards. */
  public static void setMode(ItemRef item, Mode mode) {
    if (read(item) != null) {
      label(item, mode);
    }
  }

  private static void label(ItemRef item, Mode mode) {
    item.setDisplayName(TextFormat.AQUA + Text.key("adapt.architect.chalk_line.tool.wand_name")
        .with("mode", mode.nameKey()).resolve());
    item.setLore(List.of(
        TextFormat.GRAY + mode.usageKey().resolve(),
        TextFormat.GRAY + Text.key("adapt.architect.chalk_line.tool.modes").resolve(),
        TextFormat.GRAY + Text.key("adapt.architect.chalk_line.tool.clear").resolve()
    ));
    item.data().remove(LEGACY_TOOL_KEY);
    item.data().set(MODE_KEY, mode.id());
  }

  public static WandData read(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return null;
    }
    Id type = item.type();
    DataHolder data = item.data();
    Mode mode;
    boolean legacy;
    if (LEGACY_ITEMS.containsKey(type)) {
      mode = LEGACY_ITEMS.get(type);
      legacy = true;
    } else if (WAND.id().equals(type) || MATERIAL.equals(type) && data.get(MODE_KEY) != null) {
      Mode stored = Mode.fromId(data.get(MODE_KEY));
      mode = stored == null ? Mode.LINE : stored;
      legacy = false;
    } else if (MATERIAL.equals(type) && data.get(LEGACY_TOOL_KEY) != null) {
      mode = LEGACY_TOOLS.get(data.get(LEGACY_TOOL_KEY));
      legacy = true;
      if (mode == null) {
        return null;
      }
    } else {
      return null;
    }
    return new WandData(mode, readPlan(data), legacy);
  }

  /** The two clicked points a measuring tape holds, or an empty plan; null for anything but a tape. */
  public static Plan readTape(ItemRef item) {
    return isTape(item) ? readPlan(item.data()) : null;
  }

  private static Plan readPlan(DataHolder data) {
    String worldValue = data.get(WORLD_KEY);
    int[] encodedPoints = data.get(POINTS_KEY);
    if (worldValue == null || encodedPoints == null) {
      return Plan.empty();
    }
    UUID worldId = parseWorldId(worldValue);
    List<Point> points = decodePoints(encodedPoints);
    if (worldId == null || points == null || points.isEmpty()) {
      return Plan.empty();
    }
    Plane plane = Plane.fromId(data.get(PLANE_KEY));
    return new Plan(worldId, points, plane == null ? Plane.XZ : plane);
  }

  /**
   * A current wand standing in for a retired single-shape one, same mode and guide; write it back to the slot the old
   * one held. Null for anything but a retired wand.
   */
  public static ItemRef upgrade(ItemRef item) {
    WandData wand = read(item);
    if (wand == null || !wand.legacy()) {
      return null;
    }
    ItemRef upgraded = create(wand.mode());
    writePlan(upgraded, wand.plan());
    return upgraded;
  }

  /** Writes the plan onto the stack; write the stack back to its slot afterwards. */
  public static boolean writePlan(ItemRef item, Plan plan) {
    if (item == null || plan == null || read(item) == null && !isTape(item)) {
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

  private static CustomItem.Definition<CustomItem.Plain> registered(String path) {
    return CustomItem.builder(Id.adapt(path), MATERIAL).maxStackSize(1).allow(VanillaUse.USE).build();
  }

  /** The chalk wand's shapes, in the order swapping hands steps through them. */
  public enum Mode {
    LINE("line", 1, 2),
    POLYLINE("polyline", 1, 0),
    CIRCLE("circle", 2, 2),
    ARC("arc", 2, 3),
    SPHERE("sphere", 2, 2),
    CUBE("cube", 2, 2);

    private final String id;
    private final int requiredLevel;
    private final int maxPoints;

    Mode(String id, int requiredLevel, int maxPoints) {
      this.id = id;
      this.requiredLevel = requiredLevel;
      this.maxPoints = maxPoints;
    }

    public String id() {
      return id;
    }

    public int requiredLevel() {
      return requiredLevel;
    }

    /** The most control points a guide of this mode holds; 0 for a polyline, bounded by config instead. */
    public int maxPoints() {
      return maxPoints;
    }

    public Text nameKey() {
      return Text.key("adapt.architect.chalk_line.mode." + id + ".name");
    }

    public Text usageKey() {
      return Text.key("adapt.architect.chalk_line.mode." + id + ".usage");
    }

    /** The next mode at or below {@code level}, stepping {@code step} (+1 or -1) and wrapping; this one when none. */
    public Mode cycle(int step, int level) {
      Mode[] modes = values();
      for (int offset = 1; offset < modes.length; offset++) {
        Mode next = modes[Math.floorMod(ordinal() + (offset * step), modes.length)];
        if (level >= next.requiredLevel) {
          return next;
        }
      }
      return this;
    }

    public static Mode fromId(String id) {
      if (id == null) {
        return null;
      }
      for (Mode mode : values()) {
        if (mode.id.equals(id)) {
          return mode;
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

  public record WandData(Mode mode, Plan plan, boolean legacy) {
  }
}
