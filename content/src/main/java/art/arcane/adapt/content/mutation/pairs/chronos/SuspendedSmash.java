package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Kinetics, first ability: Pocket Watch slowing no longer costs a mace its fall. The height you had
 * when the slow began is kept, and every moment of hovering adds to the smash.
 */
public final class SuspendedSmash extends PairAbility<SuspendedSmash.Config> {
  private static final long DRIFT_GRACE_MILLIS = 1500L;
  private final Map<UUID, Float> lastFall = new ConcurrentHashMap<>();
  private final Map<UUID, Hover> hovers = new ConcurrentHashMap<>();

  public SuspendedSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keptByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().millisPerBlockByLevel, level), 2), 2);
    statLore(v, Format.f(byLevel(getConfig().maxBonusBlocksByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    if (player.isOnGround()) {
      if (!hovers.isEmpty() || !lastFall.isEmpty()) {
        hovers.remove(id);
        lastFall.remove(id);
      }
      return;
    }
    if (!ItemKinds.isMace(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    if (WatchKit.drifting(player)) {
      Hover hover = hovers.get(id);
      hovers.put(id, hover == null ? new Hover(lastFall.getOrDefault(id, 0F), now, now) : hover.at(now));
      return;
    }
    lastFall.put(id, player.fallDistance());
    Hover hover = hovers.get(id);
    if (hover != null && now - hover.last() > DRIFT_GRACE_MILLIS) {
      hovers.remove(id, hover);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !hovers.containsKey(player.uuid()) || !ItemKinds.isMace(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    Hover hover = hovers.remove(player.uuid());
    if (e == null || hover == null) {
      return Outcome.MISSED;
    }
    double hovered = Math.min(byLevel(getConfig().maxBonusBlocksByLevel, use.level()),
        (hover.last() - hover.since()) / (double) byLevel(getConfig().millisPerBlockByLevel, use.level()));
    double height = (hover.height() * byLevel(getConfig().keptByLevel, use.level())) + hovered;
    double extra = smash(height) - smash(player.fallDistance());
    if (extra <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + extra);
    fx(e.entity().location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .ring(Particles.END_ROD, 1.5D, 12, 0.1D);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hovers.remove(e.player().uuid());
    lastFall.remove(e.player().uuid());
  }

  /** The mace's smash bonus for a fall of {@code blocks}: 4 a block up to 3, 2 a block up to 8, then 1 a block. */
  static double smash(double blocks) {
    if (blocks <= 1.5D) {
      return 0D;
    }
    if (blocks <= 3D) {
      return 4D * blocks;
    }
    if (blocks <= 8D) {
      return 12D + (2D * (blocks - 3D));
    }
    return 22D + (blocks - 8D);
  }

  private record Hover(float height, long since, long last) {
    Hover at(long now) {
      return new Hover(height, since, now);
    }
  }

  @ConfigDescription("Pocket Watch keeps your mace's fall height, and hovering adds to the smash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the fall height kept when the slow begins at levels 1, 2 and 3.", impact = "Higher values keep more of the smash.")
    double[] keptByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Milliseconds of hovering per extra block of smash at levels 1, 2 and 3.", impact = "Lower values build the smash faster.")
    long[] millisPerBlockByLevel = {1000L, 750L, 500L};
    @ConfigDoc(value = "Most extra blocks hovering adds at levels 1, 2 and 3.", impact = "Higher values allow bigger smashes.")
    double[] maxBonusBlocksByLevel = {6D, 9D, 12D};
  }
}
