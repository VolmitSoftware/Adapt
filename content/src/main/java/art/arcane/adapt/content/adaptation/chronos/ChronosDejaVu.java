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
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ChronosDejaVu extends SimpleAdaptation<ChronosDejaVu.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  public static final Id ID = Id.adapt("chronos/deja_vu");
  private static final Map<UUID, Long> SKIPPED = new ConcurrentHashMap<>();
  private final Map<UUID, DamageMemory> memory = playerState();
  private final Cooldowns fxCooldown = cooldowns();

  /** Borrowed Hours: until when every damage type counts as familiar for each player. */
  private final Map<UUID, Long> everything = playerState();

  public ChronosDejaVu() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("item_frame"));
    setInterval(60000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("item_frame"))
        .key("challenge_chronos_deja_vu_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_chronos_deja_vu_500", "chronos.deja-vu.damage-absorbed", 500, 700);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Math.round(getReductionFraction(level) * 100D) + "%", 1);
    statLore(v, TextFormat.YELLOW, "+ ", Format.duration(getConfig().memoryWindowMillis, 1), 2);
    v.addLore(TextFormat.GRAY + "* " + Text.key("adapt.chronos.deja_vu.lore3").resolve());
  }

  public double getReductionFraction(int level) {
    return Math.min(getConfig().maxReductionFraction,
        getConfig().baseReductionFraction + (Math.max(1, level) * getConfig().reductionFractionPerLevel));
  }

  /** Borrowed Hours: every damage type counts as familiar for {@code p} for the configured time. */
  void rememberEverything(PlayerRef p) {
    everything.put(p.uuid(), System.currentTimeMillis() + Math.max(0L, getConfig().masteryBorrowedHoursMemoryMillis));
  }

  /** The values the Borrowed Hours text names. */
  public Map<String, String> borrowedHoursValues() {
    return Map.of("time", Format.duration((double) Math.max(0L, getConfig().masteryBorrowedHoursMemoryMillis), 0));
  }

  /** Whether a hit of {@code cause} counts as familiar for the player at {@code now}. */
  public boolean remembers(PlayerRef player, DamageCause cause, long now) {
    DamageMemory previous = memory.get(player.uuid());
    return previous != null && previous.cause() == cause && now - previous.timestamp() <= getConfig().memoryWindowMillis
        || everything.getOrDefault(player.uuid(), 0L) > now;
  }

  /** Deja Vu takes nothing off this hit; the hit is still remembered. Call before HIGHEST. */
  public static void skip(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      SKIPPED.put(player.uuid(), e.dispatchId());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }
    boolean skipped = SKIPPED.remove(p.uuid(), e.dispatchId());

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    DamageCause cause = e.cause();
    long now = System.currentTimeMillis();
    DamageMemory previous = memory.put(p.uuid(), new DamageMemory(cause, now));
    boolean familiar = previous != null && previous.cause() == cause && now - previous.timestamp() <= getConfig().memoryWindowMillis
        || everything.getOrDefault(p.uuid(), 0L) > now;
    if (!familiar || skipped) {
      if (!skipped && (previous == null || previous.cause() != cause)) {
        cue(p, FxCue.of(ChronosCues.DEJAVU), FxPriority.AMBIENT, FxKind.AESTHETIC, p,
            (FxEmitter cueFx) -> cueFx.dustBurst(1, 0.1D, 0.7F));
      }
      return;
    }

    double fraction = getReductionFraction(level);
    if (fraction <= 0D) {
      return;
    }

    double absorbed = e.finalDamage() * fraction;
    if (absorbed <= 0D) {
      return;
    }

    e.setDamage(Math.max(0D, e.damage() * (1D - fraction)));
    if (!e.isCancelled() && masterworked(p)) {
      slowSource(p, e);
    }

    addStat(p, "chronos.deja-vu.damage-absorbed", absorbed);
    xpSilent(p, absorbed * getConfig().xpPerAbsorbedDamage, "chronos:deja-vu");

    if (fxCooldown.isReady(p.uuid(), getConfig().fxCooldownMillis)) {
      fxCooldown.mark(p.uuid());
      ChronosFidelity.layer(p, ChronosFidelity.DOUBLE_LAYER, 1, ChronosFidelity.CHRONO, 6);
      Loc echo = p.location().add(0, 1, 0);
      cue(echo, FxCue.of(ChronosCues.DEJAVU), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter cueFx) -> {
        cueFx.particle(Particles.ENCHANT, 2, 0, 0.4D, 0, 0.35D, 0.01D)
            .chord(Sounds.BLOCK_BEACON_AMBIENT, 0.3F, 1.4F, Sounds.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.25F, 1.2F);
        ChronosCues.marksRig(this, echo, FxKind.AESTHETIC, p, 0.5D, 1.0D);
      });
    }
  }

  /** Masterworked: the mob behind a familiar hit is slowed, as if time caught on it. */
  private void slowSource(PlayerRef p, EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent byEntity)) {
      return;
    }
    EntityRef damager = byEntity.damager() instanceof ProjectileRef projectile ? projectile.shooter() : byEntity.damager();
    if (!(damager instanceof LivingRef mob) || damager instanceof PlayerRef || !canPVE(p, mob.location())) {
      return;
    }
    int ticks = getConfig().masterworkSlowTicks;
    int amplifier = getConfig().masterworkSlowAmplifier;
    AdaptApi.scheduler().runEntity(mob, () -> {
      if (!mob.isValid() || mob.isDead()) {
        return;
      }
      if (!ChronosTime.slow(mob, ticks, amplifier)) {
        mob.addEffect(EffectInstance.of(SLOWNESS, ticks, amplifier).withAmbient(true));
      }
      ChronosHourglassGuard.slowFx(this, mob, p);
    });
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    long window = getConfig().memoryWindowMillis;
    memory.entrySet().removeIf(entry -> now - entry.getValue().timestamp() > window);
  }

  @ConfigDescription("Remember the last source of pain; taking the same kind of damage again shortly after hurts less.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Masterworked: ticks the mob behind a familiar hit stays slowed.", impact = "Higher values slow it longer.")
    int masterworkSlowTicks = 40;
    @ConfigDoc(value = "Masterworked: Slowness amplifier on that mob.", impact = "Higher values slow it more.")
    int masterworkSlowAmplifier = 1;
    @ConfigDoc(value = "Window in milliseconds during which a repeated damage cause counts as familiar.", impact = "Higher values keep the damage memory alive longer between hits.")
    long memoryWindowMillis = 8000;
    @ConfigDoc(value = "Mastery Borrowed Hours: milliseconds after an Hourglass Guard save during which every damage type counts as familiar.", impact = "Higher values keep the wider protection longer after a save.")
    long masteryBorrowedHoursMemoryMillis = 10000;
    @ConfigDoc(value = "Base fraction of repeated damage that is absorbed.", impact = "Higher values reduce familiar damage more before level scaling.")
    double baseReductionFraction = 0.15;
    @ConfigDoc(value = "Extra absorbed fraction per adaptation level.", impact = "Higher values make leveling reduce familiar damage faster.")
    double reductionFractionPerLevel = 0.09;
    @ConfigDoc(value = "Hard cap on the absorbed damage fraction.", impact = "Higher values allow more of a familiar hit to be absorbed.")
    double maxReductionFraction = 0.6;
    @ConfigDoc(value = "XP granted per point of absorbed damage.", impact = "Higher values grant more skill XP from familiar hits.")
    double xpPerAbsorbedDamage = 0.8;
    @ConfigDoc(value = "Minimum milliseconds between familiar-hit effect emissions.", impact = "Higher values replay the deja vu effects less often during rapid repeated damage.")
    long fxCooldownMillis = 1500;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }

  private record DamageMemory(DamageCause cause, long timestamp) {
  }
}
