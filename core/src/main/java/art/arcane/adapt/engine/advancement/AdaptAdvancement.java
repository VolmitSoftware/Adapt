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

package art.arcane.adapt.engine.advancement;

import art.arcane.adapt.engine.platform.EngineAdvancementNode;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.protocol.ToastKind;
import art.arcane.adapt.client.server.hud.ClientToasts;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.localization.AdaptKeys;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementNode;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.CustomModel;
import art.arcane.volmlib.util.localization.MessageKey;
import art.arcane.volmlib.util.localization.TextKey;
import lombok.Builder;
import lombok.Data;
import lombok.Singular;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Builder
@Data
public class AdaptAdvancement {
  private static final String MISSING_TITLE = "MISSING TITLE";
  private static final Pattern PADDED_FRAME = Pattern.compile("^((?:\u00a7.)*)\\[\\s{2,}(.*?)(?:\u00a7.)*\\s{2,}]$");
  private static final String MISSING_DESCRIPTION = "MISSING DESCRIPTION";
  /** The columns and rows of advancements the advancement window shows without scrolling. */
  private static final int WINDOW_COLUMNS = 8;
  private static final int WINDOW_ROWS = 4;
  /** The size of one cell on screen, in pixels. */
  private static final double CELL_WIDTH = 28D;
  private static final double CELL_HEIGHT = 27D;
  private static final Comparator<double[]> NEAREST = Comparator.<double[]>comparingDouble(distances -> distances[0])
      .thenComparingDouble(distances -> distances[1]);

  private String background;
  @Builder.Default
  private Id icon = Id.minecraft("emerald");
  @Builder.Default
  private CustomModel model = null;
  /** The icon a client with native toasts draws, null for {@link #icon} and {@link #model}. */
  @Builder.Default
  private IconRef clientIcon = null;
  @Builder.Default
  private String title = MISSING_TITLE;
  @Builder.Default
  private String description = MISSING_DESCRIPTION;
  /** The line under this advancement's client toast, null for its description. */
  @Builder.Default
  private String toastBody = null;
  @Builder.Default
  private AdvancementFrame frame = AdvancementFrame.TASK;
  @Builder.Default
  private boolean toast = false;
  @Builder.Default
  private boolean announce = false;
  @Builder.Default
  private AdvancementVisibility visibility = AdvancementVisibility.VANILLA;
  @Builder.Default
  private String key = "root";
  /** The message key under which an unset title and description are looked up, null for {@code adapt.advancement.<key>}. */
  @Builder.Default
  private String textKey = null;
  @Singular
  private List<AdaptAdvancement> children;

  private static final String SKILL_KEY = "skill/";
  private static final String ADAPTATION_KEY = "adaptation/";
  private static final String CONTENT_KEY = "content/";

  /** The advancement id the platform host registers for a key: {@code adapt:<key>}. */
  public static Id advancementId(String key) {
    return Id.adapt(key);
  }

  /** The key of a skill's advancement, {@code skill/<namespace>/<path>}. */
  public static String skillKey(Id skill) {
    return SKILL_KEY + skill.namespace() + "/" + skill.path();
  }

  /** The key of an adaptation's advancement, {@code adaptation/<namespace>/<path>}. */
  public static String adaptationKey(Id adaptation) {
    return ADAPTATION_KEY + adaptation.namespace() + "/" + adaptation.path();
  }

  /**
   * The key of an advancement that the content with id {@code owner} declared as {@code key}: {@code key} itself for
   * built-in content, {@code content/<namespace>/<key>} for any other namespace, so two addons never share one.
   */
  public static String contentKey(Id owner, String key) {
    return Id.ADAPT.equals(owner.namespace()) ? key : CONTENT_KEY + owner.namespace() + "/" + key;
  }

  /** Whether {@code key} is a {@link #skillKey}, the root of a skill's tab. */
  public static boolean isSkillKey(String key) {
    return key != null && key.startsWith(SKILL_KEY);
  }

  /** The adaptation an {@link #adaptationKey} names, or null for any other key. */
  public static Id adaptationOfKey(String key) {
    return key != null && key.startsWith(ADAPTATION_KEY) ? contentOfKey(key.substring(ADAPTATION_KEY.length())) : null;
  }

  private static Id contentOfKey(String rest) {
    int slash = rest.indexOf('/');
    return slash <= 0 ? null : Id.tryParse(rest.substring(0, slash) + ":" + rest.substring(slash + 1));
  }

  /** This advancement as the root of a tab tree, laid out the same way as the UltimateAdvancementAPI tabs. */
  public AdvancementNode toNode() {
    if (background == null) {
      throw new IllegalArgumentException("Background cannot be null");
    }
    return toNode(layoutPositions(), Id.parse(background));
  }

  private AdvancementNode toNode(Map<AdaptAdvancement, LayoutPosition> positions, Id rootBackground) {
    List<AdvancementNode> childNodes = new ArrayList<>();
    if (children != null) {
      for (AdaptAdvancement child : children) {
        childNodes.add(child.toNode(positions, null));
      }
    }

    LayoutPosition position = positions.get(this);
    return new EngineAdvancementNode(advancementId(getKey()), iconItem(), resolveTitle(), resolveDescription(),
        getFrame(), toast, announce, getVisibility(), position.x(), position.y(), 1,
        rootBackground, childNodes);
  }

  /**
   * The toast a client with native toasts shows for this advancement instead of the vanilla popup, in the look of
   * {@code skill} (empty for none).
   */
  ServerFrame.Toast clientToast(String skill) {
    return ClientToasts.toast(toastKind(getKey(), getFrame()),
        clientIcon != null ? clientIcon : ClientToasts.icon(getIcon(), getModel()),
        toastTitle(resolveTitle()), toastBody != null ? toastBody : resolveDescription(), skill);
  }

  /** Drops the padded bracket frame that centres a title in the vanilla advancement tab; a toast has its own frame. */
  static String toastTitle(String title) {
    return PADDED_FRAME.matcher(title).replaceAll("$1$2");
  }

  static ToastKind toastKind(String key, AdvancementFrame frame) {
    if (frame == AdvancementFrame.CHALLENGE) {
      return ToastKind.CHALLENGE;
    }
    if (isSkillKey(key)) {
      return ToastKind.DISCOVERY;
    }
    if (key.startsWith(ADAPTATION_KEY)) {
      return ToastKind.UNLOCK;
    }
    return ToastKind.GENERIC;
  }

  private ItemRef iconItem() {
    CustomModel customModel = getModel();
    return customModel != null
        ? customModel.toItemStack()
        : AdaptCore.platform().host().items().create(getIcon());
  }

  /**
   * Where each advancement of this tab sits. The tab is a lattice of cells the size of one advancement, of which the
   * advancement window shows {@link #WINDOW_COLUMNS} by {@link #WINDOW_ROWS} without scrolling. The root sits in the
   * middle of that window and its children take the cells nearest to it, in order around it, so a tab whose
   * advancements past the first level are still hidden fits the window. Every deeper advancement takes the free cell
   * nearest to its parent.
   */
  Map<AdaptAdvancement, LayoutPosition> layoutPositions() {
    Map<AdaptAdvancement, LayoutPosition> positions = new IdentityHashMap<>();
    LayoutPosition centre = new LayoutPosition((WINDOW_COLUMNS - 1) / 2F, (WINDOW_ROWS - 1) / 2F);
    positions.put(this, centre);
    Set<LayoutCell> taken = new HashSet<>();
    for (int column = WINDOW_COLUMNS / 2 - 1; column <= WINDOW_COLUMNS / 2; column++) {
      for (int row = WINDOW_ROWS / 2 - 1; row <= WINDOW_ROWS / 2; row++) {
        taken.add(new LayoutCell(column, row));
      }
    }

    List<AdaptAdvancement> level = children == null ? List.of() : children;
    List<LayoutCell> ring = ring(level.size(), centre);
    for (int index = 0; index < level.size(); index++) {
      taken.add(ring.get(index));
      positions.put(level.get(index), ring.get(index).position());
    }
    while (!level.isEmpty()) {
      level = placeChildren(level, positions, taken, centre);
    }
    return fromOrigin(positions);
  }

  /** {@code positions} moved so the leftmost is at x 0 and the topmost at y 0; a tab takes no negative position. */
  private static Map<AdaptAdvancement, LayoutPosition> fromOrigin(Map<AdaptAdvancement, LayoutPosition> positions) {
    float left = Float.MAX_VALUE;
    float top = Float.MAX_VALUE;
    for (LayoutPosition position : positions.values()) {
      left = Math.min(left, position.x());
      top = Math.min(top, position.y());
    }
    Map<AdaptAdvancement, LayoutPosition> moved = new IdentityHashMap<>();
    for (Map.Entry<AdaptAdvancement, LayoutPosition> entry : positions.entrySet()) {
      moved.put(entry.getKey(), new LayoutPosition(entry.getValue().x() - left, entry.getValue().y() - top));
    }
    return moved;
  }

  /** The {@code count} cells of the window's rows nearest to {@code centre}, in order around it. */
  private static List<LayoutCell> ring(int count, LayoutPosition centre) {
    List<LayoutCell> cells = new ArrayList<>();
    int reach = WINDOW_COLUMNS / 2 + count;
    for (int column = WINDOW_COLUMNS / 2 - reach; column < WINDOW_COLUMNS / 2 + reach; column++) {
      for (int row = 0; row < WINDOW_ROWS; row++) {
        LayoutCell cell = new LayoutCell(column, row);
        if (!cell.covers(centre)) {
          cells.add(cell);
        }
      }
    }
    cells.sort(Comparator.comparingDouble((LayoutCell cell) -> cell.windowDistance(centre))
        .thenComparingInt(LayoutCell::row).thenComparingInt(LayoutCell::column));
    List<LayoutCell> ring = new ArrayList<>(cells.subList(0, count));
    ring.sort(Comparator.comparingDouble((LayoutCell cell) -> cell.angle(centre)));
    return ring;
  }

  /**
   * Places the children of every advancement in {@code parents}, one child of each parent in turn so no parent takes
   * all the cells near its neighbours, and returns the children placed.
   */
  private static List<AdaptAdvancement> placeChildren(List<AdaptAdvancement> parents,
                                                      Map<AdaptAdvancement, LayoutPosition> positions,
                                                      Set<LayoutCell> taken, LayoutPosition centre) {
    List<AdaptAdvancement> placed = new ArrayList<>();
    boolean more = true;
    for (int turn = 0; more; turn++) {
      more = false;
      for (AdaptAdvancement parent : parents) {
        List<AdaptAdvancement> children = parent.children == null ? List.of() : parent.children;
        if (turn >= children.size()) {
          continue;
        }
        more = true;
        LayoutCell cell = nearestFree(positions.get(parent), taken, centre);
        taken.add(cell);
        positions.put(children.get(turn), cell.position());
        placed.add(children.get(turn));
      }
    }
    return placed;
  }

  /** The free cell nearest to {@code from}; of equally near cells, the one farther from {@code centre}. */
  private static LayoutCell nearestFree(LayoutPosition from, Set<LayoutCell> taken, LayoutPosition centre) {
    int column = Math.round(from.x());
    int row = Math.round(from.y());
    LayoutCell best = null;
    int found = Integer.MAX_VALUE;
    for (int reach = 1; reach <= found; reach++) {
      for (int dx = -reach; dx <= reach; dx++) {
        for (int dy = -reach; dy <= reach; dy++) {
          if (Math.max(Math.abs(dx), Math.abs(dy)) != reach) {
            continue;
          }
          LayoutCell cell = new LayoutCell(column + dx, row + dy);
          if (taken.contains(cell)) {
            continue;
          }
          if (best == null || NEAREST.compare(cell.distances(from, centre), best.distances(from, centre)) < 0) {
            best = cell;
          }
        }
      }
      if (best != null && found == Integer.MAX_VALUE) {
        found = reach + 1;
      }
    }
    return best;
  }

  private String resolveTitle() {
    if (title != null && !title.equals(MISSING_TITLE)) {
      return title;
    }

    String localized = localizedOrNull(lookupKey() + ".title");
    if (localized != null) {
      return localized;
    }

    return title == null ? MISSING_TITLE : title;
  }

  private String resolveDescription() {
    if (description != null && !description.equals(MISSING_DESCRIPTION)) {
      return description;
    }

    String localized = localizedOrNull(lookupKey() + ".description");
    if (localized != null) {
      return localized;
    }

    return description == null ? MISSING_DESCRIPTION : description;
  }

  private String lookupKey() {
    return textKey != null ? textKey : AdaptKeys.id("advancement." + key);
  }

  private static String localizedOrNull(String localizationKey) {
    MessageKey messageKey = AdaptLanguage.declared(localizationKey);
    if (!(messageKey instanceof TextKey textKey)) {
      return null;
    }
    return AdaptLanguage.text(textKey);
  }

  record LayoutPosition(float x, float y) {
  }

  /** One cell of the tab's lattice. */
  private record LayoutCell(int column, int row) {
    private LayoutPosition position() {
      return new LayoutPosition(column, row);
    }

    private boolean covers(LayoutPosition position) {
      return Math.abs(column - position.x()) < 1F && Math.abs(row - position.y()) < 1F;
    }

    /** The distance to {@code position} in a measure under which the window's edges are all equally far. */
    private double windowDistance(LayoutPosition position) {
      return Math.hypot((column - position.x()) / WINDOW_COLUMNS, (row - position.y()) / WINDOW_ROWS);
    }

    /** The direction from {@code position}, 0 at the left and growing clockwise on screen. */
    private double angle(LayoutPosition position) {
      return Math.atan2(position.y() - row, position.x() - column);
    }

    /** The distance to {@code from} on screen, then the negated distance to {@code centre}. */
    private double[] distances(LayoutPosition from, LayoutPosition centre) {
      return new double[]{
          Math.hypot((column - from.x()) * CELL_WIDTH, (row - from.y()) * CELL_HEIGHT),
          -Math.hypot((column - centre.x()) * CELL_WIDTH, (row - centre.y()) * CELL_HEIGHT)
      };
    }
  }
}
