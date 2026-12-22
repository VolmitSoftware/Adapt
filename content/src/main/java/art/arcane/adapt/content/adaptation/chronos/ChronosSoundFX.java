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

package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

public final class ChronosSoundFX {
  private static final Id SAND_PLACE = Id.minecraft("block.sand.place");

  private ChronosSoundFX() {
  }

  private static void play(ContentComponent owner, FxKind kind, PlayerRef cause, Loc location, Id sound, float volume,
                           float pitch) {
    if (location == null || location.world() == null) {
      return;
    }
    Loc at = location;
    Runnable playTask = () -> emit(owner, kind, cause, at, sound, volume, pitch);

    if (AdaptApi.scheduler().isRegionized()) {
      AdaptApi.scheduler().runAt(at, playTask);
    } else if (AdaptApi.scheduler().isTickThread()) {
      playTask.run();
    } else {
      AdaptApi.scheduler().runAt(at, playTask);
    }
  }

  private static void playLater(ContentComponent owner, FxKind kind, PlayerRef cause, Loc location, Id sound,
                                float volume, float pitch, int delayTicks) {
    if (location == null || location.world() == null) {
      return;
    }
    Loc at = location;
    Runnable playTask = () -> emit(owner, kind, cause, at, sound, volume, pitch);

    if (!AdaptApi.scheduler().isRegionized() && delayTicks <= 0 && AdaptApi.scheduler().isTickThread()) {
      playTask.run();
      return;
    }

    AdaptApi.scheduler().runAt(at, playTask, Math.max(0, delayTicks));
  }

  private static void playOnPlayer(ContentComponent owner, FxKind kind, PlayerRef player, Id sound, float volume,
                                   float pitch) {
    if (player == null) {
      return;
    }
    Runnable playTask = () -> {
      if (!player.isOnline()) {
        return;
      }
      Loc at = player.location();
      emit(owner, kind, player, at, sound, volume, pitch);
    };

    if (AdaptApi.scheduler().isRegionized() && AdaptApi.scheduler().owns(player)) {
      playTask.run();
    } else if (!AdaptApi.scheduler().isRegionized() && AdaptApi.scheduler().isTickThread()) {
      playTask.run();
    } else {
      AdaptApi.scheduler().runEntity(player, playTask);
    }
  }

  private static void playOnPlayerLater(ContentComponent owner, FxKind kind, PlayerRef player, Id sound, float volume,
                                        float pitch, int delayTicks) {
    if (player == null) {
      return;
    }
    Runnable playTask = () -> {
      if (!player.isOnline()) {
        return;
      }
      Loc at = player.location();
      emit(owner, kind, player, at, sound, volume, pitch);
    };

    if (delayTicks <= 0
        && ((AdaptApi.scheduler().isRegionized() && AdaptApi.scheduler().owns(player))
        || (!AdaptApi.scheduler().isRegionized() && AdaptApi.scheduler().isTickThread()))) {
      playTask.run();
      return;
    }

    AdaptApi.scheduler().runEntity(player, playTask, Math.max(0, delayTicks));
  }

  public static void playClockReject(ContentComponent owner, PlayerRef p) {
    playOnPlayer(owner, FxKind.FUNCTIONAL, p, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.42f, 0.58f);
    playOnPlayer(owner, FxKind.FUNCTIONAL, p, Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.32f, 0.62f);
  }

  public static void playCooldownReady(ContentComponent owner, PlayerRef p) {
    playOnPlayer(owner, FxKind.FUNCTIONAL, p, Sounds.BLOCK_LEVER_CLICK, 0.35f, 1.75f);
    playOnPlayerLater(owner, FxKind.FUNCTIONAL, p, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.28f, 1.93f, 1);
  }

  public static void playBottleUse(ContentComponent owner, PlayerRef p, Loc at, int advanceTicks) {
    float pitch = Math.min(1.95f, 0.8f + (advanceTicks / 175f));
    play(owner, FxKind.AESTHETIC, p, at, Sounds.BLOCK_LEVER_CLICK, 0.55f, pitch);
    play(owner, FxKind.AESTHETIC, p, at, Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.35f, Math.min(2f, pitch + 0.24f));
    playLater(owner, FxKind.AESTHETIC, p, at, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.62f, Math.min(2f, pitch + 0.12f), 2);
  }

  public static void playRewindStart(ContentComponent owner, PlayerRef p) {
    playOnPlayer(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.45f, 0.82f);
    playOnPlayer(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_LEVER_CLICK, 0.5f, 0.75f);
  }

  public static void playRewindStep(ContentComponent owner, PlayerRef p, float progress) {
    float clamped = Math.max(0f, Math.min(1f, progress));
    float pitch = 0.74f + (clamped * 0.95f);
    playOnPlayer(owner, FxKind.AESTHETIC, p, Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.2f, Math.min(2f, pitch + 0.1f));
    playOnPlayer(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_LEVER_CLICK, 0.24f, pitch);
  }

  public static void playRewindFinish(ContentComponent owner, PlayerRef p) {
    // Reverse wind-up + 3 tines with varied tone/volume, all following the caster.
    playOnPlayer(owner, FxKind.AESTHETIC, p, Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.68f, 0.9f);
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.76f, 1.16f, 1);
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.84f, 1.42f, 2);

    // Low tine
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_BELL_RESONATE, 1.70f, 0.78f, 3);
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.88f, 1.28f, 4);

    // Mid tine
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_BELL_RESONATE, 1.44f, 0.98f, 7);
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.80f, 1.5f, 8);

    // High tine + trailing echo
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_BELL_RESONATE, 1.16f, 1.2f, 11);
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.72f, 1.74f, 12);
    playOnPlayerLater(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_BELL_RESONATE, 0.56f, 1.34f, 15);
  }

  public static void playTouchProc(ContentComponent owner, PlayerRef p, Loc target) {
    if (target == null) {
      playOnPlayer(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_LEVER_CLICK, 0.34f, 1.7f);
      playOnPlayer(owner, FxKind.AESTHETIC, p, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.26f, 1.18f);
      return;
    }
    play(owner, FxKind.AESTHETIC, p, target, Sounds.BLOCK_LEVER_CLICK, 0.34f, 1.7f);
    play(owner, FxKind.AESTHETIC, p, target, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.26f, 1.18f);
  }

  public static void playTimeBombArm(ContentComponent owner, PlayerRef p) {
    playOnPlayer(owner, FxKind.FUNCTIONAL, p, Sounds.BLOCK_LEVER_CLICK, 0.46f, 1.35f);
    playOnPlayer(owner, FxKind.FUNCTIONAL, p, Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.35f, 1.1f);
  }

  public static void playTimeBombDetonate(ContentComponent owner, PlayerRef cause, Loc center) {
    play(owner, FxKind.FUNCTIONAL, cause, center, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
    play(owner, FxKind.FUNCTIONAL, cause, center, Sounds.BLOCK_LEVER_CLICK, 0.8f, 0.68f);
    playLater(owner, FxKind.FUNCTIONAL, cause, center, Sounds.BLOCK_BELL_RESONATE, 0.55f, 1.05f, 2);
  }

  /** A field runs out: a last tock and a struck bell. */
  public static void playTimeFieldEnd(ContentComponent owner, PlayerRef cause, Loc center) {
    play(owner, FxKind.FUNCTIONAL, cause, center, Sounds.BLOCK_LEVER_CLICK, 0.6f, 0.7f);
    play(owner, FxKind.FUNCTIONAL, cause, center, Sounds.BLOCK_BELL_USE, 0.35f, 0.6f);
  }

  public static void playTimeFieldTick(ContentComponent owner, PlayerRef cause, Loc center, float pitch) {
    float clamped = Math.max(0.35f, Math.min(2f, pitch));
    play(owner, FxKind.AESTHETIC, cause, center, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.14f, Math.max(0.3f, Math.min(2f, clamped * 0.78f)));
    play(owner, FxKind.AESTHETIC, cause, center, Sounds.BLOCK_LEVER_CLICK, 0.22f, clamped);
    play(owner, FxKind.AESTHETIC, cause, center, Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.15f, Math.min(2f, clamped + 0.18f));
  }

  /** One light sand tick as a layer of a restoration lands, rising a little per layer. */
  public static void playLayerLanded(ContentComponent owner, PlayerRef cause, Loc at, int layer) {
    play(owner, FxKind.AESTHETIC, cause, at, SAND_PLACE, 0.3f, Math.min(1.5f, 1.2f + 0.05f * layer));
  }

  private static void emit(ContentComponent owner, FxKind kind, PlayerRef cause, Loc at, Id sound, float volume,
                           float pitch) {
    Fx.now(owner, at, FxPriority.GAMEPLAY, kind, cause).sound(sound, volume, pitch);
  }
}
