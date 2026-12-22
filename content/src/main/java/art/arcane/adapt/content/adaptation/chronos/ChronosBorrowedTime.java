/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.DamageDeferral;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class ChronosBorrowedTime extends SimpleAdaptation<ChronosBorrowedTime.Config> implements DamageDeferral {
  public static final Id ID = Id.adapt("chronos/borrowed_time");
  private static final DataKey<String> DEBT_STAMP = DataKey.adapt("chronos_borrowed_time_debt", DataCodecs.STRING);
  public static final String DEBT_HUD = "debt";

  private final Set<UUID> runningBack = ConcurrentHashMap.newKeySet();

  private final Map<UUID, Deque<ChronosDebt.DeferredDamage>> deferred = playerState();
  private static final List<PulseSplitter> SPLITTERS = new CopyOnWriteArrayList<>();

  /** Takes part of a repayment pulse elsewhere; returns what the player still takes. */
  @FunctionalInterface
  public interface PulseSplitter {
    double split(PlayerRef player, double damage);
  }

  public final ChronosDebt debt = new ChronosDebt(DEBT_STAMP, deferred, playerState(), new ChronosDebt.Hooks() {
    @Override
    public void pay(PlayerRef player, double damage) {
      double left = splitPulse(player, damage);
      if (left > 0D) {
        applyPlayerDamage(player, left);
      }
    }

    @Override
    public void changed(PlayerRef player) {
      showDebt(player);
    }

    @Override
    public void deferred(PlayerRef player, double amount) {
      addStat(player, "chronos.borrowed-time.damage-deferred", amount);
      xpSilent(player, amount * getConfig().xpPerDeferredDamage, "chronos:borrowed-time");
      emitDeferralFeedback(player);
      showDebt(player);
    }

    @Override
    public void paid(PlayerRef player, double damage, boolean cleared) {
      emitPaybackFeedback(player, damage, cleared);
      showDebt(player);
    }
  });

  public ChronosBorrowedTime() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("soul_sand"));
    setInterval(1000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("soul_sand"))
        .key("challenge_chronos_borrowed_2500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_chronos_borrowed_2500", "chronos.borrowed-time.damage-deferred", 2500, 900);
  }

  @Override
  protected void onRuntimeActivated() {
    debt.start();
  }

  @Override
  public void unregister() {
    debt.stop();
    super.unregister();
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Math.round(getDeferFraction(level) * 100D) + "%", 1);
    statLore(v, TextFormat.YELLOW, "+ ", getConfig().paybackPulses + "s", 2);
    v.addLore(TextFormat.GRAY + "* " + Text.key("adapt.chronos.borrowed_time.lore3").resolve());
  }

  private double getDeferFraction(int level) {
    return Math.min(getConfig().maxDeferFraction,
        getConfig().baseDeferFraction + (Math.max(1, level) * getConfig().deferFractionPerLevel));
  }

  /**
   * Passes every repayment pulse through {@code splitter} before the player is damaged; the splitter returns what the
   * player still takes, never more than it was given.
   */
  public static Subscription onPulse(PulseSplitter splitter) {
    SPLITTERS.add(splitter);
    return () -> SPLITTERS.remove(splitter);
  }

  static double splitPulse(PlayerRef player, double damage) {
    double left = damage;
    for (PulseSplitter splitter : SPLITTERS) {
      if (left <= 0D) {
        break;
      }
      try {
        double kept = splitter.split(player, left);
        if (Double.isFinite(kept)) {
          left = Math.max(0D, Math.min(left, kept));
        }
      } catch (RuntimeException error) {
        AdaptApi.log().error("Borrowed Time pulse splitter failed", error);
      }
    }
    return left;
  }

  /** The share of each hit Borrowed Time defers at {@code level}, 0 below level 1. */
  public double share(PlayerRef player, int level) {
    return level <= 0 ? 0D : getDeferFraction(level);
  }

  /** The share of each hit this player defers right now, 0 when Borrowed Time is not active for them. */
  public double deferShare(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0D : getDeferFraction(level);
  }

  /** The Borrowed Time registered under {@code skill}, or null. */
  public static @Nullable ChronosBorrowedTime of(Skill<?> skill) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof ChronosBorrowedTime borrowed) {
        return borrowed;
      }
    }
    return null;
  }

  /** Clears everything the player owes. */
  public void cancelDebt(PlayerRef player) {
    debt.cancel(player);
    showDebt(player);
  }

  /**
   * Shows what the player owes as the HUD hourglass, draining with the payback pulses, or an empty glass once it is
   * paid. False where the client does not draw it.
   */
  public boolean showDebt(PlayerRef player) {
    Deque<ChronosDebt.DeferredDamage> queue = debt.deferred.get(player.uuid());
    int pulses = 0;
    if (queue != null) {
      for (ChronosDebt.DeferredDamage chunk : queue) {
        pulses = Math.max(pulses, chunk.pulsesRemaining());
      }
    }
    double owed = debt.owed(player.uuid());
    if (owed <= 0D || pulses <= 0) {
      return ChronosFidelity.hourglass(player, DEBT_HUD, 0D, false, ChronosFidelity.CHRONO, 10);
    }
    return ChronosFidelity.hourglass(player, DEBT_HUD, owed / Math.max(1D, player.maxHealth()),
        runningBack.contains(player.uuid()), ChronosFidelity.CHRONO, (pulses + 1) * 20);
  }

  /** Runs the debt hourglass backward while {@code back}, as while stealth holds the payback. */
  public void runBack(PlayerRef player, boolean back) {
    if (back ? runningBack.add(player.uuid()) : runningBack.remove(player.uuid())) {
      showDebt(player);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    debt.quit(e.player());
    runningBack.remove(e.player().uuid());
  }

  @Handle
  public void on(PlayerJoinEvent e) {
    debt.restore(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    debt.cancel(e.player());
    showDebt(e.player());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || e.isCancelled() || debt.isPaying()) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    debt.defer(p, e, getDeferFraction(level), getConfig().minimumDeferDamage, getConfig().paybackPulses);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void finishDamage(EntityDamageEvent e) {
    debt.finish(e);
  }

  /** Masterworked: a melee hit on a slowed or rooted creature forgives one pulse of what the attacker owes. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || !masterworked(p) || !debt.deferred.containsKey(p.uuid()) || target.effect(ChronosTime.slowEffect()) == null
        || getActiveLevel(p) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(p, () -> forgivePulse(p));
  }

  private void forgivePulse(PlayerRef p) {
    Deque<ChronosDebt.DeferredDamage> queue = debt.deferred.get(p.uuid());
    if (queue == null || !p.isOnline()) {
      return;
    }
    double forgiven = ChronosDebt.pendingPulseAmount(queue);
    ChronosDebt.commitDebtPulse(queue);
    boolean cleared = queue.isEmpty();
    if (cleared) {
      debt.cancel(p);
    }
    emitPaybackFeedback(p, forgiven, cleared);
    showDebt(p);
  }

  void emitDeferralFeedback(PlayerRef p) {
    Loc chest = p.location().add(0, 1.0, 0);
    cue(chest, FxCue.of(ChronosCues.DEBT), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p, (FxEmitter cueFx) -> {
      cueFx.particle(Particles.SOUL, 4, 0, 0.1D, 0, 0.2D, 0.01D).sound(Sounds.BLOCK_SCULK_CATALYST_BLOOM, 0.4F, 0.8F);
      ChronosCues.sandRig(this, p.location(), p, 0.3D, 0.8D);
    });
  }

  @Override
  public void onTick() {
    debt.tick();
  }

  void emitPaybackFeedback(PlayerRef player, double damage, boolean cleared) {
    int motes = (int) Math.max(2, Math.min(5, Math.round(damage)));
    float pitch = 0.5F + Math.min(0.9F, (float) (damage * 0.12D));
    cue(player.location().add(0, 1.0, 0), FxCue.of(ChronosCues.DEBT), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.SOUL, motes, 0, 0.1D, 0, 0.2D, 0.02D)
        .sound(Sounds.BLOCK_SAND_STEP, 0.2F, pitch));

    if (cleared && !player.isDead()) {
      cue(player.location().add(0, 1.0, 0), FxCue.of(ChronosCues.DEBT), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> {
            cueFx.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.5F);
            ChronosCues.rodRig(this, player.location(), player, 2.2D);
          });
    }
  }

  @ConfigDescription("Defer a portion of incoming damage, paying it back in small ticks over the following seconds.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base fraction of incoming damage that is deferred.", impact = "Higher values move more damage into the payback window.")
    double baseDeferFraction = 0.1;
    @ConfigDoc(value = "Extra deferred fraction per adaptation level.", impact = "Higher values make leveling defer more damage.")
    double deferFractionPerLevel = 0.06;
    @ConfigDoc(value = "Hard cap on the deferred damage fraction.", impact = "Higher values allow more of each hit to be deferred.")
    double maxDeferFraction = 0.45;
    @ConfigDoc(value = "Minimum final damage required before any deferral happens.", impact = "Higher values skip deferring small hits entirely.")
    double minimumDeferDamage = 1.0;
    @ConfigDoc(value = "Number of one second pulses the deferred damage is paid back over.", impact = "Higher values spread payback thinner over a longer window.")
    int paybackPulses = 10;
    @ConfigDoc(value = "Chronos XP granted per point of damage deferred.", impact = "Higher values make every deferred hit teach more Chronos; 0 disables the reward.")
    double xpPerDeferredDamage = 3;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
