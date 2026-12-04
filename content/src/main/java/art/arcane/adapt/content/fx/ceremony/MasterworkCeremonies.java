package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Plays the built-in masterwork ceremonies, one at a time per player: a new one ends the player's last. A ceremony
 * ends by itself at {@link Stage#LENGTH}, and early when its player quits, dies or changes world, or Adapt stops.
 */
public final class MasterworkCeremonies implements MasterworkCeremony {
  public static final MasterworkCeremonies INSTANCE = new MasterworkCeremonies();

  private final Map<UUID, Stage> live = new ConcurrentHashMap<>();

  private MasterworkCeremonies() {
  }

  @Override
  public void play(Skill<?> skill, PlayerRef player) {
    Loc at = player == null || !player.isOnline() ? null : player.location();
    if (skill == null || at == null || at.world() == null) {
      return;
    }
    end(player.uuid());
    Stage stage = Stage.open(skill, player, at);
    if (stage == null) {
      return;
    }
    UUID id = player.uuid();
    live.put(id, stage);
    CeremonyScripts.of(skill.getId()).play(stage);
    stage.reveal();
    stage.at(Stage.STRIKE, stage::reveal);
    stage.at(Stage.LENGTH, () -> {
      stage.end();
      live.remove(id, stage);
    });
  }

  /** Ends the player's ceremony now, removing every part. */
  public void end(UUID player) {
    Stage stage = live.remove(player);
    if (stage != null) {
      stage.end();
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
}
