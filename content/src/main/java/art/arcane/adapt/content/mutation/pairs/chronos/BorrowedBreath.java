package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Seaborne, third ability: Borrowed Time also defers part of your drowning damage, and whatever of it
 * you still owe when you reach air is forgiven.
 */
public final class BorrowedBreath extends PairAbility<BorrowedBreath.Config> {
  private final Map<UUID, Double> breath = new ConcurrentHashMap<>();

  public BorrowedBreath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    setInterval(1000);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().deferShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.DROWNING || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    ChronosBorrowedTime borrowed = GuardKit.borrowedTime();
    if (borrowed != null && borrowed.deferShare(player) > 0D) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double deferred = e.damage() * byLevel(getConfig().deferShareByLevel, use.level());
    e.setDamage(e.damage() - deferred);
    GuardKit.owe(player, deferred, getConfig().paybackPulses);
    breath.merge(player.uuid(), deferred, Double::sum);
    fx(player.location().add(0D, 1D, 0D), FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .particle(Particles.BUBBLE, 4, 0.2D, 0.3D, 0.2D, 0.02D, 0D);
    return Outcome.INSTANT;
  }

  @Override
  public void onTick() {
    for (UUID id : breath.keySet()) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player == null) {
        breath.remove(id);
        continue;
      }
      AdaptApi.scheduler().runEntity(player, () -> surface(player));
    }
  }

  private void surface(PlayerRef player) {
    if (player.remainingAir() < player.maximumAir()) {
      return;
    }
    Double held = breath.remove(player.uuid());
    if (held != null) {
      GuardKit.forgive(player, Math.min(held, GuardKit.owed(player)));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    breath.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    breath.remove(e.player().uuid());
  }

  @ConfigDescription("Borrowed Time also defers drowning damage, and what is left of it is forgiven when you surface.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each drowning hit deferred at levels 1, 2 and 3.", impact = "Higher values make long dives cheaper.")
    double[] deferShareByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "Borrowed Time pulses the deferred drowning damage is spread over.", impact = "Higher values leave more of it to forgive when you surface.")
    int paybackPulses = 10;
  }
}
