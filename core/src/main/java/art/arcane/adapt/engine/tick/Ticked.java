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

package art.arcane.adapt.engine.tick;

import art.arcane.adapt.engine.world.AdaptComponent;

public interface Ticked extends AdaptComponent {
  default void activateRuntime() {
  }

  default void retick() {
    burst(1);
  }

  default void skip() {
    skip(1);
  }

  void unregister();

  boolean isBursting();

  boolean isSkipping();

  void stopBursting();

  void stopSkipping();

  long getAge();

  void burst(int ticks);

  void skip(int ticks);

  long getLastTick();

  long getInterval();

  void setInterval(long ms);

  void tick();

  default boolean hasTickDemand() {
    return true;
  }

  /** Whether slow periodic work can resume a few ticks apart after a server stall. */
  default boolean staggerAfterStall() {
    return false;
  }

  String getGroup();

  String getTickId();

}
