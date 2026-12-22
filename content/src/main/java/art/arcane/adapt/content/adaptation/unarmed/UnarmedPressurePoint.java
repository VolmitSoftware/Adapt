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

package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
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
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

public class UnarmedPressurePoint extends SimpleAdaptation<UnarmedPressurePoint.Config> {
  public static final Id ID = Id.adapt("unarmed/pressure_point");
  private static final Rgb PRESSURE_COLOR = Rgb.of(0x3A4B9F);
  private static final int CHEST_RING = 16;
  private static final int POINT_TICKS = 100;

  public UnarmedPressurePoint() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("tripwire_hook"));
    setInterval(4733);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ingot"))
        .key("challenge_unarmed_pressure_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond"))
            .key("challenge_unarmed_pressure_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_pressure_500", "unarmed.pressure-point.pressure-strikes", 500, 400);
    registerMilestone("challenge_unarmed_pressure_5k", "unarmed.pressure-point.pressure-strikes", 5000, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getMaxSlownessAmplifier(level) + 1, 1);
    if (isWeaknessUnlocked(level)) {
      statLore(v, getConfig().maxWeaknessAmplifier + 1, 2);
    } else {
      v.addLore(TextFormat.GRAY + Text.key("adapt.unarmed.pressure_point.lore3").resolve());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    if (!UnarmedHands.bare(p)) {
      return;
    }

    if (!(attack.target() instanceof LivingRef victim)) {
      return;
    }

    strike(p, victim, attack.level());
  }

  private void strike(PlayerRef p, LivingRef victim, int level) {
    stack(p, victim, level);
    if (UnarmedXp.pays(this, p, victim)) {
      xp(p, getConfig().xpPerStrike);
    }
    addStat(p, "unarmed.pressure-point.pressure-strikes", 1);
  }

  /** One pressure strike's slow, weakness at higher levels and effects; returns the slow amplifier now on the victim. */
  private int stack(PlayerRef p, LivingRef victim, int level) {
    int slowAmplifier = UnarmedPressure.stack(victim, UnarmedPressure.SLOWNESS, getMaxSlownessAmplifier(level), getConfig().slownessDurationTicks);
    boolean weakened = false;
    if (isWeaknessUnlocked(level)) {
      UnarmedPressure.stack(victim, UnarmedPressure.WEAKNESS, getConfig().maxWeaknessAmplifier, getConfig().weaknessDurationTicks);
      weakened = true;
    }
    strikeFx(this, p, victim, slowAmplifier, weakened);
    return slowAmplifier;
  }

  /**
   * Lands Pressure Point's on-hit effect on {@code target} for a hit that was not bare-handed, with its XP and count.
   * False without this adaptation or when the target may not be hurt.
   */
  public boolean apply(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    if (level <= 0 || !canDamageTarget(player, target)) {
      return false;
    }
    strike(player, target, level);
    return true;
  }

  /** Adds one Pressure Point stack to {@code target}, up to the player's cap; nothing without this adaptation. */
  public void addStack(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    if (level > 0 && canDamageTarget(player, target)) {
      stack(player, target, level);
    }
  }

  /**
   * One stacking pressure strike with the caller's caps and duration: Slowness up to {@code maxSlowAmplifier} and, when
   * {@code maxWeakAmplifier} is not negative, Weakness up to it, with the strike effects.
   */
  public static void press(Adaptation<?> owner, PlayerRef cause, LivingRef victim, int maxSlowAmplifier,
                           int maxWeakAmplifier, int ticks) {
    int slowAmplifier = UnarmedPressure.stack(victim, UnarmedPressure.SLOWNESS, maxSlowAmplifier, ticks);
    boolean weakened = maxWeakAmplifier >= 0;
    if (weakened) {
      UnarmedPressure.stack(victim, UnarmedPressure.WEAKNESS, maxWeakAmplifier, ticks);
    }
    strikeFx(owner, cause, victim, slowAmplifier, weakened);
  }

  /** The masterwork hand-off: a pressured victim's slowness and weakness move to the nearest enemy around the body. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    LastDamage last = victim.lastDamage();
    if (last == null || !(last.damager() instanceof PlayerRef p) || !masterworked(p) || !hasActiveAdaptation(p)) {
      return;
    }

    EffectInstance slowness = victim.effect(UnarmedPressure.SLOWNESS);
    EffectInstance weakness = victim.effect(UnarmedPressure.WEAKNESS);
    if (slowness == null && weakness == null) {
      return;
    }

    LivingRef next = nearestEnemy(p, victim, getConfig().masterworkSpreadRadius);
    if (next == null) {
      return;
    }

    AdaptApi.scheduler().runEntity(next, () -> {
      if (!next.isValid() || next.isDead()) {
        return;
      }
      if (slowness != null) {
        next.addEffect(slowness);
      }
      if (weakness != null) {
        next.addEffect(weakness);
      }
      strikeFx(this, p, next, slowness == null ? 0 : slowness.amplifier(), weakness != null);
    });
  }

  private @Nullable LivingRef nearestEnemy(PlayerRef p, LivingRef victim, double radius) {
    Loc center = victim.location();
    LivingRef nearest = null;
    double nearestSquared = radius * radius;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef living) || living.uuid().equals(victim.uuid()) || living.uuid().equals(p.uuid())
          || !living.isValid() || living.isDead()
          || !(living instanceof PlayerRef || AdaptationDamageTargets.allows(living, true))
          || !canDamageTarget(p, living)) {
        continue;
      }
      double distanceSquared = living.location().distanceSquared(center);
      if (distanceSquared <= nearestSquared) {
        nearest = living;
        nearestSquared = distanceSquared;
      }
    }
    return nearest;
  }

  public static void strikeFx(Adaptation<?> owner, PlayerRef cause, LivingRef victim, int slowAmplifier, boolean weakened) {
    Loc hit = victim.location().add(0, 1.2D, 0);
    int points = Math.max(1, slowAmplifier + 1) + (weakened ? CHEST_RING : 0);
    FxArgs strike = FxArgs.builder().vector("direction", victim.location().position().subtract(cause.location().position()))
        .integer("points", points).build();
    Fx.cue(owner, hit, new FxCue(UnarmedDeclarations.cue("pressure_strike"), strike), FxPriority.COMBAT, FxKind.AESTHETIC,
        cause, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 3, 0, 0, 0, 0.05D, 0.02D)
            .particle(Particles.WAX_ON, 1, 0, 0, 0, 0.02D, 0.0D)
            .chord(Sounds.BLOCK_POINTED_DRIPSTONE_LAND, 0.6F, 1.6F, Sounds.ENTITY_PLAYER_HURT, 0.2F, 1.8F));
    if (!UnarmedFx.layer(victim, AdaptIds.Layers.UNARMED_PRESSURE_POINTS, points, PRESSURE_COLOR, POINT_TICKS, null)) {
      Fx.now(owner, victim.location().add(0, 0.1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, cause)
          .dustBurst(PRESSURE_COLOR, 3 + Math.min(3, slowAmplifier), 0.25D, 0.9F);
    }
    if (weakened) {
      Fx.cue(owner, hit, FxCue.of(UnarmedDeclarations.cue("pressure_weaken")), FxPriority.TRANSITION, FxKind.AESTHETIC,
          cause, (FxEmitter fx) -> fx
              .particle(Particles.SMOKE, 4, 0, 0, 0, 0.05D, 0.01D)
              .sound(Sounds.BLOCK_SCULK_SENSOR_CLICKING, 0.4F, 0.7F));
    }
  }

  private int getMaxSlownessAmplifier(int level) {
    return Math.max(0, (int) Math.round(getConfig().maxSlownessAmplifierBase + (getLevelPercent(level) * getConfig().maxSlownessAmplifierFactor)));
  }

  private boolean isWeaknessUnlocked(int level) {
    return getLevelPercent(level) >= getConfig().weaknessUnlockPercent;
  }


  @ConfigDescription("Bare-hand hits apply stacking slowness, with weakness at higher levels.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base maximum slowness amplifier at level 1.", impact = "Higher values allow stronger slowness stacking early.")
    double maxSlownessAmplifierBase = 0;
    @ConfigDoc(value = "Additional maximum slowness amplifier granted at max level.", impact = "Higher values allow stronger slowness stacking as levels increase.")
    double maxSlownessAmplifierFactor = 2;
    @ConfigDoc(value = "Slowness duration in ticks per pressure strike.", impact = "Higher values keep targets slowed for longer.")
    int slownessDurationTicks = 60;
    @ConfigDoc(value = "Level percent required before weakness stacking unlocks.", impact = "Lower values unlock the weakness effect at earlier levels.")
    double weaknessUnlockPercent = 0.6;
    @ConfigDoc(value = "Maximum weakness amplifier once unlocked.", impact = "Higher values allow stronger weakness stacking.")
    int maxWeaknessAmplifier = 1;
    @ConfigDoc(value = "Weakness duration in ticks per pressure strike.", impact = "Higher values keep targets weakened for longer.")
    int weaknessDurationTicks = 50;
    @ConfigDoc(value = "XP granted per pressure strike.", impact = "Higher values speed up unarmed skill progression from strikes.")
    double xpPerStrike = 3.1;
    @ConfigDoc(value = "Radius in blocks a masterworked pressured victim's effects jump to the nearest enemy.", impact = "Higher values find an enemy further from the body.")
    double masterworkSpreadRadius = 4;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
