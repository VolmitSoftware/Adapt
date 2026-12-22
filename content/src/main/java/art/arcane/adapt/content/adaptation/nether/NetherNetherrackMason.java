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

package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class NetherNetherrackMason extends SimpleAdaptation<NetherNetherrackMason.Config> {
  public static final Id ID = Id.adapt("nether/netherrack_mason");
  public static final PlayerPreference<CommonPreferences.Toggle> MINING = CommonPreferences.toggle("mining", Text.key("adapt.nethernetherrackmason.preferences.preference_mining"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> DROPS = CommonPreferences.toggle("drops", Text.key("adapt.nethernetherrackmason.preferences.preference_drops"), CommonPreferences.Toggle.ON);

  private static final Set<Id> MASON_BLOCKS = Set.of(Id.minecraft("netherrack"), Id.minecraft("basalt"),
      Id.minecraft("polished_basalt"), Id.minecraft("smooth_basalt"), Id.minecraft("blackstone"),
      Id.minecraft("polished_blackstone"), Id.minecraft("gilded_blackstone"), Id.minecraft("chiseled_polished_blackstone"),
      Id.minecraft("polished_blackstone_bricks"), Id.minecraft("cracked_polished_blackstone_bricks"));
  /** Blocks a masterworked Nether also mines faster, never with a bonus drop. */
  private static final Set<Id> MASTERWORK_HASTE_BLOCKS = Set.of(Id.minecraft("nether_bricks"),
      Id.minecraft("cracked_nether_bricks"), Id.minecraft("chiseled_nether_bricks"), Id.minecraft("red_nether_bricks"),
      Id.minecraft("crimson_nylium"), Id.minecraft("warped_nylium"), Id.minecraft("soul_sand"), Id.minecraft("soul_soil"),
      Id.minecraft("magma_block"), Id.minecraft("nether_quartz_ore"), Id.minecraft("nether_gold_ore"),
      Id.minecraft("ancient_debris"));

  public NetherNetherrackMason() {
    super(ID);
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("blackstone"));
    setInterval(1500);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("netherrack"))
        .key("challenge_nether_mason_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("gilded_blackstone"))
            .key("challenge_nether_mason_25k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_nether_mason_1k", "nether.netherrack-mason.blocks-mined", 1000, 300);
    registerMilestone("challenge_nether_mason_25k", "nether.netherrack-mason.blocks-mined", 25000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, MINING, DROPS);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    AdaptAttributeService.get().removeAll(player.player(), getId().toString());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getHasteTier(level), 1);
    statLore(v, Format.pc(getBonusDropChance(level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    if (!preferenceEnabled(e.player(), MINING)) {
      return;
    }
    PlayerRef p = e.player();
    withAdaptedPlayer(p, e, () -> {
      Id type = e.block().type();
      if (!isMasonBlock(type) && !(MASTERWORK_HASTE_BLOCKS.contains(type) && masterworked(p))) {
        return;
      }

      long now = System.currentTimeMillis();
      if (getStorageLong(p, "masonHasteNext", 0L) > now && getStorageLong(p, "masonHasteUntil", 0L) > now) {
        return;
      }

      int hasteDurationTicks = getConfig().hasteDurationTicks;
      if (hasteDurationTicks <= 0) {
        return;
      }

      int level = getActiveLevel(p);
      AdaptAttributeService.get().applyTimed(p, getId().toString(), "haste", Attributes.BLOCK_BREAK_SPEED, breakSpeedBonus(getHasteTier(level)), AttributeOperation.ADD_MULTIPLIED_TOTAL, hasteDurationTicks);
      setStorage(p, "masonHasteNext", now + getConfig().hasteRefreshMillis);
      setStorage(p, "masonHasteUntil", now + (hasteDurationTicks * 50L));
      HudStatus.duration(p.uuid(), this, now, hasteDurationTicks * 50L);
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!preferenceEnabled(e.player(), DROPS)) {
      return;
    }
    PlayerRef p = e.player();
    Id material = e.block().type();
    if (!isMasonBlock(material) || !ItemKinds.isPickaxe(p.inventory().mainHand())
        || XpProvenance.hasPermanentPlayerModification(e.block())) {
      return;
    }

    Loc dropAt = e.block().location().add(0.5D, 0.5D, 0.5D);
    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      addStat(p, "nether.netherrack-mason.blocks-mined", 1);
      xp(p, getConfig().xpPerBlock);

      if (ThreadLocalRandom.current().nextDouble() > getBonusDropChance(level)) {
        return;
      }

      ItemRef bonus = bonusDropFor(material);
      AdaptApi.scheduler().runAt(dropAt, () -> {
        if (dropAt.world() != null) {
          dropAt.world().dropItemNaturally(dropAt.position(), bonus);
        }
      });
      xp(p, getConfig().xpOnBonusDrop);
      cue(dropAt, new FxCue(NetherDeclarations.Cues.BRIMSTONE_GRIT, FxArgs.EMPTY), FxPriority.GAMEPLAY,
          FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
          .burst(Particles.LAVA, 3, 0.25D)
          .particle(Particles.CRIT, 4, 0D, 0.1D, 0D, 0.2D, 0.1D)
          .sound(Sounds.BLOCK_NETHERRACK_BREAK, 0.6F, 1.3F));
    });
  }

  /**
   * The break speed share Netherrack Mason's haste gives the player on {@code block}: 0 when the block is not one it
   * hastens, the adaptation is not held or the mining preference is off.
   */
  public double speedBonus(PlayerRef player, Id block) {
    int level = isEnabled() ? getActiveLevel(player) : 0;
    if (level <= 0 || !preferenceEnabled(player, MINING)
        || !isMasonBlock(block) && !(MASTERWORK_HASTE_BLOCKS.contains(block) && masterworked(player))) {
      return 0D;
    }
    return breakSpeedBonus(getHasteTier(level));
  }

  private ItemRef bonusDropFor(Id mined) {
    ItemOps items = AdaptApi.platform().host().items();
    if (ThreadLocalRandom.current().nextDouble() < getConfig().premiumDropChance) {
      return switch (ThreadLocalRandom.current().nextInt(4)) {
        case 0 -> items.create(Id.minecraft("gold_nugget"), 1 + ThreadLocalRandom.current().nextInt(2));
        case 1 -> items.create(Id.minecraft("quartz"), 1);
        case 2 -> items.create(Id.minecraft("iron_nugget"), 1 + ThreadLocalRandom.current().nextInt(3));
        default -> items.create(Id.minecraft("nether_brick"), 1);
      };
    }

    return items.create(mined, 1);
  }

  private boolean isMasonBlock(Id type) {
    return MASON_BLOCKS.contains(type);
  }

  private int getHasteTier(int level) {
    return hasteTier(getLevelPercent(level), getConfig().hasteTierBase, getConfig().hasteTierFactor);
  }

  private double getBonusDropChance(int level) {
    return bonusDropChance(getLevelPercent(level), getConfig().bonusDropChanceBase, getConfig().bonusDropChanceFactor, getConfig().maxBonusDropChance);
  }

  static int hasteTier(double levelPercent, double base, double factor) {
    return Math.max(1, (int) Math.round(base + (levelPercent * factor)));
  }

  static double breakSpeedBonus(int tier) {
    return 0.20D * Math.max(1, tier);
  }

  static double bonusDropChance(double levelPercent, double base, double factor, double cap) {
    return Math.min(cap, base + (levelPercent * factor));
  }


  @ConfigDescription("Mine netherrack, basalt, and blackstone faster with occasional bonus drops.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Haste Tier Base for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double hasteTierBase = 1;
    @ConfigDoc(value = "Controls Haste Tier Factor for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double hasteTierFactor = 1.5;
    @ConfigDoc(value = "Controls Haste Duration Ticks for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int hasteDurationTicks = 120;
    @ConfigDoc(value = "Controls Haste Refresh Millis for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long hasteRefreshMillis = 4000;
    @ConfigDoc(value = "Controls Bonus Drop Chance Base for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDropChanceBase = 0.08;
    @ConfigDoc(value = "Controls Bonus Drop Chance Factor for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDropChanceFactor = 0.35;
    @ConfigDoc(value = "Controls Max Bonus Drop Chance for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxBonusDropChance = 0.4;
    @ConfigDoc(value = "Controls Premium Drop Chance for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double premiumDropChance = 0.25;
    @ConfigDoc(value = "Controls Xp Per Block for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerBlock = 1.5;
    @ConfigDoc(value = "Controls Xp On Bonus Drop for the Nether Netherrack Mason adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpOnBonusDrop = 5;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }
}
