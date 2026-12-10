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
import art.arcane.adapt.api.content.DeathSave;
import art.arcane.adapt.api.content.DeathSaveSlot;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.motion.RideTracker;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

public class ChronosHourglassGuard extends SimpleAdaptation<ChronosHourglassGuard.Config> implements DeathSave {
  public static final Id ID = Id.adapt("chronos/hourglass_guard");
  public static final DeathSaveSlot DEATH_SAVE = DeathSaveSlot.of(Id.adapt("chronos_hourglass_guard"));
  public static final Id SLOWNESS = Id.minecraft("slowness");
  public static final PlayerPreference<CommonPreferences.Toggle> CLOCK_SOUNDS = CommonPreferences.toggle("clock-sounds", Text.key("adapt.chronos.preferences.chronoshourglassguard.clock-sounds"), CommonPreferences.Toggle.ON);

  /** Ticks after the masterworked rewind lands at which the thread is drawn home, and the arrival after it. */
  private static final int REWIND_THREAD_TICK = 3;
  private static final int REWIND_ARRIVE_TICK = 6;

  private final ChronosHourglass hourglass = new ChronosHourglass(this, playerState());
  private final Map<UUID, Long> cooldownReadyNotify = playerState();
  private final ChronosRecallHistory history = new ChronosRecallHistory(playerState(), playerState());
  private final RideTracker rides = new RideTracker(playerState(), (EntityRef vehicle) -> true,
      (PlayerRef rider, EntityRef vehicle, double distance) -> capture(rider));
  private final ChronosRewindJump jump = new ChronosRewindJump(playerState());

  public ChronosHourglassGuard() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("totem_of_undying"));
    setInterval(1000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("totem_of_undying"))
        .key("challenge_chronos_hourglass_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_chronos_hourglass_10", "chronos.hourglass-guard.saves", 10, 800);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CommonPreferences.DEATH_SAVE_PRIORITY, CLOCK_SOUNDS);
  }


  @Override
  public int defaultOrder() {
    return 1;
  }

  @Override
  public boolean protectsFromDamage(EntityDamageEvent event) {
    return event.entity() instanceof PlayerRef player
        && hourglass.isInvulnerable(player.uuid(), System.currentTimeMillis());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, (getConfig().invulnerabilityMillis / 1000D) + "s", 1);
    statLore(v, TextFormat.RED, "* ", Format.duration(getCooldownMillis(level), 1), 2);
    v.addLore(TextFormat.GRAY + "* " + Text.key("adapt.chronos.hourglass_guard.lore3").resolve());
  }

  private long getCooldownMillis(int level) {
    return Math.max(getConfig().minimumCooldownMillis,
        getConfig().baseCooldownMillis - (Math.max(1, level) * getConfig().cooldownReductionPerLevelMillis));
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    hourglass.forget(id);
    cooldownReadyNotify.remove(id);
    history.forget(id);
    jump.forget(id);
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    if (!masterworked) {
      history.forget(player.uuid());
    }
  }

  /** Masterworked: the trail a killing blow rewinds along. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    capture(e.player());
  }

  /** Bukkit fires no move event for a passenger of a living mount they do not steer, so the tick samples rides. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityMountEvent e) {
    if (e.entity() instanceof PlayerRef p && hasActiveAdaptation(p)) {
      rides.mounted(p, e.mount());
    }
  }

  private void capture(PlayerRef p) {
    if (masterworked(p) && !jump.pending(p.uuid()) && getActiveLevel(p) > 0) {
      history.capture(p, getConfig().masterworkSnapshotIntervalMillis, getConfig().masterworkRewindMillis + 2000L);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef p = e.player();
    if (e.to() != null && masterworked(p) && !jump.pending(p.uuid()) && getActiveLevel(p) > 0) {
      history.reset(p, e.to());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    tryPreventDeath(e);
  }

  public void tryPreventDeath(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p)) {
      return;
    }

    UUID id = p.uuid();
    long now = System.currentTimeMillis();
    if (hourglass.isInvulnerable(id, now)) {
      e.setCancelled(true);
      return;
    }

    if (p.health() - e.finalDamage() > 0D) {
      return;
    }

    if (!ChronosHourglassGuard.DEATH_SAVE.isReady(p, now)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    long cooldownMillis = getCooldownMillis(level);
    if (!ChronosHourglassGuard.DEATH_SAVE.activate(p, now, cooldownMillis)) {
      return;
    }
    boolean rewound = masterworked(p) && rewindFromDeath(p, e, cooldownMillis, now);
    if (!rewound) {
      hourglass.save(p, e, new ChronosHourglass.Save(getConfig().survivalHealth, getConfig().invulnerabilityMillis,
          cooldownMillis, getConfig().enemySlowRadius, getConfig().enemySlowTicks, getConfig().enemySlowAmplifier), now);
    }
    ChronosFidelity.hourglass(p, "guard", 0D, true, ChronosFidelity.CHRONO,
        (int) Math.min(Integer.MAX_VALUE, cooldownMillis / 50L));
    BorrowedHours.saved(this, p);

    if (!rewound && clockSounds(p)) {
      ChronosSoundFX.playRewindFinish(this, p);
    }

    cooldownReadyNotify.put(id, now > Long.MAX_VALUE - cooldownMillis ? Long.MAX_VALUE : now + cooldownMillis);
    addStat(p, "chronos.hourglass-guard.saves", 1);
    xp(p, p.location(), getConfig().xpOnSave + (level * getConfig().xpPerLevel));
  }

  /**
   * Masterworked: the killing blow is undone by a rewind to where the player stood a few seconds earlier, with the
   * save's invulnerability and slow kept; false without a trail to rewind along.
   */
  private boolean rewindFromDeath(PlayerRef p, EntityDamageEvent e, long cooldownMillis, long now) {
    ChronosRecallHistory.Snapshot snapshot = history.find(p, getConfig().masterworkRewindMillis);
    if (snapshot == null) {
      return false;
    }
    double savedHealth = Math.max(0.5D, Math.min(p.health(), p.maxHealth() * getConfig().masterworkSaveHealthShare));
    hourglass.hold(p, e, new ChronosHourglass.Save(savedHealth, getConfig().invulnerabilityMillis, cooldownMillis,
        getConfig().enemySlowRadius, getConfig().enemySlowTicks, getConfig().enemySlowAmplifier), now);
    flipFx(this, p);
    Loc deathSpot = p.location();
    jump.start(p, snapshot, savedHealth,
        (PlayerRef rewoundPlayer, Loc departure, Loc destination) -> rewound(rewoundPlayer, deathSpot, destination));
    return true;
  }

  /**
   * The rewind has landed: Borrowed Time's debt is wiped, glass breaks, the shards implode on the death
   * spot, the thread draws home and the arrival burst and closing shell meet the player.
   */
  private void rewound(PlayerRef p, Loc deathSpot, Loc destination) {
    ChronosBorrowedTime borrowed = ChronosBorrowedTime.of(getSkill());
    if (borrowed != null) {
      borrowed.cancelDebt(p);
    }
    history.reset(p, p.location());
    Fx.sound(this, p, p.location(), Sounds.BLOCK_GLASS_BREAK, 1F, 0.55F, FxKind.AESTHETIC);
    FxTimeline.at(this, deathSpot, FxKind.AESTHETIC, p)
        .duration(REWIND_THREAD_TICK + 1)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(48)
        .frame((FxEmitter f, int tick, double progress) -> {
          if (tick == 0) {
            f.particle(Particles.REVERSE_PORTAL, 16, 0, 1.0D, 0, 0.5D, 0.04D);
            ChronosCues.shatterRig(this, deathSpot, p, 2.4D, 0.2D);
          } else if (tick == REWIND_THREAD_TICK) {
            ChronosRewind.departFx(this, p, deathSpot, destination);
          }
        })
        .start();
    AdaptApi.scheduler().runEntity(p, () -> {
      if (p.isOnline() && !p.isDead()) {
        ChronosRewind.arriveFx(this, p);
        closingFx(this, p);
      }
    }, REWIND_ARRIVE_TICK);
  }

  private boolean clockSounds(PlayerRef p) {
    return getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS);
  }

  /** Moves the ready chime and the cooldown glyph to the death-save deadline's new {@code untilMillis}. */
  public void deadlineMoved(UUID id, long untilMillis) {
    cooldownReadyNotify.computeIfPresent(id, (UUID key, Long at) -> untilMillis);
    ChronosHourglass.retime(id, untilMillis);
  }

  /** The flash, bell and closing dome of a save. */
  public static void saveFx(Adaptation<?> owner, PlayerRef p) {
    if (!flipFx(owner, p)) {
      closingFx(owner, p);
    }
  }

  /** The flipped hourglass, flash and bell of a save; true when the HUD hourglass shows the flip. */
  private static boolean flipFx(Adaptation<?> owner, PlayerRef p) {
    Loc saveCenter = p.location();
    FxAttach hourglass = FxAttach.NONE;
    if (ScreenPort.current().renders(p)) {
      hourglass = Fx.attach(owner, p, new FxCue(ChronosCues.HOURGLASS,
          FxArgs.builder().flag("flip", true).build()), FxKind.AESTHETIC, p);
      AdaptApi.scheduler().runEntity(p, hourglass::end, 40);
    }
    ChronosCues.play(owner, saveCenter, ChronosCues.HOURGLASS, FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.FLASH, 1, 0, 1.0D, 0, 0, 0)
        .sound(Sounds.BLOCK_BELL_USE, 0.7F, 0.5F));
    return hourglass.active();
  }

  /** The sand-glass shell drawing in round the player, with the totem flash inside it. */
  private static void closingFx(Adaptation<?> owner, PlayerRef p) {
    ChronosCues.closingRig(owner, p.location().add(0D, 1D, 0D), p, 2.6D);
    FxTimeline.follow(owner, p, FxKind.AESTHETIC, p)
        .duration(6)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(48)
        .frame((f, tick, progress) -> {
          if (tick == 4) {
            f.particle(Particles.TOTEM, 8, 0, 1.0D, 0, 0.25D, 0.05D);
          }
        })
        .start();
  }

  public static void slowFx(Adaptation<?> owner, LivingRef target, PlayerRef cause) {
    ChronosCues.play(owner, target.location(), ChronosCues.HOURGLASS, FxPriority.COMBAT, FxKind.AESTHETIC, cause,
        (FxEmitter cueFx) -> cueFx.particle(Particles.END_ROD, 2, 0, 0.15D, 0, 0.5D, 0));
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    hourglass.prune(now);
    rides.tick(this::withPlayerThread);

    if (!cooldownReadyNotify.isEmpty()) {
      for (UUID id : cooldownReadyNotify.keySet()) {
        PlayerRef p = AdaptApi.platform().host().player(id);
        if (p == null) {
          cooldownReadyNotify.remove(id);
          continue;
        }

        if (cooldownReadyNotify.getOrDefault(id, Long.MAX_VALUE) <= now && cooldownReadyNotify.remove(id) != null) {
          AdaptApi.scheduler().runEntity(p, () -> {
            if (!p.isOnline()) {
              return;
            }
            FxPresets.readyPing(this, p);
            if ((getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS))) {
              ChronosSoundFX.playCooldownReady(this, p);
            }
          });
        }
      }
    }
  }

  @ConfigDescription("A killing blow instead leaves you at half a heart, granting brief invulnerability and slowing nearby enemies, on a long cooldown.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Play Clock Sounds for the Chronos Hourglass Guard adaptation.", impact = "True enables this behavior and false disables it.")
    boolean playClockSounds = true;
    @ConfigDoc(value = "Health the player is left with after a save.", impact = "Higher values leave the player healthier after cheating death.")
    double survivalHealth = 1.0;
    @ConfigDoc(value = "Invulnerability window in milliseconds after a save.", impact = "Higher values protect the player longer after a save.")
    long invulnerabilityMillis = 2000;
    @ConfigDoc(value = "Base cooldown in milliseconds between saves.", impact = "Higher values force longer waits between saves.")
    long baseCooldownMillis = 480000;
    @ConfigDoc(value = "Cooldown reduction in milliseconds per adaptation level.", impact = "Higher values make leveling shorten the cooldown faster.")
    long cooldownReductionPerLevelMillis = 60000;
    @ConfigDoc(value = "Lowest possible cooldown in milliseconds regardless of level.", impact = "Higher values keep a floor under cooldown reduction.")
    long minimumCooldownMillis = 180000;
    @ConfigDoc(value = "Radius in blocks for the slow applied to nearby enemies on save.", impact = "Higher values slow enemies from further away up to the hard 12-block radius limit.")
    double enemySlowRadius = 5;
    @ConfigDoc(value = "Duration in ticks of the slow applied to nearby enemies.", impact = "Higher values keep enemies slowed longer.")
    int enemySlowTicks = 50;
    @ConfigDoc(value = "Slowness amplifier applied to nearby enemies on save.", impact = "Higher values slow enemies more severely.")
    int enemySlowAmplifier = 2;
    @ConfigDoc(value = "Masterworked: how far back a killing blow rewinds you, in milliseconds.", impact = "Higher values rewind further from the fight.")
    long masterworkRewindMillis = 4000;
    @ConfigDoc(value = "Masterworked: milliseconds between two recorded positions on the rewind trail.", impact = "Lower values land the rewind more precisely at more cost.")
    int masterworkSnapshotIntervalMillis = 100;
    @ConfigDoc(value = "Masterworked: most health the rewind leaves, as a share of maximum health; never more than you had before the blow.", impact = "Higher values leave you healthier after the rewind.")
    double masterworkSaveHealthShare = 0.5;
    @ConfigDoc(value = "XP granted when a save triggers.", impact = "Higher values grant more skill XP per save.")
    double xpOnSave = 60;
    @ConfigDoc(value = "Extra XP granted per adaptation level on save.", impact = "Higher values scale save XP with level faster.")
    double xpPerLevel = 10;

    public Config() {
      baseCost = 7;
      costFactor = 0.7;
      maxLevel = 3;
      initialCost = 6;
    }
  }

  public static boolean isOwnPet(LivingRef target, UUID playerId) {
    if (!target.has(EntityTrait.TAMEABLE)) {
      return false;
    }
    UUID tameOwner = target.tameOwner();
    return tameOwner != null && playerId.equals(tameOwner);
  }

  static final class HourglassWorkBudget {
    private final int limit;
    private final long windowMillis;
    private final LongSupplier clock;
    private long windowStartedAt = Long.MIN_VALUE;
    private int acquired;

    HourglassWorkBudget(int limit, long windowMillis, LongSupplier clock) {
      this.limit = Math.max(1, limit);
      this.windowMillis = Math.max(1L, windowMillis);
      this.clock = clock;
    }

    synchronized int reserve(int requested) {
      long now = clock.getAsLong();
      if (windowStartedAt == Long.MIN_VALUE || now < windowStartedAt || now - windowStartedAt >= windowMillis) {
        windowStartedAt = now;
        acquired = 0;
      }
      int granted = Math.min(Math.max(0, requested), limit - acquired);
      acquired += granted;
      return granted;
    }
  }
}
