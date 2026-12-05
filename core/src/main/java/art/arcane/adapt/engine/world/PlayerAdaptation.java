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

package art.arcane.adapt.engine.world;

import art.arcane.volmlib.util.collection.KMap;
import lombok.Getter;
import lombok.Setter;

import java.util.TreeSet;

@Getter
@Setter
public class PlayerAdaptation {
  public static final String REGION_GRANTED_KEY = "regionGranted";

  private final KMap<String, Object> storage = new KMap<>();
  private String id;
  private volatile int level;
  /**
   * What levels 1 to {@link #level} cost at the adaptation's own prices: an unlearn's refund, kept with the entry so
   * an orphan refund stays exact after the adaptation's provider is gone.
   */
  private long knowledge;
  /** Levels given without paying (admin, API or debug-mode learns); unlearning them refunds nothing. Null when none. */
  private TreeSet<Integer> grantedLevels;
  /**
   * Levels a masterwork group gave: the ones its masterwork raised the adaptation to and the ones another member paid
   * for. Undoing the masterwork takes them back. Null when none.
   */
  private TreeSet<Integer> groupLevels;

  public boolean isGroupLevel(int level) {
    return groupLevels != null && groupLevels.contains(level);
  }

  /** Marks levels {@code fromLevel + 1} to {@code toLevel} as given by a masterwork group, or as the adaptation's own. */
  public void markGroup(int fromLevel, int toLevel, boolean group) {
    for (int level = fromLevel + 1; level <= toLevel; level++) {
      if (group) {
        if (groupLevels == null) {
          groupLevels = new TreeSet<>();
        }
        groupLevels.add(level);
      } else if (groupLevels != null) {
        groupLevels.remove(level);
      }
    }
    if (groupLevels != null && groupLevels.isEmpty()) {
      groupLevels = null;
    }
  }

  public boolean isGrantedLevel(int level) {
    return grantedLevels != null && grantedLevels.contains(level);
  }

  /** Marks levels {@code fromLevel + 1} to {@code toLevel} as granted or as paid. */
  public void markGranted(int fromLevel, int toLevel, boolean granted) {
    for (int level = fromLevel + 1; level <= toLevel; level++) {
      if (granted) {
        if (grantedLevels == null) {
          grantedLevels = new TreeSet<>();
        }
        grantedLevels.add(level);
      } else if (grantedLevels != null) {
        grantedLevels.remove(level);
      }
    }
    if (grantedLevels != null && grantedLevels.isEmpty()) {
      grantedLevels = null;
    }
  }

  public boolean isRegionGranted() {
    Object marker = storage.get(REGION_GRANTED_KEY);
    if (marker instanceof Boolean flag) {
      return flag;
    }

    return marker instanceof String text && Boolean.parseBoolean(text);
  }

  public void setRegionGranted(boolean regionGranted) {
    if (regionGranted) {
      storage.put(REGION_GRANTED_KEY, Boolean.TRUE);
      return;
    }

    storage.remove(REGION_GRANTED_KEY);
  }
}
