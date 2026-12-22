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

package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.api.declare.Declarations;

public class SwordsCrimsonCyclone extends SimpleAdaptation<SwordsCrimsonCyclone.Config> {
  public static final Id ID = Id.adapt("sword/crimson_cyclone");
  private static final Rgb CRIMSON = Rgb.of(0x9E1414);
  private final Cooldowns cooldowns = cooldowns();
  private final SwordCyclone cyclone = new SwordCyclone(this);
  private static final List<BiConsumer<PlayerRef, Double>> RELEASE_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<CycloneListener> CYCLONE_LISTENERS = new CopyOnWriteArrayList<>();

  public SwordsCrimsonCyclone() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_sword"));
    setInterval(2400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_swords_cyclone_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_sword"))
            .key("challenge_swords_cyclone_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_swords_cyclone_500", "swords.crimson-cyclone.mobs-hit", 500, 400);
    registerMilestone("challenge_swords_cyclone_5k", "swords.crimson-cyclone.mobs-hit", 5000, 1500);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("netherite_sword"))
        .key("challenge_swords_cyclone_6")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SwordPreferences.IGNORE_PASSIVE, SwordPreferences.VISUALS, SwordPreferences.SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, Format.f(getBaseDamage(level), 2), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownTicks(level) * 50D, 1), 3);
    statLore(v, String.valueOf(getHungerCost(level)), 4);
    statLore(v, String.valueOf(getDurabilityCost(level)), 5);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = SwordsHits.melee(this, e);
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    LivingRef primaryTarget = combat.target();
    ItemRef hand = combat.mainHand();
    if ((preferenceEnabled(p, SwordPreferences.SNEAK) && !p.isSneaking()) || !isCritTrigger(e.isCritical())) {
      return;
    }

    int level = combat.level();
    UUID playerId = p.uuid();
    int cooldownTicks = getCooldownTicks(level);
    if (!cooldowns.isReady(playerId, cooldownTicks * 50L)) {
      return;
    }
    int hungerCost = getHungerCost(level);
    if (p.foodLevel() < hungerCost) {
      return;
    }

    if (!applyDurabilityCost(p, hand, getDurabilityCost(level))) {
      return;
    }

    double damage = getBaseDamage(level);
    int targetFxLimit = preferenceEnabled(p, SwordPreferences.VISUALS) ? getTargetFxLimit() : 0;
    p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));
    cooldowns.mark(playerId, cooldownTicks * 50L);
    Bladedance.surge(this, p);

    e.setDamage(e.damage() + damage);
    double radius = masterworked(p) ? getRadius(level) * Math.max(1D, getConfig().masterworkRadiusMultiplier) : getRadius(level);
    Loc center = primaryTarget.location();
    cyclone.release(strike(p, primaryTarget, level, radius, damage, targetFxLimit), this::finishCyclone);
    for (BiConsumer<PlayerRef, Double> listener : RELEASE_LISTENERS) {
      listener.accept(p, radius);
    }
    for (CycloneListener listener : CYCLONE_LISTENERS) {
      listener.fired(p, center, damage);
    }
  }

  /** Reports each Crimson Cyclone a falling crit releases, with its radius, on the player's thread. */
  public static Subscription onRelease(BiConsumer<PlayerRef, Double> released) {
    RELEASE_LISTENERS.add(released);
    return () -> RELEASE_LISTENERS.remove(released);
  }

  /** Reports each Crimson Cyclone a falling crit releases, with its center and damage, on the player's thread. */
  public static Subscription onCyclone(CycloneListener listener) {
    CYCLONE_LISTENERS.add(listener);
    return () -> CYCLONE_LISTENERS.remove(listener);
  }

  public interface CycloneListener {
    void fired(PlayerRef player, Loc center, double damage);
  }

  /**
   * Releases the bleeding slash on the creature nearest {@code center} within Crimson Cyclone's radius, at the
   * player's level and target caps, with no cooldown, hunger or durability, no skill XP and no listener calls. False
   * without Crimson Cyclone or with no creature the player may harm in reach.
   */
  public boolean releaseAt(PlayerRef player, Loc center) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    double radius = getRadius(level);
    boolean ignorePassive = getConfig().ignorePassiveMobs || preferenceEnabled(player, SwordPreferences.IGNORE_PASSIVE);
    LivingRef primary = null;
    double nearest = Double.MAX_VALUE;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef living) || living.uuid().equals(player.uuid()) || living.isDead()
          || !AdaptationDamageTargets.allows(living, ignorePassive) || !canDamageTarget(player, living)) {
        continue;
      }
      double distance = living.location().distanceSquared(center);
      if (distance < nearest) {
        nearest = distance;
        primary = living;
      }
    }
    if (primary == null) {
      return false;
    }
    double damage = getBaseDamage(level);
    LivingRef struck = primary;
    AdaptApi.scheduler().runEntity(struck, () -> AbilityDamage.deal(struck, damage, player));
    int targetFxLimit = preferenceEnabled(player, SwordPreferences.VISUALS) ? getTargetFxLimit() : 0;
    cyclone.release(strike(player, struck, level, radius, damage, targetFxLimit), (PlayerRef owner, List<LivingRef> hits) ->
        addStat(owner, "swords.crimson-cyclone.mobs-hit", hits.size()));
    return true;
  }

  private SwordCyclone.Strike strike(PlayerRef p, LivingRef primary, int level, double radius, double damage,
                                     int targetFxLimit) {
    int candidateLimit = getCandidateLimit();
    return new SwordCyclone.Strike(p, primary, level, radius, damage, candidateLimit,
        SwordCyclone.affectedLimit(getConfig().maxAffectedPerActivation, candidateLimit), targetFxLimit,
        getConfig().ignorePassiveMobs || preferenceEnabled(p, SwordPreferences.IGNORE_PASSIVE),
        getConfig().ignorePassiveMobs, getBleedDamagePerProc(level), getBleedTicks(level),
        getConfig().showBleedParticles);
  }

  private void finishCyclone(PlayerRef player, List<LivingRef> hit) {
    int hits = hit.size();
    xp(player, hits * getConfig().xpPerTargetHit);
    addStat(player, "swords.crimson-cyclone.mobs-hit", hits);

    if (hits >= 6 && grantOnce(player, "challenge_swords_cyclone_6")) {
      cue(player.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_CHALLENGE, FxArgs.builder().integer("variant", 1).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
              .burst(Particles.TOTEM, 12, 0.4D)
              .particle(Particles.FLASH, 1, 0, 0, 0, 0, 0)
              .sound(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1F));
    }
  }

  static void ringFx(Adaptation<?> owner, PlayerRef cause, Loc center, double maxRadius, int ringPoints) {
    if (Declarations.registered()) {
      Fx.cue(owner, center, cycloneCue(maxRadius, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, cause, (FxEmitter ignored) -> {
      });
      return;
    }
    GearRigs.slash(owner, center.add(0D, 1.0D, 0D), Vec3.UP, new Vec3(0D, 0D, 1D), maxRadius, 300D, 240D, GearRigs.glass(Rgb.of(0xB02030)), 9,
        FxKind.FUNCTIONAL, cause, GearRigs.EVERYONE);
    ringTimeline(owner, cause, center, maxRadius, ringPoints);
  }

  /**
   * The cyclone cue: a ribbon of slashes spinning out to {@code radius}. {@code variant} 0 is crimson, 1 trails
   * embers, 2 is a water vortex.
   */
  public static FxCue cycloneCue(double radius, int variant) {
    return new FxCue(SwordsDeclarations.CUE_CYCLONE, FxArgs.builder().number("radius", radius)
        .integer("variant", variant).build());
  }

  private static void ringTimeline(Adaptation<?> owner, PlayerRef cause, Loc center, double maxRadius,
                                   int ringPoints) {
    FxTimeline.at(owner, center, FxKind.FUNCTIONAL, cause)
        .duration(8)
        .priority(FxPriority.COMBAT)
        .cullRadius(Math.min(48D, maxRadius + 16D))
        .frame((fx, tick, progress) -> {
          double growth = tick <= 3 ? (tick + 1) / 4.0D : (8 - tick) / 4.0D;
          if (tick == 0) {
            fx.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 1F, 0.6F);
          } else if (tick == 2) {
            fx.sound(Sounds.ENTITY_ENDER_DRAGON_FLAP, 0.5F, 1.2F);
          } else if (tick == 4) {
            fx.sound(Sounds.ENTITY_WITHER_HURT, 0.65F, 1.45F);
          }
        })
        .start();
  }

  static void sparkFx(Adaptation<?> owner, PlayerRef cause, LivingRef target) {
    Fx.cue(owner, target.location().add(0, 0.8D, 0), new FxCue(SwordsDeclarations.CUE_CYCLONE_NICK,
            FxArgs.builder().vector("direction", cause == null ? target.location().direction() : cause.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, cause, (FxEmitter emitter) -> emitter
            .particle(Particles.CRIMSON_SPORE, 3, 0, 0, 0, 0.3D, 0.01D)
            .dustBurst(CRIMSON, 1, 0.2D, 1.0F));
  }

  static boolean isCritTrigger(boolean critical) {
    return critical;
  }

  /**
   * Wears the sword in place: the attack still holds that stack and wears it after this event, and replacing the slot
   * here would split the cost and the attack's own wear across two stacks.
   */
  private boolean applyDurabilityCost(PlayerRef player, ItemRef hand, int durabilityCost) {
    int max = AdaptApi.platform().host().items().maxDurability(hand.type());
    if (max <= 0) {
      return true;
    }

    if (hand.damage() + durabilityCost >= max) {
      return false;
    }

    player.damageEquipment(EquipmentSlot.MAIN_HAND, durabilityCost);
    return true;
  }

  private double getRadius(int level) {
    return getConfig().radiusBase + (getLevelPercent(level) * getConfig().radiusFactor);
  }

  private double getBaseDamage(int level) {
    return getConfig().baseDamage + (getLevelPercent(level) * getConfig().damageFactor);
  }

  private int getBleedTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().bleedTicksBase + (getLevelPercent(level) * getConfig().bleedTicksFactor)));
  }

  private double getBleedDamagePerProc(int level) {
    return Math.max(0.01, getConfig().bleedDamagePerProcBase + (getLevelPercent(level) * getConfig().bleedDamagePerProcFactor));
  }

  private int getHungerCost(int level) {
    return Math.max(1, (int) Math.round(getConfig().hungerCostBase - (costLevelPercent(level) * getConfig().hungerCostFactor)));
  }

  private int getDurabilityCost(int level) {
    return Math.max(1, (int) Math.round(getConfig().durabilityCostBase - (costLevelPercent(level) * getConfig().durabilityCostFactor)));
  }

  private int getCooldownTicks(int level) {
    return Math.max(40, (int) Math.round(getConfig().cooldownTicksBase - (getLevelPercent(level) * getConfig().cooldownTicksFactor)));
  }

  private int getCandidateLimit() {
    return SwordCyclone.candidateLimit(getConfig().maxCandidatesPerActivation);
  }

  private int getTargetFxLimit() {
    return SwordCyclone.targetFxLimit(getConfig().maxTargetFxPerActivation);
  }


  @ConfigDescription("Land a sword crit while falling to unleash a bleeding crimson cyclone around your target.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Exclude passive and neutral mobs from area damage and its secondary effects.", impact = "When enabled, protected mobs do not consume target limits. Direct attacks and player targeting are unchanged.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Controls Show Bleed Particles for the Swords Crimson Cyclone adaptation.", impact = "True enables this behavior and false disables it.")
    boolean showBleedParticles = true;
    @ConfigDoc(value = "Controls Radius Base for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusBase = 2.6;
    @ConfigDoc(value = "Controls Radius Factor for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusFactor = 2.4;
    @ConfigDoc(value = "Controls Base Damage for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double baseDamage = 2.0;
    @ConfigDoc(value = "Controls Damage Factor for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageFactor = 4.0;
    @ConfigDoc(value = "Controls Bleed Ticks Base for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bleedTicksBase = 40;
    @ConfigDoc(value = "Controls Bleed Ticks Factor for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bleedTicksFactor = 90;
    @ConfigDoc(value = "Controls Bleed Damage Per Proc Base for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bleedDamagePerProcBase = 0.35;
    @ConfigDoc(value = "Controls Bleed Damage Per Proc Factor for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bleedDamagePerProcFactor = 0.45;
    @ConfigDoc(value = "Controls Hunger Cost Base for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double hungerCostBase = 2;
    @ConfigDoc(value = "Controls Hunger Cost Factor for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double hungerCostFactor = 2;
    @ConfigDoc(value = "Controls Durability Cost Base for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double durabilityCostBase = 3;
    @ConfigDoc(value = "Controls Durability Cost Factor for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double durabilityCostFactor = 1.5;
    @ConfigDoc(value = "Controls Cooldown Ticks Base for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksBase = 320;
    @ConfigDoc(value = "Controls Cooldown Ticks Factor for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksFactor = 160;
    @ConfigDoc(value = "Controls Xp Per Target Hit for the Swords Crimson Cyclone adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerTargetHit = 10;
    @ConfigDoc(value = "Maximum secondary living targets inspected by one crimson cyclone.", impact = "Lower values reduce dense-entity scheduling; values are clamped to an absolute maximum of 32.")
    int maxCandidatesPerActivation = 16;
    @ConfigDoc(value = "Maximum total targets hit by one crimson cyclone, including the primary target.", impact = "Lower values cap combat work and rewards in dense groups; values are clamped to an absolute maximum of 16.")
    int maxAffectedPerActivation = 12;
    @ConfigDoc(value = "Maximum hit targets that receive individual crimson spark effects.", impact = "Lower values reduce particle dispatch while preserving the cyclone ring; values are clamped to an absolute maximum of 12.")
    int maxTargetFxPerActivation = 9;
    @ConfigDoc(value = "Masterwork: multiplies the cyclone radius.", impact = "Higher values reach farther targets; hunger and durability are still paid.")
    double masterworkRadiusMultiplier = 1.25D;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
