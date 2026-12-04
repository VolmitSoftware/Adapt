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

package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import java.util.concurrent.ThreadLocalRandom;
public class BlockingTemperedGuard extends SimpleAdaptation<BlockingTemperedGuard.Config> {
  public static final Id ID = Id.adapt("blocking/tempered_guard");
  private final Map<UUID, Long> naturalHits = playerState();

  public BlockingTemperedGuard() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("anvil"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("anvil"))
        .key("challenge_blocking_tempered_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_ingot"))
            .key("challenge_blocking_tempered_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_blocking_tempered_500", "blocking.tempered-guard.durability-repaired", 500, 500);
    registerMilestone("challenge_blocking_tempered_5k", "blocking.tempered-guard.durability-repaired", 5000, 2000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BlockingPreferences.SHIELD, BlockingPreferences.ARMOR);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getRepairChance(level), 0), 1);
    statLore(v, Format.f(getRepairAmount(level), 0), 2);
    statLore(v, Format.pc(getConfig().maxWearShareRepaired, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    BlockingTemper.noteBlockedHit(naturalHits, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemDamageEvent e) {
    if (!isShieldDamage(e.item()) || e.damage() <= 0) {
      return;
    }

    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (!BlockingTemper.spendBlockedHit(naturalHits, p) || level <= 0) {
      return;
    }

    if (!(ThreadLocalRandom.current().nextDouble() < getRepairChance(level))) {
      return;
    }

    int amount = getRepairAmount(level);
    int cap = getWearCap(e.damage());
    AdaptApi.scheduler().runEntity(p, () -> applyRepair(p, amount, cap), 1);
  }

  private void applyRepair(PlayerRef p, int amount, int cap) {
    if (!p.isOnline()) {
      return;
    }

    PlayerInventoryRef inventory = p.inventory();
    int repaired = preferenceEnabled(p, BlockingPreferences.SHIELD) ? BlockingTemper.repairShield(this, inventory, Math.min(amount, cap)) : 0;
    int left = Math.min(amount, cap - repaired);
    repaired += left > 0 && preferenceEnabled(p, BlockingPreferences.ARMOR) ? (masterworked(p) ? BlockingTemper.repairMostWornArmor(inventory, left)
        : BlockingTemper.repairArmor(this, inventory, left)) : 0;
    if (repaired <= 0) {
      return;
    }

    addStat(p, "blocking.tempered-guard.durability-repaired", repaired);
    xp(p, repaired * getConfig().xpPerDurabilityRepaired);
    temperGlint(this, p);
  }

  public static void temperGlint(Adaptation<?> owner, PlayerRef p) {
    temperGlint(owner, p, BlockingDeclarations.CUE_TEMPER);
  }

  /** The repair flash on the shield, drawn as {@code cue} where the client can play it. */
  public static void temperGlint(Adaptation<?> owner, PlayerRef p, Id cue) {
    GuardFx.cue(owner, p.location().add(0, 1.2D, 0), cue, GuardFx.toward(p.location().direction()), FxPriority.AMBIENT, p, (FxEmitter fx) -> fx
        .particle(Particles.WAX_ON, 3, 0, 0.2D, 0, 0.15D, 0.02D)
        .particle(Particles.ENCHANT, 2, 0, 0.3D, 0, 0.1D, 0.05D)
        .sound(Sounds.BLOCK_ANVIL_LAND, 0.25F, 1.8F));
  }

  public static boolean isShieldDamage(ItemRef item) {
    return item != null && BlockingShields.isShield(item);
  }

  private double getRepairChance(int level) {
    return Math.min(getConfig().maxRepairChance, getConfig().repairChanceBase + (getLevelPercent(level) * getConfig().repairChanceFactor));
  }

  /** At least 1, so light hits can still temper; the repair chance keeps that below the wear on average. */
  private int getWearCap(int wear) {
    return Math.max(1, (int) Math.floor(wear * getConfig().maxWearShareRepaired));
  }

  private int getRepairAmount(int level) {
    return Math.max(1, (int) Math.round(getConfig().repairAmountBase + (getLevelPercent(level) * getConfig().repairAmountFactor)));
  }


  @ConfigDescription("Blocked hits can temper your gear, restoring a sliver of shield and armor durability.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Repair Chance Base for the Blocking Tempered Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double repairChanceBase = 0.15;
    @ConfigDoc(value = "Controls Repair Chance Factor for the Blocking Tempered Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double repairChanceFactor = 0.4;
    @ConfigDoc(value = "Controls Max Repair Chance for the Blocking Tempered Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxRepairChance = 0.55;
    @ConfigDoc(value = "Controls Repair Amount Base for the Blocking Tempered Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double repairAmountBase = 2;
    @ConfigDoc(value = "Controls Repair Amount Factor for the Blocking Tempered Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double repairAmountFactor = 6;
    @ConfigDoc(value = "Controls Xp Per Durability Repaired for the Blocking Tempered Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerDurabilityRepaired = 2.0;
    @ConfigDoc(value = "Most of a blocked hit's shield wear one temper can restore, shared between shield and armor.", impact = "Higher values repair more per hit; at 1 or more a lucky temper undoes the whole hit.")
    double maxWearShareRepaired = 0.75;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
