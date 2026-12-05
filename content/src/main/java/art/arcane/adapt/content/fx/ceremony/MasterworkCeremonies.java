package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Transform;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntFunction;

/**
 * Plays the built-in masterwork ceremonies, one at a time per player: a new one ends the player's last. A ceremony is
 * the masterwork figure in the skill's colour ({@link FxPresets#masterworkBurst}) with the skill's own things circling
 * it ({@link EmblemOrbit}). It ends by itself at {@link EmblemOrbit#LENGTH}, and early when its player quits, dies or
 * changes world, or Adapt stops.
 */
public final class MasterworkCeremonies implements MasterworkCeremony {
  public static final MasterworkCeremonies INSTANCE = new MasterworkCeremonies();
  private static final double REACH = 48D;
  private static final Brightness LIT = new Brightness(15, 15);

  private final Map<UUID, Running> live = new ConcurrentHashMap<>();

  private MasterworkCeremonies() {
  }

  @Override
  public void play(Skill<?> skill, PlayerRef player) {
    Loc at = player == null || !player.isOnline() ? null : player.location();
    if (skill == null || at == null || at.world() == null) {
      return;
    }
    end(player.uuid());
    FxPresets.masterworkBurst(skill, player);
    DisplayRig rig = DisplayRig.open(skill, at, REACH, EmblemOrbit.LENGTH + 20, FxKind.AESTHETIC, player,
        (PlayerRef viewer) -> true);
    if (rig == null) {
      return;
    }
    UUID id = player.uuid();
    Running running = new Running(skill, rig);
    live.put(id, running);
    for (int part = 0; part < EmblemOrbit.PARTS; part++) {
      int index = part;
      track(rig, EmblemOrbit.look(skill.getId(), part), (int tick) -> EmblemOrbit.pose(index, tick), EmblemOrbit.LENGTH, EmblemOrbit.STEP);
    }
    rig.reveal();
    rig.later(EmblemOrbit.STRIKE, rig::reveal);
    rig.later(EmblemOrbit.LENGTH, () -> {
      rig.close();
      live.remove(id, running);
    });
  }

  @Override
  public void group(Skill<?> skill, List<Id> icons, PlayerRef player) {
    Loc at = player == null || !player.isOnline() ? null : player.location();
    if (skill == null || icons == null || icons.isEmpty() || at == null || at.world() == null) {
      return;
    }
    end(player.uuid());
    DisplayRig rig = DisplayRig.open(skill, at, REACH, GroupRing.LENGTH + 20, FxKind.AESTHETIC, player,
        (PlayerRef viewer) -> true);
    if (rig == null) {
      return;
    }
    UUID id = player.uuid();
    Running running = new Running(skill, rig);
    live.put(id, running);
    int count = Math.min(icons.size(), GroupRing.MOST);
    for (int part = 0; part < count; part++) {
      int index = part;
      track(rig, icons.get(part), (int tick) -> GroupRing.pose(index, count, tick), GroupRing.LENGTH, GroupRing.STEP);
    }
    rig.reveal();
    rig.later(GroupRing.LENGTH, () -> {
      rig.close();
      live.remove(id, running);
    });
  }

  /** Shows {@code item} on {@code rig} and moves it along {@code pose} every {@code step} ticks until {@code length}. */
  private static void track(DisplayRig rig, Id item, IntFunction<Transform> pose, int length, int step) {
    ItemRef shown = AdaptApi.platform().host().items().create(item, 1);
    ItemDisplayRef part = shown == null || shown.isEmpty() ? null : rig.item(shown, pose.apply(0), Billboard.FIXED, LIT);
    if (part == null) {
      return;
    }
    for (int tick = 0; tick < length; tick += step) {
      int end = Math.min(length, tick + step);
      int ease = end - tick;
      if (tick == 0) {
        rig.pose(part, pose.apply(end), ease);
      } else {
        rig.later(tick, () -> rig.pose(part, pose.apply(end), ease));
      }
    }
  }

  /** Ends the player's ceremony now, removing every part: its own and the masterwork figure's. */
  public void end(UUID player) {
    Running running = live.remove(player);
    if (running != null) {
      running.rig().close();
      DisplayRig.closeAll(running.skill(), player);
    }
  }

  /** Ends every ceremony now. */
  public void endAll() {
    for (UUID player : List.copyOf(live.keySet())) {
      end(player);
    }
  }

  /** Ceremonies running, for tests and diagnostics. */
  public int running() {
    return live.size();
  }

  @Handle
  public void on(PlayerQuitEvent event) {
    end(event.player().uuid());
  }

  @Handle
  public void on(PlayerDeathEvent event) {
    end(event.player().uuid());
  }

  @Handle
  public void on(PlayerChangedWorldEvent event) {
    end(event.player().uuid());
  }

  @Handle
  public void on(AdaptStoppingEvent event) {
    endAll();
  }

  /** A ceremony under way: the skill it is for and the rig of its own parts. */
  private record Running(Skill<?> skill, DisplayRig rig) {
  }
}
