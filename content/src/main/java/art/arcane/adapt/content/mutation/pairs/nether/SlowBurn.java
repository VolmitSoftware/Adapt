package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Chronos, third ability: part of the fire and lava damage you take is deferred as Borrowed Time debt,
 * paid back a little at a time, and each Blaze Leech proc pays off one heart of it.
 */
public final class SlowBurn extends LeechAbility<SlowBurn.Config> {
  private static final Id DEBT_DAMAGE = Id.minecraft("generic");
  private final Map<UUID, Double> debts = new ConcurrentHashMap<>();
  /** The payback chain running for each player; a chain whose token was replaced or dropped stops. */
  private final Map<UUID, Object> chains = new ConcurrentHashMap<>();

  public SlowBurn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_sand"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().deferredByLevel, level), 0), 1);
  }

  /** Health the player still owes. */
  double debt(PlayerRef player) {
    return debts.getOrDefault(player.uuid(), 0D);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !NetherBlazeLeech.isFireDamage(e) || e.damage() <= 0D) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    double deferred = e.damage() * byLevel(getConfig().deferredByLevel, level);
    e.setDamage(e.damage() - deferred);
    debts.merge(player.uuid(), deferred, Double::sum);
    if (!chains.containsKey(player.uuid())) {
      arm(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    debts.remove(e.player().uuid());
  }

  /** A player's payback task ends with the session; the debt stays and is paid after they rejoin. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    chains.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    if (debts.containsKey(e.player().uuid())) {
      arm(e.player());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Double owed = debts.get(player.uuid());
    if (owed == null || owed <= 0D) {
      return Outcome.MISSED;
    }
    double left = owed - getConfig().paidPerProc;
    if (left <= 0D) {
      debts.remove(player.uuid());
    } else {
      debts.put(player.uuid(), left);
    }
    ScreenPort screen = ScreenPort.current();
    if (screen.renders(player)) {
      screen.hud(player, HudWidgets.HOURGLASS, FxArgs.builder().number(HudWidgets.VALUE, Math.max(0D, left) / owed)
          .integer(HudWidgets.TICKS, left <= 0D ? 20 : 0).build());
    }
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.ADRENALINE, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, player,
        () -> fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.FUNCTIONAL,
        player).burst(Particles.END_ROD, 5, 0.4D));
    return Outcome.INSTANT;
  }

  private void arm(PlayerRef player) {
    Object chain = new Object();
    chains.put(player.uuid(), chain);
    AdaptApi.scheduler().runEntity(player, () -> payBack(player, chain), getConfig().paybackTicks);
  }

  private void payBack(PlayerRef player, Object chain) {
    if (chains.get(player.uuid()) != chain || !player.isOnline()) {
      return;
    }
    chains.remove(player.uuid());
    Double owed = debts.get(player.uuid());
    if (owed == null || owed <= 0D || player.isDead()) {
      debts.remove(player.uuid());
      return;
    }
    double pay = Math.min(owed, getConfig().paidPerPulse);
    double left = owed - pay;
    if (left <= 0D) {
      debts.remove(player.uuid());
    } else {
      debts.put(player.uuid(), left);
    }
    PeriodicDamage.pulse(player, () -> player.damage(pay, DEBT_DAMAGE));
    if (left > 0D) {
      arm(player);
    }
  }

  @ConfigDescription("Part of the fire and lava damage you take is paid back later, and Blaze Leech pays some off.")
  public static class Config extends LeechAbility.Config {
    @ConfigDoc(value = "Share of fire and lava damage deferred, at levels 1, 2 and 3.", impact = "Higher values push more of the burn later.")
    double[] deferredByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Debt each Blaze Leech proc pays off; 2 is one heart.", impact = "Higher values clear debt faster.")
    double paidPerProc = 2D;
    @ConfigDoc(value = "Debt taken as damage each payback pulse; 2 is one heart.", impact = "Higher values pay debt back faster.")
    double paidPerPulse = 1D;
    @ConfigDoc(value = "Ticks between payback pulses.", impact = "Higher values spread the debt out more.")
    int paybackTicks = 40;
  }
}
