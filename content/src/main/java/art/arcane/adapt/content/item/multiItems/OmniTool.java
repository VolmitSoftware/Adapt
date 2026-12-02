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

package art.arcane.adapt.content.item.multiItems;

import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ToolRule;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Tools merged into one stack. Where the game has per-stack tool rules the shown tool also mines with every merged
 * tool's speed and drops, so digging needs no swap: the model turns to the matching tool in place.
 */
public class OmniTool implements MultiItem {
  private static final DataKey<Boolean> RULED = DataKey.adapt("omnitool-ruled", DataCodecs.BOOLEAN);
  private static final List<String> KINDS = List.of("pickaxe", "axe", "shovel", "hoe");

  @Override
  public boolean supportsItem(ItemRef item) {
    return true;
  }

  @Override
  public String getKey() {
    return "omnitool";
  }

  @Override
  public List<String> tagLore(ItemRef item, List<ItemRef> otherItems) {
    List<String> lore = new ArrayList<>();
    lore.add(Text.key("adapt.items.omni_tool.count").withMarkup("count", String.valueOf(otherItems.size() + 1)).resolve());
    lore.add("-> " + displayName(item));

    for (ItemRef i : otherItems) {
      lore.add("-  " + displayName(i));
    }

    return lore;
  }

  static String displayName(ItemRef item) {
    return Format.capitalizeWords(item.type().legacyName().toLowerCase().replaceAll("\\Q_\\E", " "));
  }

  public ItemRef nextPickaxe(ItemRef item) {
    return nextMatching(item, (ItemRef i) -> i.type().legacyName().endsWith("_PICKAXE"));
  }

  public ItemRef nextAxe(ItemRef item) {
    return nextMatching(item, (ItemRef i) -> i.type().legacyName().endsWith("_AXE"));
  }

  public ItemRef nextSword(ItemRef item) {
    return nextMatching(item, (ItemRef i) -> i.type().legacyName().endsWith("_SWORD"));
  }

  public ItemRef nextShovel(ItemRef item) {
    return nextMatching(item, (ItemRef i) -> i.type().legacyName().endsWith("_SHOVEL"));
  }

  public ItemRef nextHoe(ItemRef item) {
    return nextMatching(item, (ItemRef i) -> i.type().legacyName().endsWith("_HOE"));
  }

  public ItemRef nextFnS(ItemRef item) {
    return nextMatching(item, (ItemRef i) -> i.type().legacyName().endsWith("FLINT_AND_STEEL"));
  }

  @Override
  public void setItems(ItemRef multi, List<ItemRef> itemStacks) {
    MultiItem.super.setItems(multi, itemStacks);
    List<ItemRef> parts = new ArrayList<>();
    parts.add(multi);
    parts.addAll(itemStacks);
    if (multi.setTool(rules(parts), 1.0F)) {
      multi.data().set(RULED, true);
    }
  }

  @Override
  public ItemRef switchTo(ItemRef multi, int index) {
    Optional<int[]> slots = ExcavationDeclarations.OMNI_SLOTS.read(multi);
    ItemRef next = MultiItem.super.switchTo(multi, index);
    slots.ifPresent((int[] value) -> ExcavationDeclarations.OMNI_SLOTS.write(next, value));
    return next;
  }

  @Override
  public ItemRef getRealItem(ItemRef multi) {
    ItemRef real = MultiItem.super.getRealItem(multi);
    if (real.data().has(RULED)) {
      real.data().remove(RULED);
      real.setTool(List.of(), 1.0F);
      real.setItemModel(null);
    }
    ExcavationDeclarations.OMNI_SLOTS.remove(real);
    return real;
  }

  /** Whether the stack mines with every merged tool's rules, so a dig needs no swap. */
  public boolean ruled(ItemRef multi) {
    return isMultiItem(multi) && Boolean.TRUE.equals(multi.data().get(RULED));
  }

  /**
   * Shows the merged tool of {@code kind} ({@code pickaxe}, {@code axe}, {@code shovel}, {@code hoe}) in place;
   * false when it already shows or none is merged.
   */
  public boolean show(ItemRef multi, String kind) {
    Id shown = multi.itemModel();
    Id wanted = null;
    if (!kindOf(multi.type()).equals(kind)) {
      for (ItemRef part : getItems(multi)) {
        if (kindOf(part.type()).equals(kind)) {
          wanted = part.type();
          break;
        }
      }
      if (wanted == null) {
        return false;
      }
    }
    if (wanted == null ? shown == null || shown.equals(multi.type()) : wanted.equals(shown)) {
      return false;
    }
    multi.setItemModel(wanted);
    Id now = multi.itemModel();
    return wanted == null ? now == null || now.equals(multi.type()) : wanted.equals(now);
  }

  /** The tool rules of every merged digging tool, the best tier of each kind first denying what it cannot drop. */
  static List<ToolRule> rules(List<ItemRef> parts) {
    Map<String, Id> best = new LinkedHashMap<>();
    for (ItemRef part : parts) {
      String kind = kindOf(part.type());
      if (KINDS.contains(kind)) {
        Id held = best.get(kind);
        if (held == null || rank(part.type()) > rank(held)) {
          best.put(kind, part.type());
        }
      }
    }
    List<ToolRule> rules = new ArrayList<>();
    Id pick = best.get("pickaxe");
    if (pick != null) {
      String tier = tier(pick).equals("golden") ? "gold" : tier(pick);
      rules.add(ToolRule.deniesDrops(Id.minecraft("incorrect_for_" + tier + "_tool")));
    }
    for (Map.Entry<String, Id> entry : best.entrySet()) {
      rules.add(ToolRule.minesAndDrops(Id.minecraft("mineable/" + entry.getKey()), speed(entry.getValue())));
    }
    return rules;
  }

  static String kindOf(Id type) {
    String path = type.path();
    int split = path.lastIndexOf('_');
    return split < 0 ? "" : path.substring(split + 1);
  }

  private static String tier(Id type) {
    String path = type.path();
    int split = path.lastIndexOf('_');
    return split < 0 ? "wooden" : path.substring(0, split);
  }

  private static int rank(Id type) {
    return switch (tier(type)) {
      case "stone" -> 1;
      case "copper" -> 2;
      case "iron" -> 3;
      case "diamond" -> 4;
      case "netherite" -> 5;
      default -> 0;
    };
  }

  private static float speed(Id type) {
    return switch (tier(type)) {
      case "stone" -> 4.0F;
      case "copper" -> 5.0F;
      case "iron" -> 6.0F;
      case "diamond" -> 8.0F;
      case "netherite" -> 9.0F;
      case "golden" -> 12.0F;
      default -> 2.0F;
    };
  }

  /** The slot bar for the tooltip: used, base room and extra room. */
  public static void slots(ItemRef multi, int used, int base, int extra) {
    ExcavationDeclarations.OMNI_SLOTS.write(multi, new int[] {used, base, extra});
  }
}
