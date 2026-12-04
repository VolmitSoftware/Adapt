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

package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

public class StealthUmbralRecovery extends SimpleAdaptation<StealthUmbralRecovery.Config> {
  public static final Id ID = Id.adapt("stealth/umbral_recovery");

  public StealthUmbralRecovery() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("cooked_beef"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("beef"))
        .key("challenge_stealth_umbral_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("cooked_beef"))
            .key("challenge_stealth_umbral_2k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_stealth_umbral_200", "stealth.umbral-recovery.recoveries", 200, 400);
    registerMilestone("challenge_stealth_umbral_2k", "stealth.umbral-recovery.recoveries", 2000, 1500);
  }

  static int computeRefund(double base, double factor, double percent) {
    return Math.max(1, (int) Math.round(base + (percent * factor)));
  }

  static int computeExtensionTicks(double base, double factor, double percent) {
    return Math.max(1, (int) Math.round(base + (percent * factor)));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRefund(level), 0), 1);
    statLore(v, Format.duration(getExtensionTicks(level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || GolemKillCredit.isGolemKill(e.entity()) || !killer.isSneaking()
        || !MobOrigin.paysKillReward(getSkill(), killer, e.entity())) {
      return;
    }

    int level = getActiveLevel(killer);
    if (level <= 0) {
      return;
    }

    int refund = getRefund(level);
    int extension = getExtensionTicks(level);
    int maxInvisibility = Math.max(extension, getConfig().maxInvisibilityTicks);
    Loc corpse = e.entity().location().add(0, 0.8D, 0);
    AdaptApi.scheduler().runEntity(killer, () -> applyRecovery(killer, corpse, refund, extension, maxInvisibility));
  }

  private void applyRecovery(PlayerRef p, Loc corpse, int refund, int extension, int maxInvisibility) {
    if (!p.isOnline()) {
      return;
    }

    boolean recovered = false;
    if (p.foodLevel() < 20) {
      p.setFoodLevel(Math.min(20, p.foodLevel() + refund));
      p.setSaturation(Math.min(p.foodLevel(), p.saturation() + refund));
      recovered = true;
    }

    boolean extended = false;
    EffectInstance current = p.effect(StealthFx.hide());
    if (current != null) {
      int newDuration = Math.min(maxInvisibility, current.durationTicks() + extension);
      if (newDuration > current.durationTicks()) {
        p.addEffect(EffectInstance.of(StealthFx.hide(), newDuration, current.amplifier()).withParticles(false).withIcon(false));
        extended = true;
      }
    } else if (masterworked(p)) {
      p.addEffect(EffectInstance.of(StealthFx.hide(), Math.min(maxInvisibility, extension), 0).withParticles(false).withIcon(false));
      extended = true;
    }

    if (!recovered && !extended) {
      return;
    }

    addStat(p, "stealth.umbral-recovery.recoveries", 1);
    xp(p, getConfig().xpOnRecovery);
    Loc chest = p.eyeLocation();
    int happy = extended ? 3 : 1;
    cue(chest, new FxCue(StealthDeclarations.cue("umbral_recovery"), StealthFx.toward(chest, corpse).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .burst(Particles.SMOKE, 4, 0.2D)
            .particle(Particles.VILLAGER_HAPPY, happy, 0, 0.2D, 0, 0.1D, 0)
            .sound(Sounds.ENTITY_GENERIC_EAT, 0.35F, 1.4F));
  }

  private int getRefund(int level) {
    return computeRefund(getConfig().refundBase, getConfig().refundFactor, getLevelPercent(level));
  }

  private int getExtensionTicks(int level) {
    return computeExtensionTicks(getConfig().extensionTicksBase, getConfig().extensionTicksFactor, getLevelPercent(level));
  }

  @ConfigDescription("Kills made while sneaking refund hunger and extend any active invisibility window.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base hunger points refunded per sneaking kill.", impact = "Higher values restore more food per kill.")
    double refundBase = 2;
    @ConfigDoc(value = "Extra hunger points refunded gained across levels.", impact = "Higher values refund more food at higher levels.")
    double refundFactor = 4;
    @ConfigDoc(value = "Base invisibility extension per sneaking kill, in ticks.", impact = "Higher values extend active invisibility longer per kill.")
    double extensionTicksBase = 40;
    @ConfigDoc(value = "Extra invisibility extension gained across levels, in ticks.", impact = "Higher values extend invisibility more at higher levels.")
    double extensionTicksFactor = 120;
    @ConfigDoc(value = "Maximum invisibility duration reachable through extension, in ticks.", impact = "Caps how long stacked kills can keep you invisible.")
    int maxInvisibilityTicks = 1200;
    @ConfigDoc(value = "Experience granted per recovery.", impact = "Higher values level the adaptation faster.")
    double xpOnRecovery = 8;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }
}
