package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.api.fx.ProgressMagic;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps one progression flourish per player and retires its fallback displays on departure. */
public final class MasterworkCeremonies implements MasterworkCeremony {
  public static final MasterworkCeremonies INSTANCE = new MasterworkCeremonies();
  private final Map<UUID, Running> live = new ConcurrentHashMap<>();

  private MasterworkCeremonies() {
  }

  @Override
  public void play(Skill<?> skill, PlayerRef player) {
    celebrate(skill, player, ProgressMagic.MASTERWORK, null);
  }

  @Override
  public void group(Skill<?> skill, List<Id> icons, PlayerRef player) {
    group(skill, null, icons, player);
  }

  @Override
  public void group(Skill<?> skill, Id mastery, List<Id> icons, PlayerRef player) {
    if (icons != null && !icons.isEmpty()) {
      celebrate(skill, player, ProgressMagic.LEVEL_UP, mastery);
    }
  }

  private void celebrate(Skill<?> skill, PlayerRef player, ProgressMagic flourish, Id mastery) {
    Loc at = player == null || !player.isOnline() ? null : player.location();
    if (skill == null || at == null || at.world() == null || !AdaptApi.settings().progressionParticles()
        || !Fx.particlesAllowed(skill, FxKind.AESTHETIC, player)) {
      return;
    }
    UUID id = player.uuid();
    end(id);
    if (flourish == ProgressMagic.MASTERWORK) {
      FxPresets.masterworkBurst(skill, player);
    } else if (mastery != null) {
      FxPresets.masteryBurst(skill, player, mastery);
    } else {
      FxPresets.levelUpBurst(skill, player, 1);
    }
    Running running = new Running(skill);
    live.put(id, running);
    if (!AdaptApi.scheduler().runAt(at, () -> live.remove(id, running), flourish.ticks() + 20)) {
      end(id);
    }
  }

  public void end(UUID player) {
    Running running = live.remove(player);
    if (running != null) {
      DisplayRig.closeAll(running.skill, player);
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

  // Identity distinguishes two purchases of the same skill before the first timer expires.
  private static final class Running {
    final Skill<?> skill;

    Running(Skill<?> skill) {
      this.skill = skill;
    }
  }
}
