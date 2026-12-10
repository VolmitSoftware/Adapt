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

package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

public class EnchantingOfferReroll extends SimpleAdaptation<EnchantingOfferReroll.Config> {
  public static final Id ID = Id.adapt("enchanting/offer_reroll");
  public static final PlayerPreference<CommonPreferences.Toggle> CONFIRM = CommonPreferences.toggle("confirmation", Text.key("adapt.enchanting.preferences.enchantingofferreroll.confirmation"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<EnchantingPreferences.Reserve> XP_RESERVE = EnchantingPreferences.reserve("xp-reserve", Text.key("adapt.enchanting.preferences.enchantingofferreroll.xp-reserve"));
  public static final PlayerPreference<EnchantingPreferences.Reserve> LAPIS_RESERVE = EnchantingPreferences.reserve("lapis-reserve", Text.key("adapt.enchanting.preferences.enchantingofferreroll.lapis-reserve"));

  public EnchantingOfferReroll() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("enchanting_table"));
    setInterval(1800);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("enchanting_table"))
        .key("challenge_enchanting_reroll_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("enchanting_table"))
            .key("challenge_enchanting_reroll_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchanting_reroll_100", "enchanting.offer-reroll.rerolls", 100, 300);
    registerMilestone("challenge_enchanting_reroll_1k", "enchanting.offer-reroll.rerolls", 1000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CONFIRM, XP_RESERVE, LAPIS_RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getCooldownTicks(level) * 50D, 1), 1);
    statLore(v, TextFormat.YELLOW, "* ", getLapisCost(level), 2);
    if (getConfig().xpLevelCost > 0) {
      statLore(v, TextFormat.YELLOW, "* ", getConfig().xpLevelCost, Text.key("adapt.enchanting.offer_reroll.lore_cost_xp"));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_AIR) {
      return;
    }

    if (e.hand() != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef p = e.player();
    if (!p.isSneaking()) {
      return;
    }

    BlockRef table = action == InteractAction.RIGHT_CLICK_BLOCK ? e.clickedBlock()
        : p.targetBlock(masterworked(p) ? getConfig().masterworkReach : 5);
    if (reroll(p, table)) {
      e.setCancelled(true);
    }
  }

  private boolean reroll(PlayerRef p, BlockRef table) {
    int level = getActiveLevel(p);
    if (level <= 0 || p.hasCooldown(EnchantingRerolls.ENCHANTING_TABLE)) {
      return false;
    }

    if (table == null || !table.type().equals(EnchantingRerolls.ENCHANTING_TABLE)) {
      return false;
    }

    Loc tableTop = table.location().add(0.5D, 1.0D, 0.5D);
    int xpLevelCost = getConfig().xpLevelCost;
    int lapisCost = getLapisCost(level);
    int lapisNeeded = lapisCost + preference(p, LAPIS_RESERVE).amount();
    if (p.level() - xpLevelCost < preference(p, XP_RESERVE).amount()
        || !EnchantingRerolls.hasLapis(p, lapisNeeded)) {
      HudStatus.show(p, TextFormat.RED + Text.key("adapt.enchanting.offer_reroll.needs")
          .withMarkup("lapis", String.valueOf(lapisNeeded))
          .withMarkup("levels", String.valueOf(xpLevelCost + preference(p, XP_RESERVE).amount())).resolve());
      FxPresets.failFizzle(this, tableTop);
      return false;
    }
    if (preferenceEnabled(p, CONFIRM) && !confirm(p, "reroll:" + blockKey(table), p.inventory().mainHand())) {
      return true;
    }
    EnchantingRerolls.Outcome outcome = EnchantingRerolls.reroll(this, p, lapisCost, xpLevelCost);
    if (outcome == EnchantingRerolls.Outcome.UNPAID) {
      FxPresets.failFizzle(this, tableTop);
      return false;
    }
    if (outcome == EnchantingRerolls.Outcome.FAILED) {
      return false;
    }

    int cooldownTicks = getCooldownTicks(level);
    p.setCooldown(EnchantingRerolls.ENCHANTING_TABLE, cooldownTicks);
    HudStatus.cooldown(p, this, cooldownTicks * 50L);

    rerollSurgeFx(p, tableTop);
    xp(p, getConfig().xpGainOnReroll);
    addStat(p, "enchanting.offer-reroll.rerolls", 1);
    return true;
  }

  private static String blockKey(BlockRef block) {
    return block.world().name() + ":" + block.x() + "," + block.y() + "," + block.z();
  }

  private void rerollSurgeFx(PlayerRef p, Loc tableTop) {
    EnchantingCues.reroll(this, tableTop, AdaptParticles.LAPIS_MOTE.type(), p, (FxEmitter ignored) -> {
      if (!EnchantingCues.registered()) {
        rerollSurgeParticles(p, tableTop);
      }
    });
  }

  private void rerollSurgeParticles(PlayerRef p, Loc tableTop) {
    timeline(tableTop, FxKind.AESTHETIC, p)
        .duration(10)
        .priority(FxPriority.TRANSITION)
        .cullRadius(20.0D)
        .frame((f, tick, progress) -> {
          if (tick < 6) {
            f.particle(Particles.ENCHANT, 4, 0, 0.4D, 0, 0.6D, 0.1D);
          }
          if (tick == 0) {
            Looks.waveRig(this, tableTop.add(0D, -1D, 0D), 1.6D, 0.4D, 6, f.color(), FxKind.AESTHETIC, p);
          }
          if (tick == 5) {
            Looks.gatherRig(this, tableTop, 1.2D, 1.4D, 6, f.color(), FxKind.AESTHETIC, p);
          }
          if (tick == 0) {
            f.particle(Particles.FLASH, 1, 0, 0.5D, 0, 0, 0)
                .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 1.0F, 1.2F);
          }
          if ((tick & 1) == 0 && tick <= 8) {
            f.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, (float) (0.85D + (0.45D * progress)));
          }
          if (tick == 8) {
            f.sound(Sounds.BLOCK_BEACON_POWER_SELECT, 0.4F, 1.0F);
          }
        })
        .start();
  }

  private int getLapisCost(int level) {
    return Math.max(1, (int) Math.round(getConfig().lapisCostBase - (costLevelPercent(level) * getConfig().lapisCostFactor)));
  }

  private int getCooldownTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().cooldownTicksBase - (getLevelPercent(level) * getConfig().cooldownTicksFactor)));
  }

  @ConfigDescription("Sneak-right-click an enchanting table to reroll offers for lapis and XP.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Lapis Cost Base for the Enchanting Offer Reroll adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double lapisCostBase = 4;
    @ConfigDoc(value = "Controls Lapis Cost Factor for the Enchanting Offer Reroll adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double lapisCostFactor = 2;
    @ConfigDoc(value = "Controls Cooldown Ticks Base for the Enchanting Offer Reroll adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksBase = 320;
    @ConfigDoc(value = "Controls Cooldown Ticks Factor for the Enchanting Offer Reroll adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksFactor = 220;
    @ConfigDoc(value = "Controls Xp Level Cost for the Enchanting Offer Reroll adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int xpLevelCost = 1;
    @ConfigDoc(value = "Controls Xp Gain On Reroll for the Enchanting Offer Reroll adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpGainOnReroll = 15;
    @ConfigDoc(value = "Masterwork: how far away, in blocks, a table you look at can be rerolled by sneak-right-clicking air.", impact = "Higher values reach tables from farther away.")
    int masterworkReach = 16;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 4;
      initialCost = 2;
    }
  }
}
