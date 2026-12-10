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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import java.util.Set;

public class UnarmedGlassCannon extends SimpleAdaptation<UnarmedGlassCannon.Config> {
  public static final Id ID = Id.adapt("unarmed/glass_cannon");
  private static final Id GLASS = Id.minecraft("glass");
  private static final Rgb SHATTER_COLOR = new Rgb(255, 255, 255);
  private final UnarmedShockwave shockwave = new UnarmedShockwave(this, (PlayerRef player, List<LivingRef> hits) -> {
  });

  public UnarmedGlassCannon() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("pointed_dripstone"));
    setInterval(4544);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("glass"))
        .key("challenge_unarmed_glass_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("glass_pane"))
            .key("challenge_unarmed_glass_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_glass_100", "unarmed.glass-cannon.naked-kills", 100, 300);
    registerMilestone("challenge_unarmed_glass_500", "unarmed.glass-cannon.naked-kills", 500, 1000);
  }


  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getConfig().maxDamageFactor + (level * getConfig().maxDamagePerLevelMultiplier), 1);
    statLore(v, Format.f(level * getConfig().perLevelBonusMultiplier, 1), 2);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();

    if (ItemKinds.isTool(p.inventory().mainHand()) || ItemKinds.isTool(p.inventory().offHand())) {
      return;
    }

    double fist = UnarmedStrike.fist(e, p);
    int level = attack.level();
    double flatBonus = level * getConfig().perLevelBonusMultiplier;
    double glass = hit(this, p, e.entity(), fist, HeavyHands.armor(this, p),
        getConfig().maxDamageFactor + (level * getConfig().maxDamagePerLevelMultiplier), flatBonus);
    e.setDamage(e.damage() + glass - fist);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    LastDamage last = victim.lastDamage();
    if (last != null
        && last.damager() instanceof PlayerRef p
        && hasActiveAdaptation(p)
        && !ItemKinds.isTool(p.inventory().mainHand())
        && !ItemKinds.isTool(p.inventory().offHand())
        && HeavyHands.armor(this, p) == 0) {
      addStat(p, "unarmed.glass-cannon.naked-kills", 1);
      if (masterworked(p)) {
        shatter(p, victim);
      }
      cue(victim.location(), FxCue.of(UnarmedDeclarations.cue("shard_ring")), FxPriority.COMBAT, FxKind.AESTHETIC, p,
          (FxEmitter fx) -> fx.particle(glassCrack(), 10, 0, 1.0D, 0, 0.35D, 0.05D)
              .chord(Sounds.BLOCK_GLASS_BREAK, 0.9F, 0.9F, Sounds.ENTITY_ITEM_BREAK, 0.5F, 1.6F));
      if (UnarmedFx.registered()) {
        return;
      }
      MotionRigs.gust(this, victim.location(), 0.3D, 2.0D, 9, SHATTER_COLOR, FxKind.AESTHETIC, p);
      MotionRigs.impact(this, victim.location().add(0, 1.0D, 0), 1.1D, SHATTER_COLOR, 6, FxKind.AESTHETIC, p);
    }
  }

  /** The masterwork shatter: the flat bonus dealt to every creature around the body, each pushed away from it. */
  private void shatter(PlayerRef p, LivingRef victim) {
    int candidateLimit = UnarmedShockwave.candidateLimit(getConfig().masterworkShatterMaxTargets);
    shockwave.release(new UnarmedShockwave.Wave(p, victim.location(), Vec3.ZERO, getConfig().masterworkShatterRange,
        getConfig().masterworkShatterForce, getConfig().masterworkShatterUpwardForce,
        getActiveLevel(p) * getConfig().perLevelBonusMultiplier, UnarmedShockwave.FULL_CIRCLE, candidateLimit,
        UnarmedShockwave.affectedLimit(candidateLimit, candidateLimit), UnarmedShockwave.targetFxLimit(candidateLimit),
        Set.of(p.uuid(), victim.uuid())));
  }

  /**
   * The Glass Cannon hit on a bare fist: with no armor the fist is multiplied by {@code nakedFactor}, otherwise it is cut
   * by the armor fraction; both add {@code flatBonus} and never drop below the fist. What it adds over the fist is Glass
   * Cannon's share of the {@link UnarmedStrike} pool. Plays the matching hit effect.
   */
  public static double hit(Adaptation<?> owner, PlayerRef cause, EntityRef target, double damage, double armor, double nakedFactor,
                           double flatBonus) {
    if (armor == 0) {
      Fx.cue(owner, target.location().add(0, 1.0D, 0), FxCue.of(UnarmedDeclarations.cue("glass_shards")), FxPriority.COMBAT,
          FxKind.AESTHETIC, cause, (FxEmitter fx) -> fx.particle(glassCrack(), 14, 0, 0, 0, 0.3D, 0.05D)
              .chord(Sounds.BLOCK_GLASS_BREAK, 0.8F, 1.2F, Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.7F, 1.5F));
    } else {
      FxArgs glance = FxArgs.builder().vector("direction", target.location().position().subtract(cause.location().position()))
          .build();
      Fx.cue(owner, target, new FxCue(UnarmedDeclarations.cue("armored_glance"), glance), FxPriority.COMBAT, FxKind.AESTHETIC,
          cause, (FxEmitter fx) -> fx.particle(Particles.CRIT, 2, 0, 1.0D, 0, 0.15D, 0.0D));
    }
    return damage(damage, armor, nakedFactor, flatBonus);
  }

  /** The Glass Cannon damage rule of {@link #hit} without its effect. */
  public static double damage(double damage, double armor, double nakedFactor, double flatBonus) {
    if (armor == 0) {
      return Math.max(damage, (damage * nakedFactor) + flatBonus);
    }
    return Math.max(damage, (damage - (damage * armor)) + flatBonus);
  }

  private static ParticleSpec glassCrack() {
    return Particles.blockCrack(AdaptApi.platform().host().items().blockState(GLASS));
  }

  @ConfigDescription("Bonus unarmed damage the lower your armor value is.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Per Level Bonus Multiplier for the Unarmed Glass Cannon adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double perLevelBonusMultiplier = 0.25;
    @ConfigDoc(value = "Controls Max Damage Factor for the Unarmed Glass Cannon adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxDamageFactor = 2.0;
    @ConfigDoc(value = "Controls Max Damage Per Level Multiplier for the Unarmed Glass Cannon adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxDamagePerLevelMultiplier = 0.15;
    @ConfigDoc(value = "Radius in blocks of the masterwork shatter around an armorless kill.", impact = "Higher values reach more enemies around the body.")
    double masterworkShatterRange = 3.5;
    @ConfigDoc(value = "Knockback of the masterwork shatter.", impact = "Higher values push enemies further from the body.")
    double masterworkShatterForce = 0.8;
    @ConfigDoc(value = "Upward part of the masterwork shatter knockback.", impact = "Higher values pop enemies into the air.")
    double masterworkShatterUpwardForce = 0.3;
    @ConfigDoc(value = "Most enemies one masterwork shatter hits.", impact = "Lower values cap the shatter in crowds; clamped to 16.")
    int masterworkShatterMaxTargets = 8;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      maxLevel = 7;
      initialCost = 3;
    }
  }

}
