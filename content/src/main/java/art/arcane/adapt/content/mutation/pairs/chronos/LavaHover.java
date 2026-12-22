package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosDriftKernel;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosPocketWatch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Nether, second ability: Pocket Watch over lava holds you in place instead of only slowing the fall,
 * once per airtime, long enough to throw a block or turn back.
 */
public final class LavaHover extends PairAbility<LavaHover.Config> {
  private static final Id CUE = Id.adapt("chronos/lava_hover");

  private static final Set<Id> HEAT = Set.of(Id.minecraft("lava"), Id.minecraft("magma_block"),
      Id.minecraft("fire"), Id.minecraft("soul_fire"));
  private static final String HUD_KEY = "lava_hover";
  private final Map<UUID, Long> hoverUntil = new ConcurrentHashMap<>();

  public LavaHover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    requires(ChronosPocketWatch.ID);
    ChronosPocketWatch.contribute(Id.adapt("chronos/lava_hover"), ChronosDriftKernel.HOVER, (PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level > 0 && !player.isOnGround() && overHeat(player.location())
          ? byLevel(getConfig().hoverMillisByLevel, level) / 50D : 0D;
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hoverMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (player.isOnGround()) {
      if (!hoverUntil.isEmpty()) {
        Long landed = hoverUntil.remove(player.uuid());
        if (landed != null && landed > System.currentTimeMillis()) {
          ChronosFidelity.endHud(player, HudWidgets.HOURGLASS, HUD_KEY);
        }
      }
      return;
    }
    Long until = hoverUntil.get(player.uuid());
    if (until != null) {
      if (until > System.currentTimeMillis() && WatchKit.drifting(player)) {
        hold(player);
      }
      return;
    }
    if (getActiveLevel(player) > 0 && WatchKit.drifting(player) && overHeat(player.location())) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().hoverMillisByLevel, use.level());
    hoverUntil.put(player.uuid(), System.currentTimeMillis() + millis);
    hold(player);
    ChronosFidelity.hourglass(player, HUD_KEY, 1D, false, ChronosFidelity.CHRONO, (int) (millis / 50L));
    cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) ->
        ChronosCues.clockRig(this, player.location(), player, 0.8D, 18));
    return Outcome.lasting(player, (int) (millis / 50L));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hoverUntil.remove(e.player().uuid());
  }

  private static void hold(PlayerRef player) {
    Vec3 velocity = player.velocity();
    if (velocity.y() < 0D) {
      player.setVelocity(velocity.withY(0D));
    }
    player.setFallDistance(0F);
  }

  private boolean overHeat(Loc at) {
    for (int depth = 1; depth <= getConfig().lavaDepth && at.blockY() - depth >= at.world().minHeight(); depth++) {
      Id below = at.world().blockAt(at.blockX(), at.blockY() - depth, at.blockZ()).type();
      if (HEAT.contains(below)) {
        return true;
      }
      if (!below.path().endsWith("air")) {
        return false;
      }
    }
    return false;
  }

  @ConfigDescription("Pocket Watch holds you above lava, magma and open flames for up to five seconds, keeping your sideways motion so you can reach the bank.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you hang over lava at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time to act.")
    long[] hoverMillisByLevel = {2000L, 3500L, 5000L};
    @ConfigDoc(value = "How many blocks below you lava may be.", impact = "Higher values catch lava from higher up.")
    int lavaDepth = 6;
  }
}
