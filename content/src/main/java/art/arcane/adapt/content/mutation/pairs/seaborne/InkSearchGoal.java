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

package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;

/** A monster that lost its target in the ink sweeps its head side to side, searching, until {@code until}. */
final class InkSearchGoal implements AdaptGoal {
  static final Id KEY = Id.adapt("seaborne/ink_search");
  private static final double SWEEP_DEGREES = 70D;
  private static final double STEP_DEGREES = 9D;
  private static final double LOOK_DISTANCE = 4D;

  private final MobRef mob;
  private final long until;
  private double baseYaw;
  private double offset;
  private double step = STEP_DEGREES;

  InkSearchGoal(MobRef mob, long until) {
    this.mob = mob;
    this.until = until;
  }

  @Override
  public Id key() {
    return KEY;
  }

  @Override
  public Set<GoalFlag> flags() {
    return Set.of(GoalFlag.LOOK);
  }

  @Override
  public boolean shouldActivate() {
    return mob.isValid() && !mob.isDead() && System.currentTimeMillis() < until;
  }

  @Override
  public void start() {
    baseYaw = mob.location().yaw();
    offset = 0D;
    step = STEP_DEGREES;
  }

  @Override
  public void tick() {
    offset += step;
    if (Math.abs(offset) >= SWEEP_DEGREES) {
      step = -step;
    }
    double yaw = Math.toRadians(baseYaw + offset);
    Loc eye = mob.location().add(0D, mob.height() * 0.85D, 0D);
    mob.lookAt(eye.add(-Math.sin(yaw) * LOOK_DISTANCE, 0D, Math.cos(yaw) * LOOK_DISTANCE));
  }

  @Override
  public boolean tickEveryTick() {
    return true;
  }
}
