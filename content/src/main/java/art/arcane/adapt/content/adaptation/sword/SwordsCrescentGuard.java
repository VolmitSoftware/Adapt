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

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

public class SwordsCrescentGuard extends SimpleAdaptation<SwordsCrescentGuard.Config> {
  public static final Id ID = Id.adapt("sword/crescent_guard");
  private static final Rgb CRESCENT = Rgb.of(0xFFD24A);
  private static final Id ABSORPTION = Id.minecraft("absorption");

  public SwordsCrescentGuard() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("golden_apple"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_swords_crescent_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_sword"))
            .key("challenge_swords_crescent_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_swords_crescent_200", "swords.crescent-guard.guarded-kills", 200, 400);
    registerMilestone("challenge_swords_crescent_2500", "swords.crescent-guard.guarded-kills", 2500, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getAbsorptionHearts(level), 1), 1);
    statLore(v, Format.duration(getDurationTicks(level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef p = e.killer();
    if (p == null || GolemKillCredit.isGolemKill(e.entity())) {
      return;
    }
    AdaptApi.scheduler().runEntity(p, () -> applyGuardForKill(p));
  }

  private void applyGuardForKill(PlayerRef p) {
    if (!p.isOnline()) {
      return;
    }
    if (ItemKinds.isSword(p.inventory().mainHand()) && grant(p)) {
      addStat(p, "swords.crescent-guard.guarded-kills", 1);
      xp(p, getConfig().xpPerGuard);
    }
  }

  /** Crescent Guard's absorption at the player's level, as a sword kill grants it, without skill XP. */
  public boolean grant(PlayerRef p) {
    int level = getActiveLevel(p);
    if (!p.isOnline() || level <= 0) {
      return false;
    }
    applyGuard(p, getAbsorptionAmplifier(level), getDurationTicks(level));
    cue(p.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_CRESCENT, FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .dustBurst(CRESCENT, 6, 0.35D, 1.0F)
            .particle(Particles.HEART, 2, 0.3D, 0.3D, 0.3D, 0.1D, 0)
            .chord(Sounds.ITEM_TOTEM_USE, 0.35F, 1.6F, Sounds.BLOCK_NOTE_BLOCK_PLING, 0.4F, 1.5F));
    return true;
  }

  private void applyGuard(PlayerRef p, int amplifier, int duration) {
    if (!p.isOnline()) {
      return;
    }

    EffectInstance current = p.effect(ABSORPTION);
    int useAmplifier = current == null ? amplifier : Math.max(current.amplifier(), amplifier);
    if (current != null && p.absorption() > 0D && masterworked(p)) {
      useAmplifier = Math.max(useAmplifier, Math.min(current.amplifier() + 1, amplifier + getConfig().masterworkExtraTiers));
    }
    int useDuration = current == null || !current.isInfinite()
        ? Math.max(current == null ? 0 : current.durationTicks(), duration)
        : EffectInstance.INFINITE;
    p.addEffect(EffectInstance.of(ABSORPTION, useDuration, useAmplifier).withAmbient(true));
    double grantedAbsorption = absorptionPoints(useAmplifier);
    if (p.hasAttribute(Attributes.MAX_ABSORPTION)) {
      grantedAbsorption = Math.min(grantedAbsorption, p.attributeValue(Attributes.MAX_ABSORPTION));
    }
    p.setAbsorption(Math.max(p.absorption(), grantedAbsorption));
  }

  private double getAbsorptionHearts(int level) {
    return absorptionPoints(getAbsorptionAmplifier(level)) / 2D;
  }

  public static double absorptionPoints(int amplifier) {
    return 4D * (Math.max(0, amplifier) + 1);
  }

  public int getAbsorptionAmplifier(int level) {
    return Math.max(0, (int) Math.round(getConfig().amplifierBase + (getLevelPercent(level) * getConfig().amplifierFactor)));
  }

  public int getDurationTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().durationTicksBase + (getLevelPercent(level) * getConfig().durationTicksFactor)));
  }


  @ConfigDescription("Killing blows with a sword grant brief absorption hearts.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Amplifier Base for the Swords Crescent Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double amplifierBase = 0;
    @ConfigDoc(value = "Controls Amplifier Factor for the Swords Crescent Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double amplifierFactor = 2;
    @ConfigDoc(value = "Controls Duration Ticks Base for the Swords Crescent Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double durationTicksBase = 120;
    @ConfigDoc(value = "Controls Duration Ticks Factor for the Swords Crescent Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double durationTicksFactor = 180;
    @ConfigDoc(value = "Controls Xp Per Guard for the Swords Crescent Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerGuard = 8;
    @ConfigDoc(value = "Masterwork: most absorption tiers that kills while the guard is still up stack above the normal tier.", impact = "Higher values let a kill streak build a bigger guard.")
    int masterworkExtraTiers = 2;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
