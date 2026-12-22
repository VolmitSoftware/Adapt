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

package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TragoulCurseOfFrailty extends SimpleAdaptation<TragoulCurseOfFrailty.Config> {
  public static final Id ID = Id.adapt("tragoul/curse_of_frailty");
  private static final Rgb FRAILTY_GREEN = new Rgb(90, 120, 40);
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int MAX_ATTACKER_COOLDOWNS = 16_384;
  private static final double MAX_OUTGOING_CUT = 0.9D;
  private static final double MAX_INCOMING_BONUS = 1D;
  private static final Map<UUID, Frailty> FRAILTIES = new ConcurrentHashMap<>();
  private final Map<UUID, Long> attackerCooldowns = new ConcurrentHashMap<>();

  public TragoulCurseOfFrailty() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("fermented_spider_eye"));
    setInterval(5000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("fermented_spider_eye"))
        .key("challenge_tragoul_frailty_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("wither_skeleton_skull"))
            .key("challenge_tragoul_frailty_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_tragoul_frailty_100", "tragoul.curse-of-frailty.curses-applied", 100, 400);
    registerMilestone("challenge_tragoul_frailty_1k", "tragoul.curse-of-frailty.curses-applied", 1000, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.tragoul.curse_of_frailty.lore1").resolve());
    statLore(v, Format.duration(getCurseDurationTicks(level) * 50D, 1), 2);
    if (getLevelPercent(level) >= getConfig().slownessUnlockPercent) {
      v.addLore(TextFormat.YELLOW + Text.key("adapt.tragoul.curse_of_frailty.lore3").resolve());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    LivingRef attacker = null;
    EntityRef damager = e.damager();
    if (damager instanceof LivingRef living) {
      attacker = living;
    } else if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter) {
      attacker = shooter;
    }

    if (attacker == null || attacker.uuid().equals(p.uuid())) {
      return;
    }

    LivingRef target = attacker;
    long now = System.currentTimeMillis();
    withAdaptedPlayer(p, () -> prepareCurseOwnerOwned(p, target, now));
  }

  private void prepareCurseOwnerOwned(PlayerRef player, LivingRef target, long now) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }

    UUID targetId = target.uuid();
    long cooldownUntil = now + Math.max(250L, getConfig().perAttackerCooldownMillis);
    if (!reserveCooldown(targetId, now, cooldownUntil)) {
      return;
    }

    UUID playerId = player.uuid();
    if (!AdaptApi.scheduler().runEntity(target, () -> captureTargetOwned(player, playerId, target, targetId, level, cooldownUntil))) {
      attackerCooldowns.remove(targetId, cooldownUntil);
    }
  }

  private void captureTargetOwned(PlayerRef player, UUID playerId, LivingRef target, UUID targetId, int level, long cooldownUntil) {
    if (!target.isValid() || target.isDead()) {
      attackerCooldowns.remove(targetId, cooldownUntil);
      return;
    }

    TargetSnapshot snapshot = new TargetSnapshot(
        target.location(),
        target instanceof PlayerRef,
        isProtectedTarget(playerId, target)
    );
    if (!AdaptApi.scheduler().runEntity(player, () -> validateCurseOwnerOwned(player, target, targetId, level, cooldownUntil, snapshot))) {
      attackerCooldowns.remove(targetId, cooldownUntil);
    }
  }

  private void validateCurseOwnerOwned(PlayerRef player, LivingRef target, UUID targetId, int level, long cooldownUntil, TargetSnapshot snapshot) {
    if (!player.isOnline() || getActiveLevel(player) <= 0 || snapshot.protectedTarget()) {
      attackerCooldowns.remove(targetId, cooldownUntil);
      return;
    }

    boolean allowed = snapshot.playerTarget()
        ? canPVP(player, snapshot.location())
        : canPVE(player, snapshot.location());
    if (!allowed) {
      attackerCooldowns.remove(targetId, cooldownUntil);
      return;
    }

    double levelPercent = getLevelPercent(level);
    int duration = getCurseDurationTicks(level);
    int weaknessAmplifier = levelPercent >= 0.8 ? 1 : 0;
    boolean heavy = levelPercent >= getConfig().slownessUnlockPercent;
    int slownessAmplifier = Math.max(0, Math.min(4, getConfig().slownessAmplifier));
    if (!AdaptApi.scheduler().runEntity(target, () -> applyCurseTargetOwned(player, target, targetId, cooldownUntil, duration,
        weaknessAmplifier, heavy, slownessAmplifier))) {
      attackerCooldowns.remove(targetId, cooldownUntil);
    }
  }

  private void applyCurseTargetOwned(PlayerRef player, LivingRef target, UUID targetId, long cooldownUntil, int duration,
                                     int weaknessAmplifier, boolean heavy, int slownessAmplifier) {
    if (!target.isValid() || target.isDead()) {
      attackerCooldowns.remove(targetId, cooldownUntil);
      return;
    }

    curse(target, duration, weaknessAmplifier, heavy, slownessAmplifier);
    playCurse(target, heavy, player);
    if (masterworked(player)) {
      List<Spread> spread = collectSpreadTargetOwned(player.uuid(), target);
      if (!spread.isEmpty()) {
        AdaptApi.scheduler().runEntity(player, () -> authorizeSpreadOwnerOwned(player, spread, duration, weaknessAmplifier,
            heavy, slownessAmplifier));
      }
    }
    AdaptApi.scheduler().runEntity(player, () -> finishCurseOwnerOwned(player));
  }

  /**
   * Puts {@code source}'s Curse of Frailty on {@code target} for {@code ticks}: weakness, and slowness once their level
   * unlocks it, at least the level 1 curse when they lack the adaptation. Protected targets are skipped and a player
   * target needs PvP; no cooldown, XP or stat. Call from any thread.
   */
  public static void curse(LivingRef target, PlayerRef source, int ticks) {
    curse(target, source, ticks, 0D, 0D);
  }

  /**
   * As {@link #curse(LivingRef, PlayerRef, int)}; with a positive {@code outgoingCut} or {@code incomingBonus} the curse
   * is those damage modifiers in place of its weakness and slowness: the target deals {@code outgoingCut} less (0.15 is
   * 15%) and takes {@code incomingBonus} more from every source. A curse already on the target is refreshed to the
   * stronger values and the later end; it never stacks. The caller passes the values a player target may get.
   */
  public static void curse(LivingRef target, PlayerRef source, int ticks, double outgoingCut, double incomingBonus) {
    TragoulCurseOfFrailty frailty = AdaptApi.content().adaptation(ID).filter(TragoulCurseOfFrailty.class::isInstance)
        .map(TragoulCurseOfFrailty.class::cast).orElse(null);
    if (frailty == null || !frailty.isEnabled() || ticks <= 0 || target.uuid().equals(source.uuid())) {
      return;
    }
    UUID sourceId = source.uuid();
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead()) {
        return;
      }
      TargetSnapshot snapshot = new TargetSnapshot(target.location(), target instanceof PlayerRef,
          frailty.isProtectedTarget(sourceId, target));
      AdaptApi.scheduler().runEntity(source, () -> frailty.authorizeCurseOwnerOwned(source, target, ticks, outgoingCut,
          incomingBonus, snapshot));
    });
  }

  private void authorizeCurseOwnerOwned(PlayerRef source, LivingRef target, int ticks, double outgoingCut,
                                        double incomingBonus, TargetSnapshot snapshot) {
    if (!source.isOnline() || snapshot.protectedTarget()
        || !(snapshot.playerTarget() ? canPVP(source, snapshot.location()) : canPVE(source, snapshot.location()))) {
      return;
    }
    double cut = clamp(outgoingCut, MAX_OUTGOING_CUT);
    double bonus = clamp(incomingBonus, MAX_INCOMING_BONUS);
    if (cut > 0D || bonus > 0D) {
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead()) {
          frail(target.uuid(), cut, bonus, System.currentTimeMillis() + (ticks * 50L));
          playCurse(target, false, source);
        }
      });
      return;
    }
    double levelPercent = getLevelPercent(Math.max(1, getActiveLevel(source)));
    int weaknessAmplifier = levelPercent >= 0.8 ? 1 : 0;
    boolean heavy = levelPercent >= getConfig().slownessUnlockPercent;
    int slownessAmplifier = Math.max(0, Math.min(4, getConfig().slownessAmplifier));
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead()) {
        curse(target, ticks, weaknessAmplifier, heavy, slownessAmplifier);
        playCurse(target, heavy, source);
      }
    });
  }

  /** Puts the curse on the target; call on its thread. */
  static void curse(LivingRef target, int duration, int weaknessAmplifier, boolean heavy, int slownessAmplifier) {
    if (TragoulCues.registered()) {
      curseRegistered(target, duration, weaknessAmplifier, heavy, slownessAmplifier);
    } else {
      target.addEffect(EffectInstance.of(WEAKNESS, duration, weaknessAmplifier).withAmbient(true));
      if (heavy) {
        target.addEffect(EffectInstance.of(SLOWNESS, duration, slownessAmplifier).withAmbient(true));
      }
    }
  }

  /** Masterwork: the hostile mobs around a cursed attacker that the curse spreads to, read on the attacker's thread. */
  private List<Spread> collectSpreadTargetOwned(UUID playerId, LivingRef target) {
    double radius = Math.max(0D, getConfig().masterworkSpreadRadius);
    int limit = Math.max(0, getConfig().masterworkSpreadMaxTargets);
    List<Spread> spread = new ArrayList<>();
    if (radius <= 0D || limit <= 0) {
      return spread;
    }
    for (EntityRef entity : target.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof LivingRef living) || living instanceof PlayerRef || !living.has(EntityTrait.ENEMY)
          || living.uuid().equals(target.uuid()) || !AdaptApi.scheduler().owns(living)
          || !living.isValid() || living.isDead() || isProtectedTarget(playerId, living)) {
        continue;
      }
      spread.add(new Spread(living, living.location()));
      if (spread.size() >= limit) {
        break;
      }
    }
    return spread;
  }

  private void authorizeSpreadOwnerOwned(PlayerRef player, List<Spread> spread, int duration, int weaknessAmplifier,
                                         boolean heavy, int slownessAmplifier) {
    if (!player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    for (Spread target : spread) {
      if (!canPVE(player, target.location())) {
        continue;
      }
      LivingRef mob = target.entity();
      AdaptApi.scheduler().runEntity(mob, () -> {
        if (mob.isValid() && !mob.isDead()) {
          curse(mob, duration, weaknessAmplifier, heavy, slownessAmplifier);
          playCurse(mob, heavy, player);
        }
      });
    }
  }

  private void finishCurseOwnerOwned(PlayerRef player) {
    if (!player.isOnline()) {
      return;
    }
    addStat(player, "tragoul.curse-of-frailty.curses-applied", 1);
    xp(player, getConfig().xpPerCurse);
  }

  private boolean reserveCooldown(UUID targetId, long now, long cooldownUntil) {
    while (true) {
      Long current = attackerCooldowns.get(targetId);
      if (current != null && current > now) {
        return false;
      }
      if (current == null) {
        if (attackerCooldowns.size() >= MAX_ATTACKER_COOLDOWNS) {
          return false;
        }
        if (attackerCooldowns.putIfAbsent(targetId, cooldownUntil) == null) {
          return true;
        }
        continue;
      }
      if (attackerCooldowns.replace(targetId, current, cooldownUntil)) {
        return true;
      }
    }
  }

  private boolean isProtectedTarget(UUID playerId, LivingRef target) {
    if (target.isInvulnerable() || Integrations.isShielded(target)
        || Minions.isMinion(target)) {
      return true;
    }
    if (!target.has(EntityTrait.TAMEABLE)) {
      return false;
    }
    UUID owner = target.tameOwner();
    return owner != null && playerId.equals(owner);
  }

  /**
   * Whether the target carries the curse, as the Frailty effect, the weakness it falls back to or its damage modifiers;
   * call on its thread.
   */
  static boolean cursed(LivingRef target) {
    return target.hasEffect(TragOulDeclarations.FRAILTY.id()) || target.hasEffect(TragOulDeclarations.HEAVY_FRAILTY.id())
        || target.hasEffect(WEAKNESS) || frailty(target.uuid(), System.currentTimeMillis()) != null;
  }

  /** Scales damage dealt by and dealt to a target under the curse's damage modifiers. */
  @Handle(priority = EventPriority.HIGH)
  public void onFrailDamage(EntityDamageEvent e) {
    if (FRAILTIES.isEmpty() || e.isCancelled()) {
      return;
    }
    long now = System.currentTimeMillis();
    double factor = 1D;
    Frailty struck = frailty(e.entity().uuid(), now);
    if (struck != null) {
      factor *= 1D + struck.incomingBonus();
    }
    if (e instanceof EntityDamageByEntityEvent hit) {
      LivingRef attacker = hit.damager() instanceof LivingRef living ? living
          : hit.damager() instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter ? shooter
          : null;
      Frailty dealing = attacker == null ? null : frailty(attacker.uuid(), now);
      if (dealing != null) {
        factor *= 1D - dealing.outgoingCut();
      }
    }
    if (factor != 1D) {
      e.setDamage(e.damage() * factor);
    }
  }

  private static void frail(UUID target, double outgoingCut, double incomingBonus, long until) {
    if (FRAILTIES.size() >= MAX_ATTACKER_COOLDOWNS) {
      long now = System.currentTimeMillis();
      FRAILTIES.entrySet().removeIf((Map.Entry<UUID, Frailty> entry) -> entry.getValue().until() <= now);
      if (FRAILTIES.size() >= MAX_ATTACKER_COOLDOWNS) {
        return;
      }
    }
    FRAILTIES.compute(target, (UUID ignored, Frailty current) -> current == null || current.until() <= System.currentTimeMillis()
        ? new Frailty(outgoingCut, incomingBonus, until)
        : new Frailty(Math.max(current.outgoingCut(), outgoingCut), Math.max(current.incomingBonus(), incomingBonus),
            Math.max(current.until(), until)));
  }

  private static @Nullable Frailty frailty(UUID target, long now) {
    Frailty frailty = FRAILTIES.get(target);
    if (frailty == null) {
      return null;
    }
    if (frailty.until() <= now) {
      FRAILTIES.remove(target, frailty);
      return null;
    }
    return frailty;
  }

  private static double clamp(double value, double max) {
    return Double.isFinite(value) ? Math.max(0D, Math.min(max, value)) : 0D;
  }

  /**
   * The curse as one Frailty effect with its own icon carrying the weakness, and once heavy the slowness too, with a
   * cracked-bone mark over the target that dims as the curse runs out. A slowness set stronger than the weakness keeps
   * its own hidden effect.
   */
  private static void curseRegistered(LivingRef target, int duration, int weaknessAmplifier, boolean heavy,
                                      int slownessAmplifier) {
    boolean together = heavy && slownessAmplifier == weaknessAmplifier;
    target.addEffect(EffectInstance.of(together ? TragOulDeclarations.HEAVY_FRAILTY.id() : TragOulDeclarations.FRAILTY.id(),
        duration, weaknessAmplifier).withAmbient(true));
    if (heavy && !together) {
      target.addEffect(EffectInstance.of(SLOWNESS, duration, slownessAmplifier).withAmbient(true).withParticles(false)
          .withIcon(false));
    }
    TragoulCues.layer(target, LayerSpec.of(TragOulDeclarations.LAYER_FRAILTY).value(heavy ? 1 : 0).forTicks(duration));
  }

  private void playCurse(LivingRef target, boolean heavy, PlayerRef cause) {
    Fx.cue(this, target, new FxCue(TragOulDeclarations.CUE_CURSE, FxArgs.builder().flag("heavy", heavy).build()),
        FxPriority.TRANSITION, FxKind.FUNCTIONAL, cause, (FxEmitter ignored) -> {
          if (!TragoulCues.registered()) {
            curseParticles(target, heavy, cause);
          }
        });
  }

  private void curseParticles(LivingRef target, boolean heavy, PlayerRef cause) {
    Looks.waveRig(this, target.location(), 1.5D, 0.4D, 6, FRAILTY_GREEN, FxKind.FUNCTIONAL, cause);
    timeline(target, FxKind.FUNCTIONAL, cause)
        .duration(5)
        .priority(FxPriority.TRANSITION)
        .cullRadius(24)
        .frame((fx, tick, progress) -> {
          if (tick == 0) {

            fx.particle(Particles.WARPED_SPORE, 20, 0, 1.0, 0, 0.3, 0.02);
            fx.particle(Particles.WITCH, 3, 0, 1.8, 0, 0.2, 0.01);
            fx.chord(Sounds.ENTITY_ELDER_GUARDIAN_CURSE, 0.35F, 1.7F, Sounds.ENTITY_ZOMBIE_INFECT, 0.25F, 0.7F);
            if (heavy) {
              fx.burst(Particles.SMOKE, 3, 0.2);
            }
          }
        })
        .start();
  }

  private int getCurseDurationTicks(int level) {
    return Math.max(40, (int) Math.round(getConfig().curseDurationTicksBase + (getLevelPercent(level) * getConfig().curseDurationTicksFactor)));
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    attackerCooldowns.entrySet().removeIf(i -> i.getValue() <= now);
    FRAILTIES.entrySet().removeIf((Map.Entry<UUID, Frailty> entry) -> entry.getValue().until() <= now);
  }

  @Override
  public void unregister() {
    FRAILTIES.clear();
    super.unregister();
  }

  private record TargetSnapshot(Loc location, boolean playerTarget, boolean protectedTarget) {
  }

  private record Spread(LivingRef entity, Loc location) {
  }

  private record Frailty(double outgoingCut, double incomingBonus, long until) {
  }

  @ConfigDescription("Enemies that strike you are cursed with weakness, and slowness at higher levels.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Curse duration in ticks before level scaling.", impact = "Higher values keep attackers weakened longer.")
    double curseDurationTicksBase = 60;
    @ConfigDoc(value = "Additional curse duration ticks granted at max level.", impact = "Higher values increase level-scaled duration growth.")
    double curseDurationTicksFactor = 100;
    @ConfigDoc(value = "Level progress required before slowness is added to the curse.", impact = "Lower values unlock the slowness component earlier.")
    double slownessUnlockPercent = 0.6;
    @ConfigDoc(value = "Amplifier of the slowness component once unlocked.", impact = "Higher values slow cursed attackers more.")
    int slownessAmplifier = 0;
    @ConfigDoc(value = "Per-attacker cooldown in milliseconds between curses.", impact = "Higher values stop one attacker from being re-cursed in quick succession.")
    long perAttackerCooldownMillis = 4000;
    @ConfigDoc(value = "XP granted per curse applied.", impact = "Higher values accelerate skill progression from this adaptation.")
    double xpPerCurse = 5;
    @ConfigDoc(value = "Masterwork: radius in blocks around a cursed attacker within which hostile mobs are cursed too.", impact = "Higher values spread the curse through more of a crowd once Trag Oul is masterworked.")
    double masterworkSpreadRadius = 3.0;
    @ConfigDoc(value = "Masterwork: most extra hostile mobs one curse spreads to.", impact = "Lower values bound the work and the crowd control of each spread.")
    int masterworkSpreadMaxTargets = 8;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
