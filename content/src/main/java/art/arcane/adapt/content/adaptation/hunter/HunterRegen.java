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

package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityCharge;
import art.arcane.adapt.api.ability.AbilityRefundReason;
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
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class HunterRegen extends SimpleAdaptation<HunterRegen.Config> {
  public static final Id ID = Id.adapt("hunter/regen");
  private static final Id HUNGER = Id.minecraft("hunger");
  private static final Id POISON = Id.minecraft("poison");
  private final Cooldowns fxCooldown = cooldowns();

  public HunterRegen() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("axolotl_bucket"));
    setInterval(9744);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("golden_apple"))
        .key("challenge_hunter_regen_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_hunter_regen_500", "hunter.regen.health-regened", 500, 400);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, HunterPreferences.RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GRAY + Text.key("adapt.hunter.regen.lore1").resolve());
    statLore(v, level, 2);
    statLore(v, TextFormat.RED, "- ", HunterStruck.penaltyLevel(getConfig().baseHungerFromLevel, level), 3);
    statLore(v, TextFormat.GRAY, "* ", level, 4);
    statLore(v, TextFormat.GRAY, "* ", level, 5);
    statLore(v, TextFormat.GRAY, "- ", level, TextFormat.RED, Text.key("adapt.hunter.penalty.lore1"));

  }


  @Handle
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && isAdaptableDamageCause(e) && HunterStruck.landed(e)) {
      boon(p);
    }
  }

  @Handle
  public void onCornered(EntityDamageByEntityEvent e) {
    PlayerRef p = Cornered.striker(this, e);
    if (p != null) {
      boon(p);
    }
  }

  private void boon(PlayerRef p) {
    int level = HunterStruck.raised(this, p, getActiveLevel(p));
    if (level <= 0 || HunterStruck.suppressed(this, p)) {
      return;
    }

    if (!getConfig().useConsumable) {
      if (p.foodLevel() == 0) {
        starvePenalty(p, level);
      } else if (applyBuff(p, level)) {
        addPotionStacks(p, HUNGER, getConfig().baseHungerFromLevel - costLevel(level),
            getConfig().baseHungerDuration * costLevel(level), getConfig().stackHungerPenalty);
        recordActivation(p);
      }
      return;
    }

    Id material = HunterConsumables.resolve(getConfig().consumable);
    if (material == null) {
      return;
    }
    if (!p.inventory().contains(material, 1)) {
      starvePenalty(p, level);
      return;
    }
    if (!canApplyBuff(p) || !activateWithConsumable(p, material, level)) {
      return;
    }
    recordActivation(p);
  }

  private boolean activateWithConsumable(PlayerRef p, Id material, int level) {
    AtomicBoolean defaultApplied = new AtomicBoolean();
    AbilityCharge charge = payItemCostDeferred(p, "consumable", AdaptApi.platform().host().items().create(material), 1, () -> {
      if (!p.inventory().contains(material, 1) || !applyBuff(p, level)) {
        return false;
      }
      p.inventory().removeItem(material, 1);
      defaultApplied.set(true);
      return true;
    });
    if (!charge.allowed()) {
      return false;
    }
    if (defaultApplied.get()) {
      settleCost(charge.activationId());
      return true;
    }
    if (!applyBuff(p, level)) {
      refundCost(charge.activationId(), AbilityRefundReason.ACTIVATION_FAILED);
      return false;
    }
    settleCost(charge.activationId());
    return true;
  }

  private boolean canApplyBuff(PlayerRef p) {
    return HunterStruck.canRegenerate(p, getConfig().stackBuff);
  }

  private boolean applyBuff(PlayerRef p, int level) {
    return HunterStruck.regenerate(this, p, amplifier(p, level), getConfig().baseEffectbyLevel * level, getConfig().stackBuff);
  }

  /** Masterworked, the amplifier rises by up to {@code masterworkLowHealthAmplifier} as health falls. */
  private int amplifier(PlayerRef p, int level) {
    int amplifier = HunterStruck.amplifier(level);
    if (!masterworked(p)) {
      return amplifier;
    }
    return amplifier + (int) Math.round(HunterStruck.lowHealthBonus(getConfig().masterworkLowHealthAmplifier, p.health() / p.maxHealth()));
  }

  private void recordActivation(PlayerRef p) {
    addStat(p, "hunter.regen.health-regened", 1);
    activateFx(p);
  }

  private void starvePenalty(PlayerRef p, int level) {
    if (getConfig().poisonPenalty) {
      addPotionStacks(p, POISON, getConfig().basePoisonFromLevel - costLevel(level),
          getConfig().baseHungerDuration, getConfig().stackPoisonPenalty);
    }
    starveFx(p);
  }

  private void activateFx(PlayerRef p) {
    if (!fxCooldown.isReady(p.uuid(), 1200L)) {
      return;
    }
    fxCooldown.mark(p.uuid());
    cue(p, FxCue.of(HunterFidelity.CUE_REGEN), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter emitter) -> emitter
        .dustHelix(SkillMaterial.HUNTER_BLOOD, 0.45D, 1.0D, 3, 0D, 0.8F)
        .sound(Sounds.BLOCK_HONEY_BLOCK_SLIDE, 0.25F, 0.7F));
  }

  private void starveFx(PlayerRef p) {
    if (!fxCooldown.isReady(p.uuid(), 1200L)) {
      return;
    }
    fxCooldown.mark(p.uuid());
    FxPresets.failFizzle(this, p);
  }


  @ConfigDescription("Gain regeneration when struck, at the cost of hunger.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Use Consumable for the Hunter Regen adaptation.", impact = "True enables this behavior and false disables it.")
    boolean useConsumable = false;
    @ConfigDoc(value = "Controls Poison Penalty for the Hunter Regen adaptation.", impact = "True enables this behavior and false disables it.")
    boolean poisonPenalty = true;
    @ConfigDoc(value = "Controls Stack Hunger Penalty for the Hunter Regen adaptation.", impact = "True enables this behavior and false disables it.")
    boolean stackHungerPenalty = false;
    @ConfigDoc(value = "Controls Stack Poison Penalty for the Hunter Regen adaptation.", impact = "True enables this behavior and false disables it.")
    boolean stackPoisonPenalty = false;
    @ConfigDoc(value = "Controls Stack Buff for the Hunter Regen adaptation.", impact = "True enables this behavior and false disables it.")
    boolean stackBuff = false;
    @ConfigDoc(value = "Controls Base Effectby Level for the Hunter Regen adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseEffectbyLevel = 30;
    @ConfigDoc(value = "Controls Base Hunger From Level for the Hunter Regen adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseHungerFromLevel = 10;
    @ConfigDoc(value = "Controls Base Hunger Duration for the Hunter Regen adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseHungerDuration = 50;
    @ConfigDoc(value = "Controls Base Poison From Level for the Hunter Regen adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int basePoisonFromLevel = 6;
    @ConfigDoc(value = "Controls Consumable for the Hunter Regen adaptation.", impact = "Changing this alters the identifier or text used by the feature.")
    String consumable = "ROTTEN_FLESH";
    @ConfigDoc(value = "Extra regeneration levels a masterworked Hunter gets when struck near death, scaled down to none at full health.", impact = "Higher values heal faster at low health.")
    int masterworkLowHealthAmplifier = 2;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
