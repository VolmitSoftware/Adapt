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
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

public class EnchantingBookshelfAttunement extends SimpleAdaptation<EnchantingBookshelfAttunement.Config> {
  private static final Rgb SHELF_GLOW = new Rgb(186, 120, 255);
  public static final Id ID = Id.adapt("enchanting/bookshelf_attunement");
  public static final PlayerPreference<CommonPreferences.Scale> POWER = CommonPreferences.scale("power", Text.key("adapt.enchanting.preferences.enchantingbookshelfattunement.power"));

  private final Cooldowns shimmerCooldown = cooldowns();
  private final OfferPicks picks = new OfferPicks();

  public EnchantingBookshelfAttunement() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("bookshelf"));
    setInterval(1400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bookshelf"))
        .key("challenge_enchanting_bookshelf_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_enchanting_bookshelf_100", "enchanting.bookshelf-attunement.enchants-boosted", 100, 400);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, POWER);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getVirtualPower(level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p)) {
      return;
    }

    int count = Math.min(24, 6 + (getVirtualPower(p) * 2));
    EnchantingCues.play(this, e.table().location().add(0.5D, 1.0D, 0.5D), EnchantingDeclarations.CUE_ATTUNE_COMMIT,
        FxArgs.builder().integer("count", count).build(), FxPriority.TRANSITION, p, (FxEmitter fx) -> {
          TradeLooks.glyphsRig(this, e.table().location().add(0.5D, 0.1D, 0.5D), 1.6D, 0.6D, 0.8D, true, 14, SHELF_GLOW,
              FxKind.AESTHETIC, p);
          fx.sound(Sounds.BLOCK_BEACON_ACTIVATE, 0.5F, 1.3F);
        });
  }

  /** Where offers are only hints, the boosted offers as finally shown are what the taken button grants. */
  @Handle(priority = EventPriority.MONITOR)
  public void remember(PrepareItemEnchantEvent e) {
    PlayerRef p = e.player();
    picks.clear(p);
    if (hasActiveAdaptation(p) && getVirtualPower(p) * preference(p, POWER).multiplier() >= 1D) {
      picks.remember(p, e.offers());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void grant(EnchantItemEvent e) {
    picks.apply(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    picks.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p)) {
      return;
    }

    int power = (int) Math.floor(getVirtualPower(p) * preference(p, POWER).multiplier());
    boolean boosted = EnchantingOffers.boost(e.offers(), power);
    if (boosted) {
      EnchantingCues.commit(p, e.offers());
      addStat(p, "enchanting.bookshelf-attunement.enchants-boosted", 1);
      if (shimmerCooldown.isReady(p.uuid(), 1000L)) {
        shimmerCooldown.mark(p.uuid());
        Loc tableTop = e.table().location().add(0.5D, 1.0D, 0.5D);
        EnchantingCues.play(this, tableTop, EnchantingDeclarations.CUE_ATTUNE,
            EnchantingCues.streamArgs(tableTop.position(), phantomShelves(e.table(), power), "phantom", null),
            FxPriority.AMBIENT, p,
            (FxEmitter fx) -> fx
                .particle(Particles.ENCHANT, 6, 0, 0, 0, 0.4D, 0.05D)
                .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.3F, 1.5F));
      }
    }
  }

  /** Where {@code power} bookshelves would stand around the table, in the vanilla ring two blocks out. */
  static List<Vec3> phantomShelves(BlockRef table, int power) {
    List<Vec3> spots = new ArrayList<>();
    Vec3 center = table.center().position();
    for (int dy = 0; dy <= 1 && spots.size() < power; dy++) {
      for (int dx = -2; dx <= 2 && spots.size() < power; dx++) {
        for (int dz = -2; dz <= 2 && spots.size() < power; dz++) {
          if (Math.max(Math.abs(dx), Math.abs(dz)) == 2) {
            spots.add(center.add(dx, dy, dz));
          }
        }
      }
    }
    return spots;
  }

  private int getVirtualPower(PlayerRef p) {
    int power = getVirtualPower(getActiveLevel(p));
    return masterworked(p) ? Math.max(power, getConfig().masterworkShelves) : power;
  }

  private int getVirtualPower(int level) {
    return Math.max(1, (int) Math.round(getConfig().powerBase + (getLevelPercent(level) * getConfig().powerFactor)));
  }


  @ConfigDescription("Gain virtual bookshelf power to improve enchanting table offer quality.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Power Base for the Enchanting Bookshelf Attunement adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double powerBase = 1;
    @ConfigDoc(value = "Controls Power Factor for the Enchanting Bookshelf Attunement adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double powerFactor = 5;
    @ConfigDoc(value = "Virtual bookshelves Bookshelf Attunement counts as while its skill is masterworked.", impact = "Higher values give better offers at a bare table; 15 matches a full vanilla shelf ring.")
    int masterworkShelves = 15;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 4;
      initialCost = 2;
    }
  }
}
