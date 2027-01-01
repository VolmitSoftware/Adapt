package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosPocketWatch;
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
  private static final Id CUE = Id.adapt("chronos/suspended_smash");

  private static final long DRIFT_GRACE_MILLIS = 1500L;
  private static final long METER_MILLIS = 250L;
  private static final String HUD_KEY = "suspended_smash";
  private final Map<UUID, Float> lastFall = new ConcurrentHashMap<>();
  private final Map<UUID, Hover> hovers = new ConcurrentHashMap<>();
  private final Map<UUID, Long> meterShown = new ConcurrentHashMap<>();

  public SuspendedSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(ChronosPocketWatch.ID);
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
      if (!meterShown.isEmpty() && meterShown.remove(id) != null) {
        ChronosFidelity.endHud(player, HudWidgets.METER, HUD_KEY);
      }
      return;
    }
    if (!ItemKinds.isMace(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    if (WatchKit.drifting(player)) {
      Hover hover = hovers.get(id);
      Hover next = hover == null ? new Hover(lastFall.getOrDefault(id, 0F), now, now) : hover.at(now);
      hovers.put(id, next);
      showMeter(player, next, now);
      return;
    }
    lastFall.put(id, player.fallDistance());
    Hover hover = hovers.get(id);
    if (hover != null && now - hover.last() > DRIFT_GRACE_MILLIS) {
      hovers.remove(id, hover);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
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
    if (meterShown.remove(player.uuid()) != null) {
      ChronosFidelity.endHud(player, HudWidgets.METER, HUD_KEY);
    }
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
    ShockPort.current().shock(e.entity().location(), new ShockSpec(Math.min(8D, 1.5D + (height / 4D)),
        Math.min(1.5D, 0.3D + (height / 20D)), 10, player));
    cue(e.entity().location(), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) ->
        ChronosCues.sandRig(this, e.entity().location(), player, 0.5D, 2.2D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hovers.remove(e.player().uuid());
    lastFall.remove(e.player().uuid());
    meterShown.remove(e.player().uuid());
  }

  /** The kept height so far as a HUD charge meter, refreshed a few times a second while hovering. */
  private void showMeter(PlayerRef player, Hover hover, long now) {
    if (!ScreenPort.current().renders(player)) {
      return;
    }
    Long shown = meterShown.get(player.uuid());
    if (shown != null && now - shown < METER_MILLIS) {
      return;
    }
    meterShown.put(player.uuid(), now);
    int level = getActiveLevel(player);
    double kept = hover.height() * byLevel(getConfig().keptByLevel, level);
    double bonus = byLevel(getConfig().maxBonusBlocksByLevel, level);
    double height = kept + Math.min(bonus,
        (hover.last() - hover.since()) / (double) byLevel(getConfig().millisPerBlockByLevel, level));
    ChronosFidelity.hud(player, HudWidgets.METER, HUD_KEY, 40, FxArgs.builder()
        .number(HudWidgets.VALUE, height / Math.max(1D, kept + bonus))
        .text(HudWidgets.LABEL, Format.f(height, 1))
        .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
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
