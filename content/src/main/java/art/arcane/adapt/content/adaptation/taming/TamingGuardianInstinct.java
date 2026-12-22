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

package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.UUID;

public class TamingGuardianInstinct extends SimpleAdaptation<TamingGuardianInstinct.Config> {
  public static final Id ID = Id.adapt("tame/guardian_instinct");
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final int CATCH_TICKS = 8;
  private final Cooldowns interceptCd = cooldowns();
  private final TameInterceptor interceptor = new TameInterceptor(this);

  public TamingGuardianInstinct() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.taming.guardian_instinct");
    setIcon(Id.minecraft("shield"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_taming_guardian_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_chestplate"))
            .key("challenge_taming_guardian_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_taming_guardian_250", "taming.guardian-instinct.intercepts", 250, 400);
    registerMilestone("challenge_taming_guardian_2500", "taming.guardian-instinct.intercepts", 2500, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TamingPreferences.PETS, TamingPreferences.HEALTH);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getInterceptChance(level), 0), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.pc(getPetReduction(level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef owner) || !(e.damager() instanceof ProjectileRef shot)) {
      return;
    }

    int level = getActiveLevel(owner);
    if (level <= 0) {
      return;
    }

    double damage = e.finalDamage();
    if (damage <= 0) {
      return;
    }

    if (Math.random() > getInterceptChance(level)) {
      return;
    }

    UUID ownerId = owner.uuid();
    if (!interceptCd.isReady(ownerId, getConfig().cooldownMillis)) {
      return;
    }

    LivingRef pet = interceptor.intercept(owner, e.damager(), damage, getInterceptRadius(level), getPetReduction(level),
        getConfig().leapStrength);
    if (pet == null) {
      return;
    }

    interceptCd.mark(ownerId, getConfig().cooldownMillis);
    e.setCancelled(true);
    addStat(owner, "taming.guardian-instinct.intercepts", 1);
    // Only a real attacker pays: never the owner's own arrows, a spawner skeleton or a bred mob.
    if (shot.shooter() instanceof LivingRef shooter && !shooter.uuid().equals(ownerId)
        && MobOrigin.paysKillReward(getSkill(), owner, shooter)) {
      xp(owner, damage * getConfig().xpPerDamageIntercepted);
    }
    if (pet instanceof MobRef guard && shot.shooter() instanceof LivingRef shooter && !shooter.uuid().equals(ownerId)
        && !shooter.isDead() && masterworked(owner) && canDamageTarget(owner, shooter)) {
      AdaptApi.scheduler().runEntity(guard, () -> guard.setTarget(shooter));
    }
  }

  /** The bolt struck the pet: it catches the shot in its mouth and shakes off a puff of fur. */
  static void catchFx(Adaptation<?> owner, PlayerRef p, LivingRef pet, ItemRef item, Id caught, Vec3 heading) {
    if (!item.isEmpty()) {
      GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_MOUTH).item(item).forTicks(CATCH_TICKS));
    }
    boolean shaft = !TRIDENT.equals(caught) && !item.isEmpty();
    GuardFx.cue(owner, pet, TamingDeclarations.CUE_GUARD_CATCH,
        FxArgs.builder().id("item", caught).id("species", pet.type()).vector("direction", heading).build(),
        FxPriority.COMBAT, p, (FxEmitter fallback) -> {
          furPuff(fallback, pet);
          if (shaft) {
            fallback.particle(Particles.itemCrack(item), 2, 0D, 0.1D, 0D, 0.2D, 0D);
          }
        });
  }

  /** The real projectile hit the pet and stays in the world: only the yelp and the fur. */
  static void hitFx(Adaptation<?> owner, PlayerRef p, LivingRef pet, Vec3 heading) {
    GuardFx.cue(owner, pet, TamingDeclarations.CUE_GUARD_HIT,
        FxArgs.builder().id("species", pet.type()).vector("direction", heading).build(), FxPriority.COMBAT, p,
        (FxEmitter fallback) -> furPuff(fallback, pet));
  }

  private static void furPuff(FxEmitter fallback, LivingRef pet) {
    fallback.particle(Particles.CLOUD, 2, 0D, pet.height() * 0.6D, 0D, 0.15D, 0D);
    fallback.sound(SpeciesSounds.of(pet.type(), SpeciesSounds.Voice.HURT).orElse(Sounds.ENTITY_WOLF_HURT), 0.5F, 1.3F);
  }

  public static void leapFx(Adaptation<?> owner, PlayerRef p, LivingRef pet, Loc ownerChest) {
    GuardFx.cue(owner, pet, TamingDeclarations.CUE_INTERCEPT, FxArgs.builder().vector("to", ownerChest.position()).build(),
        FxPriority.COMBAT, p, (FxEmitter emitter) -> {
          Looks.tetherRig(owner, pet.location().add(0D, pet.height() * 0.6D, 0D), ownerChest, 8, Rgb.of(0x8FD3FF),
              FxKind.AESTHETIC, p);
          emitter.burst(Particles.CRIT, 6, 0.25D).sound(Sounds.ENTITY_WOLF_GROWL, 0.6F, 1.4F);
        });
  }

  private double getInterceptChance(int level) {
    return Math.min(getConfig().maxInterceptChance, getConfig().interceptChanceBase + (getLevelPercent(level) * getConfig().interceptChanceFactor));
  }

  private double getPetReduction(int level) {
    return Math.min(getConfig().maxPetReduction, getConfig().petReductionBase + (getLevelPercent(level) * getConfig().petReductionFactor));
  }

  private double getInterceptRadius(int level) {
    return getConfig().radiusBase + (getLevelPercent(level) * getConfig().radiusFactor);
  }


  @ConfigDescription("Nearby pets leap to intercept projectiles aimed at you, taking reduced damage themselves.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Intercept Chance Base for the Taming Guardian Instinct adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double interceptChanceBase = 0.35;
    @ConfigDoc(value = "Controls Intercept Chance Factor for the Taming Guardian Instinct adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double interceptChanceFactor = 0.45;
    @ConfigDoc(value = "Controls Max Intercept Chance for the Taming Guardian Instinct adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxInterceptChance = 0.8;
    @ConfigDoc(value = "Controls Pet Reduction Base for the Taming Guardian Instinct adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double petReductionBase = 0.4;
    @ConfigDoc(value = "Controls Pet Reduction Factor for the Taming Guardian Instinct adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double petReductionFactor = 0.35;
    @ConfigDoc(value = "Controls Max Pet Reduction for the Taming Guardian Instinct adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxPetReduction = 0.7;
    @ConfigDoc(value = "Controls Radius Base for the Taming Guardian Instinct adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusBase = 8.0;
    @ConfigDoc(value = "Controls Radius Factor for the Taming Guardian Instinct adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusFactor = 8.0;
    @ConfigDoc(value = "Leap velocity applied to a pet as it intercepts a projectile.", impact = "Higher values make pets lunge toward the owner more aggressively.")
    double leapStrength = 0.8;
    @ConfigDoc(value = "Cooldown in milliseconds between projectile intercepts.", impact = "Higher values stop a single pet from tanking every arrow in a barrage.")
    long cooldownMillis = 1200;
    @ConfigDoc(value = "Xp granted per point of intercepted damage.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerDamageIntercepted = 2.0;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
