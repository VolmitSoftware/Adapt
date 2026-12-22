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

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.sword.effects.DamagingBleedEffect;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

public class SwordsPoisonedBlade extends SimpleAdaptation<SwordsPoisonedBlade.Config> {
  public static final Id ID = Id.adapt("sword/poison_blade");
  private static final Rgb VENOM = Rgb.of(0x6EDB4C);
  private static final Id VENOM_EDGE = Id.minecraft("lime_stained_glass");
  private static final Id VENOM_STAIN = Id.minecraft("slime_block");
  private static final long KILL_CREDIT_GRACE_MS = 4000L;
  private static final Id POISON = Id.minecraft("poison");
  private static final Id BLEED_MATERIAL = Id.minecraft("large_fern");
  private static final Set<Id> POISON_IMMUNE_TYPES = Set.of(
      Id.minecraft("skeleton_horse"), Id.minecraft("zombie_horse"), Id.minecraft("phantom"), Id.minecraft("wither"),
      Id.minecraft("zoglin"), Id.minecraft("giant"));
  private final Cooldowns cooldowns = cooldowns();
  private final Map<UUID, PoisonMark> poisonSource = playerState();

  public SwordsPoisonedBlade() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.sword.poisoned_blade");
    setIcon(Id.minecraft("green_dye"));
    setInterval(4984);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("spider_eye"))
        .key("challenge_swords_poison_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_swords_poison_500", "swords.poisoned-blade.poison-applied", 500, 400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("fermented_spider_eye"))
        .key("challenge_swords_poison_kills_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_swords_poison_kills_50", "swords.poisoned-blade.poison-kills", 50, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SwordPreferences.TARGETS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, "", 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(poisonTicks(level) * 50D, 1), 2);
    statLore(v, TextFormat.RED, "* ", Format.duration(getCooldown(level), 1), 3);
  }

  public long getCooldown(int level) {
    return Math.max(getConfig().cooldown, getDurationOfEffect(level));
  }

  public long getDurationOfEffect(int level) {
    return getConfig().effectDuration * level;
  }

  /** How long the applied poison lasts, in ticks. */
  public static int poisonTicks(int level) {
    return Math.max(1, 50 * level);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = SwordsHits.melee(this, e);
    if (combat != null) {
      strike(combat.attacker(), combat.target(), combat.level());
    }
  }

  /**
   * Poisoned Blade's poison on {@code target} as the attacker's sword hit would lay it, under its cooldown and target
   * preference; for a hit that was not a melee swing. False when refused or not learned.
   */
  public boolean poison(PlayerRef attacker, LivingRef target) {
    int level = getActiveLevel(attacker);
    return level > 0 && canDamageTarget(attacker, target) && strike(attacker, target, level);
  }

  private boolean strike(PlayerRef p, LivingRef victim, int level) {
    if (!preference(p, SwordPreferences.TARGETS).accepts(victim)) {
      return false;
    }
    UUID id = p.uuid();
    long cooldownMillis = getCooldown(level);
    if (!cooldowns.isReady(id, cooldownMillis)) {
      return false;
    }
    cooldowns.mark(id, cooldownMillis);
    int coatTicks = (int) Math.max(1L, cooldownMillis / 50L);
    FidelityKit.layer(p, SwordsDeclarations.LAYER_BLADE_COAT, VENOM, coatTicks, coatTicks);
    if (victim instanceof PlayerRef pvic) {
      startBleedVisual(pvic, p);
      addPotionStacks(pvic, POISON, 2, poisonTicks(level), true);
    } else {
      if (isPoisonImmune(victim)) {
        DamagingBleedEffect.DamageContext context = new DamagingBleedEffect.DamageContext(1D, victim, p);
        new DamagingBleedEffect(context).start(this, BLEED_MATERIAL, bleedIterations(p), 5);
      } else {
        startBleedVisual(victim, p);
        victim.addEffect(EffectInstance.of(POISON, poisonTicks(level), 2));
      }
    }
    long now = System.currentTimeMillis();
    pruneExpired(now);
    poisonSource.put(victim.uuid(), new PoisonMark(id, now + (poisonTicks(level) * 50L) + KILL_CREDIT_GRACE_MS));
    addStat(p, "swords.poisoned-blade.poison-applied", 1);
    cue(victim.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_POISON, FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          GearRigs.wound(this, victim.location().add(0, 1, 0), p.location().direction(), VENOM_EDGE, VENOM_STAIN, 0.5D, p,
              GearRigs.FALLBACK);
          fx.particle(Particles.SNEEZE, 2, 0, 0, 0, 0.05D, 0.02D)
              .chord(Sounds.ENTITY_BEE_STING, 0.5F, 1.3F, Sounds.ENTITY_WITCH_THROW, 0.35F, 1.5F);
        });
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    UUID victimId = e.entity().uuid();
    PoisonMark mark = poisonSource.remove(victimId);
    if (mark == null || mark.expiresAt() < System.currentTimeMillis()) {
      return;
    }
    PlayerRef source = AdaptApi.platform().host().player(mark.source());
    if (source != null) {
      AdaptApi.scheduler().runEntity(source, () -> {
        if (source.isOnline()) {
          addStat(source, "swords.poisoned-blade.poison-kills", 1);
        }
      });
    }
    Loc died = e.entity().location();
    if (source != null && source.isOnline() && masterworked(source)) {
      spreadPoison(source, e.entity(), died);
    }
    cue(died.add(0, 0.8D, 0), FxCue.of(SwordsDeclarations.CUE_POISON_OUT), FxPriority.TRANSITION, FxKind.AESTHETIC, source, (FxEmitter emitter) -> {
      Loc pool = GearRigs.floor(died);
      if (pool != null) {
        GearRigs.splat(this, pool, VENOM_STAIN, 0.85D, 70, FxKind.AESTHETIC, source, GearRigs.FALLBACK);
      }
      emitter.particle(Particles.SMOKE, 3, 0, 0, 0, 0.05D, 0.01D)
          .sound(Sounds.ENTITY_SPIDER_DEATH, 0.5F, 1.4F);
    });
  }

  /** Masterwork: passes the dead target's poison to every hostile near the body. */
  private void spreadPoison(PlayerRef source, LivingRef dead, Loc died) {
    EffectInstance carried = dead.effect(POISON);
    int ticks = carried != null && carried.durationTicks() > 0 ? carried.durationTicks() : poisonTicks(getActiveLevel(source));
    int amplifier = carried != null ? carried.amplifier() : 2;
    double radius = getConfig().masterworkSpreadRadius;
    long expiresAt = System.currentTimeMillis() + (ticks * 50L) + KILL_CREDIT_GRACE_MS;
    for (EntityRef entity : died.world().nearbyEntities(died.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef target) || target instanceof PlayerRef || target.uuid().equals(dead.uuid())
          || target.isDead() || !AdaptationDamageTargets.allows(target, true) || isPoisonImmune(target)
          || isProtectedFriendly(source, target) || !canPVE(source, target)) {
        continue;
      }
      target.addEffect(EffectInstance.of(POISON, ticks, amplifier));
      poisonSource.put(target.uuid(), new PoisonMark(source.uuid(), expiresAt));
    }
  }

  private void startBleedVisual(EntityRef victim, PlayerRef source) {
    DamagingBleedEffect.startVisual(this, source, victim, BLEED_MATERIAL, bleedIterations(source), 5);
  }

  private int bleedIterations(PlayerRef source) {
    return Math.toIntExact(2 * (3 + (getDurationOfEffect(getActiveLevel(source)) / 1000)));
  }

  static boolean isPoisonImmune(LivingRef living) {
    return living.has(EntityTrait.ZOMBIE)
        || living.has(EntityTrait.SKELETON)
        || living.has(EntityTrait.SPIDER)
        || POISON_IMMUNE_TYPES.contains(living.type());
  }

  private void pruneExpired(long now) {
    poisonSource.values().removeIf(mark -> mark.expiresAt() < now);
  }

  private record PoisonMark(UUID source, long expiresAt) {
  }



  @ConfigDescription("Sword strikes apply poison.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Cooldown for the Swords Poisoned Blade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public long cooldown = 5000;
    @ConfigDoc(value = "Controls Effect Duration for the Swords Poisoned Blade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public long effectDuration = 1000;
    @ConfigDoc(value = "Masterwork: blocks around a poisoned target's body that its poison passes to when it dies.", impact = "Higher values spread the poison to hostiles farther from the body.")
    public double masterworkSpreadRadius = 3D;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 7;
      initialCost = 2;
    }
  }
}
