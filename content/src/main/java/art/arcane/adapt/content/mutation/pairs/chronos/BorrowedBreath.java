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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Seaborne, third ability: Borrowed Time also defers part of your drowning damage, and whatever of it
 * you still owe when you reach air is forgiven.
 */
public final class BorrowedBreath extends PairAbility<BorrowedBreath.Config> {
  private static final Id CUE = Id.adapt("chronos/borrowed_breath");
  private static final String WATER_BAND = "debt_water";
  private static final Rgb WATER = new Rgb(70, 130, 220);

  private final Map<UUID, Double> breath = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextBreath = playerState();

  public BorrowedBreath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    requires(ChronosBorrowedTime.ID);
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

  @LearnerOnly(Actor.VICTIM)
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

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void breathe(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && player.isInWater() && player.remainingAir() <= player.maximumAir() / 2
        && getActiveLevel(player) > 0 && nextBreath.getOrDefault(player.uuid(), 0L) <= System.currentTimeMillis()) {
      ChronosBorrowedTime borrowed = GuardKit.borrowedTime();
      if (borrowed != null && borrowed.deferShare(player) > 0D) {
        fire(player, null, player.location(), false, e);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(PlayerToggleSneakEvent.class) != null) {
      PlayerRef diver = use.player();
      int before = diver.remainingAir();
      int after = Math.min(diver.maximumAir(), before + byLevel(getConfig().airTicksByLevel, use.level()));
      if (after <= before) {
        return Outcome.MISSED;
      }
      diver.setRemainingAir(after);
      nextBreath.put(diver.uuid(), System.currentTimeMillis() + getConfig().breathCooldownMillis);
      HudStatus.cooldown(diver, this, getConfig().breathCooldownMillis);
      cue(diver.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, diver,
          (FxEmitter emitter) -> emitter.particle(Particles.BUBBLE, 4, 0.2D, 0.3D, 0.2D, 0.02D, 0D));
      return Outcome.INSTANT;
    }
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double deferred = e.damage() * byLevel(getConfig().deferShareByLevel, use.level());
    e.setDamage(e.damage() - deferred);
    GuardKit.owe(player, deferred, getConfig().paybackPulses);
    double held = breath.merge(player.uuid(), deferred, Double::sum);
    int ticks = (getConfig().paybackPulses + 1) * 20;
    ChronosFidelity.hourglass(player, WATER_BAND, held / Math.max(1D, player.maxHealth()), false, WATER, ticks);
    ChronosFidelity.hud(player, HudWidgets.AIR_ROW, WATER_BAND, 30, FxArgs.builder()
        .number(HudWidgets.VALUE, 1D - (player.remainingAir() / (double) Math.max(1, player.maximumAir())))
        .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.BUBBLE, 4, 0.2D, 0.3D, 0.2D, 0.02D, 0D));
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
    if (player.isInWater() || player.remainingAir() < player.maximumAir()) {
      return;
    }
    Double held = breath.remove(player.uuid());
    if (held != null) {
      GuardKit.forgive(player, Math.min(held, GuardKit.owed(player)));
      // the forgiven water band drains out of the glass
      ChronosFidelity.hourglass(player, WATER_BAND, held / Math.max(1D, player.maxHealth()), false, WATER, 20);
      ChronosFidelity.endHud(player, HudWidgets.AIR_ROW, WATER_BAND);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    breath.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    if (breath.remove(e.player().uuid()) != null) {
      ChronosFidelity.endHud(e.player(), HudWidgets.HOURGLASS, WATER_BAND);
      ChronosFidelity.endHud(e.player(), HudWidgets.AIR_ROW, WATER_BAND);
    }
  }

  @ConfigDescription("Crouch underwater at half air or less to borrow another breath. Borrowed Time also delays drowning damage and forgives the remaining water debt when you surface.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air ticks recovered by crouching at half air or below.", impact = "Higher values allow a longer dive.")
    int[] airTicksByLevel = {120, 210, 300};
    @ConfigDoc(value = "Milliseconds between voluntary breaths.", impact = "Higher values leave a longer gap between refills without delaying the drowning safeguard.")
    long breathCooldownMillis = 30_000L;
    @ConfigDoc(value = "Share of each drowning hit deferred at levels 1, 2 and 3.", impact = "Higher values make long dives cheaper.")
    double[] deferShareByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "Borrowed Time pulses the deferred drowning damage is spread over.", impact = "Higher values leave more of it to forgive when you surface.")
    int paybackPulses = 10;
  }
}
