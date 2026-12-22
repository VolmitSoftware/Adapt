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

package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

public class AxeSunder extends SimpleAdaptation<AxeSunder.Config> {
  public static final Id ID = Id.adapt("axe/sunder");
  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.of("adapt", "axe-sunder"), (LivingRef target) -> { },
      this::rewardApplication);
  private final Map<UUID, Long> armorBreak = playerState();

  public AxeSunder() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_axe"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_axe"))
        .key("challenge_axe_sunder_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_axe"))
            .key("challenge_axe_sunder_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_axe_sunder_500", "axe.sunder.stacks-applied", 500, 500);
    registerMilestone("challenge_axe_sunder_5k", "axe.sunder.stacks-applied", 5000, 1800);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.RED, "- ", Format.f(getShredPerStack(level), 1), 1);
    statLore(v, TextFormat.RED, "x ", getMaxStacks(level), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getConfig().durationTicks * 50D, 1), 3);
    double toughnessShred = getShredPerStack(level) * getConfig().toughnessShredPerStackRatio;
    if (toughnessShred > 0D) {
      statLore(v, TextFormat.RED, "- ", Format.f(toughnessShred, 1), 4);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat == null) {
      return;
    }

    int level = combat.level();
    int maxStacks = getMaxStacks(level);
    int added = e.isCritical() && masterworked(combat.attacker()) ? maxStacks : 1;
    int gained = marks.apply(combat.attacker(), combat.target(), maxStacks, getShredPerStack(level),
        getConfig().toughnessShredPerStackRatio, getConfig().durationTicks, added);
    AxeShred.cue(this, AxesDeclarations.CUE_SUNDER_SHRED, combat.attacker(), combat.target(), gained, true);
    ArmorBreaker.shredded(this, armorBreak, combat.attacker(), marks.stacks(combat.target()), maxStacks);
  }

  /** Armor Breaker: axe hits land harder while the bonus of a full shred lasts. */
  @Handle(priority = EventPriority.HIGH)
  public void onArmorBreak(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat != null) {
      double multiplier = ArmorBreaker.multiplier(this, armorBreak, combat.attacker());
      e.setDamage(e.damage() * multiplier);
      if (multiplier > 1D) {
        ArmorBreaker.bite(this, combat.attacker(), combat.target());
      }
    }
  }

  /** Adds one stack at the attacker's Sunder level, on the target's thread; nothing when they have not learned Sunder. */
  void shred(PlayerRef attacker, LivingRef target) {
    int level = getActiveLevel(attacker);
    if (level > 0) {
      int gained = marks.apply(attacker, target, getMaxStacks(level), getShredPerStack(level),
          getConfig().toughnessShredPerStackRatio, getConfig().durationTicks);
      AxeShred.cue(this, AxesDeclarations.CUE_SUNDER_SHRED, attacker, target, gained, true);
      ArmorBreaker.shredded(this, armorBreak, attacker, marks.stacks(target), getMaxStacks(level));
    }
  }

  /** Puts every Sunder stack of {@code attacker} on {@code target} at once, at its Sunder level and at least level 1. */
  public static void shredFully(Skill<?> skill, PlayerRef attacker, LivingRef target) {
    AxeSunder sunder = of(skill);
    if (sunder == null) {
      return;
    }
    int level = Math.max(1, sunder.getActiveLevel(attacker));
    int maxStacks = sunder.getMaxStacks(level);
    int gained = sunder.marks.apply(attacker, target, maxStacks, sunder.getShredPerStack(level),
        sunder.getConfig().toughnessShredPerStackRatio, sunder.getConfig().durationTicks, maxStacks);
    AxeShred.cue(sunder, AxesDeclarations.CUE_SUNDER_SHRED, attacker, target, gained, true);
    ArmorBreaker.shredded(sunder, sunder.armorBreak, attacker, sunder.marks.stacks(target), maxStacks);
  }

  /**
   * Adds one Sunder stack on {@code target} as if the attacker's axe hit landed, at their Sunder level and at least
   * level 1, when they may damage it; the stacks the target holds afterwards, 0 when Sunder is not registered.
   */
  public static int stack(PlayerRef attacker, LivingRef target) {
    AxeSunder sunder = registered();
    if (sunder == null) {
      return 0;
    }
    int level = Math.max(1, sunder.getActiveLevel(attacker));
    int gained = sunder.marks.apply(attacker, target, sunder.getMaxStacks(level), sunder.getShredPerStack(level),
        sunder.getConfig().toughnessShredPerStackRatio, sunder.getConfig().durationTicks);
    AxeShred.cue(sunder, AxesDeclarations.CUE_SUNDER_SHRED, attacker, target, gained, true);
    ArmorBreaker.shredded(sunder, sunder.armorBreak, attacker, sunder.marks.stacks(target), sunder.getMaxStacks(level));
    return sunder.marks.stacks(target);
  }

  /** Sunder stacks {@code target} carries right now; 0 when it carries none or Sunder is not registered. */
  public static int stacks(LivingRef target) {
    AxeSunder sunder = registered();
    return sunder == null ? 0 : sunder.marks.stacks(target);
  }

  private static @Nullable AxeSunder registered() {
    return AdaptApi.content().adaptation(ID).filter(AxeSunder.class::isInstance).map(AxeSunder.class::cast).orElse(null);
  }

  /** The Armor Breaker amounts its joint-effect text names. */
  public Map<String, String> armorBreakerValues() {
    return Map.of("bonus", Format.pc(getConfig().masteryArmorBreakerDamageBonus, 0),
        "time", Format.duration((double) getConfig().masteryArmorBreakerMillis, 0));
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    if (!masterworked) {
      armorBreak.remove(player.uuid());
    }
  }

  /** The Sunder adaptation registered under {@code skill}, or null when it has none. */
  public static @Nullable AxeSunder of(Skill<?> skill) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof AxeSunder sunder) {
        return sunder;
      }
    }
    return null;
  }

  private void rewardApplication(PlayerRef attacker) {
    addStat(attacker, "axe.sunder.stacks-applied", 1);
    xp(attacker, getConfig().xpPerStack);
  }

  public double getShredPerStack(int level) {
    return getConfig().shredPerStackBase + (getLevelPercent(level) * getConfig().shredPerStackFactor);
  }

  public int getMaxStacks(int level) {
    return Math.max(1, getConfig().maxStacksBase + (int) Math.round(getLevelPercent(level) * getConfig().maxStacksFactor));
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @ConfigDescription("Axe hits shred a target's armor in stacking layers that fade over time.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Armor points removed per Sunder stack before level scaling.", impact = "Higher values make each stack strip more armor.")
    double shredPerStackBase = 1.5;
    @ConfigDoc(value = "Extra armor points per stack granted by leveling.", impact = "Higher values reward leveling with deeper armor shred.")
    double shredPerStackFactor = 1.5;
    @ConfigDoc(value = "Fraction of each stack's armor shred also removed from armor toughness.", impact = "Higher values make Sunder bite harder against heavily armored targets; 0 disables toughness shredding.")
    double toughnessShredPerStackRatio = 0.5;
    @ConfigDoc(value = "Base maximum Sunder stacks before level scaling.", impact = "Higher values allow more stacks at low levels.")
    int maxStacksBase = 2;
    @ConfigDoc(value = "Additional maximum stacks granted at maximum level.", impact = "Higher values let higher levels reach more stacks.")
    int maxStacksFactor = 3;
    @ConfigDoc(value = "Ticks a Sunder application lasts before that layer decays.", impact = "Higher values keep shredded armor down longer between hits.")
    int durationTicks = 120;
    @ConfigDoc(value = "XP granted per Sunder stack applied.", impact = "Higher values accelerate skill progression from shredding armor.")
    double xpPerStack = 3;
    @ConfigDoc(value = "Mastery Armor Breaker: extra axe damage while a full shred's bonus lasts, as a fraction.", impact = "Higher values make axe hits after a full shred hit harder.")
    double masteryArmorBreakerDamageBonus = 0.15;
    @ConfigDoc(value = "Mastery Armor Breaker: how long the bonus of a full shred lasts, in milliseconds.", impact = "Higher values keep the bonus up longer.")
    long masteryArmorBreakerMillis = 4000L;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
