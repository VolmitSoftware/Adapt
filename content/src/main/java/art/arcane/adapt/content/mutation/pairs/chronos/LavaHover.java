package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Nether, second ability: Pocket Watch over lava holds you in place instead of only slowing the fall,
 * once per airtime, long enough to throw a block or turn back.
 */
public final class LavaHover extends PairAbility<LavaHover.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private final Map<UUID, Long> hoverUntil = new ConcurrentHashMap<>();

  public LavaHover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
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
        hoverUntil.remove(player.uuid());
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
    if (getActiveLevel(player) > 0 && WatchKit.drifting(player) && overLava(player.location())) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().hoverMillisByLevel, use.level());
    hoverUntil.put(player.uuid(), System.currentTimeMillis() + millis);
    hold(player);
    fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .ring(Particles.END_ROD, 0.8D, 10, 0.05D);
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

  private boolean overLava(Loc at) {
    for (int depth = 1; depth <= getConfig().lavaDepth; depth++) {
      Id below = at.world().blockAt(at.blockX(), at.blockY() - depth, at.blockZ()).type();
      if (LAVA.equals(below)) {
        return true;
      }
      if (!below.path().endsWith("air")) {
        return false;
      }
    }
    return false;
  }

  @ConfigDescription("Pocket Watch over lava lets you hang in place for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you hang over lava at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time to act.")
    long[] hoverMillisByLevel = {1000L, 2000L, 3000L};
    @ConfigDoc(value = "How many blocks below you lava may be.", impact = "Higher values catch lava from higher up.")
    int lavaDepth = 6;
  }
}
