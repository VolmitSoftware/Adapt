package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Stealth, second ability: while Shadowmeld or Umbral Form hides you, Borrowed Time stops collecting
 * its payback pulses and the debt shrinks every second.
 */
public final class HiddenDebt extends PairAbility<HiddenDebt.Config> {
  private static final Id CUE = Id.adapt("chronos/hidden_debt");

  private final Set<UUID> hiding = ConcurrentHashMap.newKeySet();

  public HiddenDebt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
    setInterval(1000);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().decayShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !hidden(player)
        || getActiveLevel(player) <= 0 || !GuardKit.paying()) {
      return;
    }
    e.setCancelled(true);
    GuardKit.owe(player, e.damage(), 1);
  }

  @Override
  public void onTick() {
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      UUID id = player.uuid();
      if (!hidden(player)) {
        if (hiding.remove(id)) {
          AdaptApi.scheduler().runEntity(player, () -> runBack(player, false));
        }
        continue;
      }
      AdaptApi.scheduler().runEntity(player, () -> pulse(player));
    }
  }

  private void pulse(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || GuardKit.owed(player) <= 0D) {
      if (hiding.remove(player.uuid())) {
        runBack(player, false);
      }
      return;
    }
    if (hiding.contains(player.uuid())) {
      shrink(player, level);
    } else {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (shrink(player, use.level()) <= 0D) {
      return Outcome.MISSED;
    }
    hiding.add(player.uuid());
    runBack(player, true);
    return Outcome.INSTANT;
  }

  /** The HUD debt hourglass runs backward while the player stays hidden. */
  private static void runBack(PlayerRef player, boolean back) {
    ChronosBorrowedTime borrowed = GuardKit.borrowedTime();
    if (borrowed != null) {
      borrowed.runBack(player, back);
    }
  }

  private double shrink(PlayerRef player, int level) {
    double shrunk = GuardKit.forgive(player, GuardKit.owed(player) * byLevel(getConfig().decayShareByLevel, level));
    if (shrunk > 0D) {
      cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> cueFx
          .particle(Particles.SMOKE, 2, 0.2D, 0.3D, 0.2D, 0.01D, 0D));
    }
    return shrunk;
  }

  /** Melded by Shadowmeld, or sneaking unseen in Umbral Form, which fuses Shadowmeld once Stealth is mutated. */
  private static boolean hidden(PlayerRef player) {
    if (StealthShadowmeld.isMelded(player)) {
      return true;
    }
    UmbralForm umbral = PairAbility.owned(UmbralForm.ID, UmbralForm.class);
    return umbral != null && umbral.isEnabled() && player.isSneaking() && player.isInvisible()
        && umbral.getActiveLevel(player) > 0;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hiding.remove(e.player().uuid());
  }

  @ConfigDescription("While Shadowmeld or Umbral Form hides you, Borrowed Time stops collecting and the debt shrinks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the debt that fades each second while hidden at levels 1, 2 and 3.", impact = "Higher values clear the debt faster.")
    double[] decayShareByLevel = {0.05D, 0.1D, 0.15D};
  }
}
