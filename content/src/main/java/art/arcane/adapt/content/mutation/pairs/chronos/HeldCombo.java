package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Unarmed, first ability: sneak and click a clock to stop the clock of your Unbroken Combo, so the
 * stacks hold with no grace timer while you walk to the next mob.
 */
public final class HeldCombo extends PairAbility<HeldCombo.Config> {
  private static final Id CUE = Id.adapt("chronos/held_combo");

  private static final long REFRESH_TICKS = 4L;
  private static final String HUD_KEY = "held_combo";
  private final Map<UUID, Long> holds = new ConcurrentHashMap<>();
  private Subscription bound = Subscription.NONE;

  public HeldCombo(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().heldMillisByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, ChronosDeclarations.CLOCK, this::bound);
  }

  @Override
  public void unregister() {
    bound.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.PHYSICAL && BindingRoute.vanilla(player, ChronosDeclarations.CLOCK)
        && player.isSneaking() && RecallKit.holdsClock(player)
        && getActiveLevel(player) > 0 && fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    holds.remove(e.player().uuid());
  }

  private void bound(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    UnbrokenCombo chain = owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    PlayerRef player = use.player();
    if (chain == null || !chain.isEnabled()) {
      return Outcome.MISSED;
    }
    int chainLevel = chain.getActiveLevel(player);
    if (chainLevel <= 0) {
      return Outcome.MISSED;
    }
    long window = chain.getComboWindowMillis(chainLevel);
    long now = System.currentTimeMillis();
    int stacks = chain.combo.stacks(player, window, now);
    if (stacks <= 0) {
      return Outcome.MISSED;
    }
    long until = now + byLevel(getConfig().heldMillisByLevel, use.level());
    holds.put(player.uuid(), until);
    int ticks = (int) Math.max(1L, (until - now) / 50L);
    ChronosFidelity.hud(player, HudWidgets.COUNTER, HUD_KEY, ticks, FxArgs.builder()
        .integer(HudWidgets.COUNT, stacks)
        .flag(HudWidgets.FROZEN, true)
        .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
    ChronosFidelity.hud(player, HudWidgets.CLOSING_ARC, HUD_KEY, ticks, FxArgs.builder()
        .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
    hold(player, chain, chainLevel, until);
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.WAX_ON, 8, 0, 0.3D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private void hold(PlayerRef player, UnbrokenCombo chain, int chainLevel, long until) {
    long now = System.currentTimeMillis();
    Long current = holds.get(player.uuid());
    if (current == null || current != until || !player.isOnline()) {
      return;
    }
    long window = chain.getComboWindowMillis(chainLevel);
    if (now >= until || chain.combo.stacks(player, window, now) <= 0) {
      if (holds.remove(player.uuid(), until) && now < until) {
        ChronosFidelity.endHud(player, HudWidgets.COUNTER, HUD_KEY);
        ChronosFidelity.endHud(player, HudWidgets.CLOSING_ARC, HUD_KEY);
      }
      return;
    }
    chain.combo.hold(player, chain.getMaxStacks(chainLevel), window, now);
    AdaptApi.scheduler().runEntity(player, () -> hold(player, chain, chainLevel, until), REFRESH_TICKS);
  }

  @ConfigDescription("Sneak and click a clock to hold your Unbroken Combo stacks for a while with no grace timer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the combo is held, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values give more time to reach the next mob.")
    long[] heldMillisByLevel = {4_000L, 7_000L, 10_000L};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 20_000L, 20_000L};
    }
  }
}
