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
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;


public class NetherWitherHarvest extends SimpleAdaptation<NetherWitherHarvest.Config> {
  public static final Id ID = Id.adapt("nether/wither_harvest");
  private static final Id WITHER_SKELETON = Id.minecraft("wither_skeleton");
  private static final Id WITHER_SKELETON_SKULL = Id.minecraft("wither_skeleton_skull");

  public NetherWitherHarvest() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("bone"));
    setInterval(5000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bone"))
        .key("challenge_nether_harvest_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("wither_skeleton_skull"))
            .key("challenge_nether_harvest_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_nether_harvest_100", "nether.wither-harvest.skeletons-harvested", 100, 300);
    registerMilestone("challenge_nether_harvest_2500", "nether.wither-harvest.skeletons-harvested", 2500, 1000);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getBonusBones(level), 1);
    statLore(v, getBonusCoal(level), 2);
    statLore(v, Format.pc(getSkullChance(level), 1), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef p = NetherSkeletonHarvest.harvester(this, e);
    if (p == null) {
      return;
    }

    withAdaptedPlayer(p, () -> {
      int level = getActiveLevel(p);
      if (level <= 0) {
        return;
      }

      boolean skull = NetherSkeletonHarvest.harvest(this, p, e, getBonusBones(level), getBonusCoal(level), getSkullChance(level));
      addStat(p, "nether.wither-harvest.skeletons-harvested", 1);
      xp(p, getConfig().xpPerHarvest);
      if (skull) {
        xp(p, getConfig().xpOnSkull);
      }
    });
  }

  /**
   * Adds Wither Harvest's bonus bones and coal at the owner's level to {@code drops} of a wither skeleton someone else
   * killed for them, and rolls its skull only when none dropped. Pays no XP; the caller settles rewards. False when the
   * owner does not hold Wither Harvest or {@code skeleton} is not a wither skeleton.
   */
  public boolean harvest(PlayerRef owner, LivingRef skeleton, List<ItemRef> drops) {
    int level = isEnabled() ? getActiveLevel(owner) : 0;
    if (level <= 0 || !WITHER_SKELETON.equals(skeleton.type())) {
      return false;
    }
    ItemOps items = AdaptApi.platform().host().items();
    drops.add(items.create(Id.minecraft("bone"), getBonusBones(level)));
    drops.add(items.create(Id.minecraft("coal"), getBonusCoal(level)));
    boolean skull = false;
    if (!containsSkull(drops) && ThreadLocalRandom.current().nextDouble() <= getSkullChance(level)) {
      drops.add(items.create(WITHER_SKELETON_SKULL, 1));
      skull = true;
    }
    boolean bonusSkull = skull;
    AxeFidelity.cue(this, skeleton.location(), NetherDeclarations.Cues.SOUL_HARVEST,
        FxArgs.builder().flag("skull", skull).build(),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, () -> harvestFx(this, owner, skeleton, bonusSkull));
    return true;
  }

  private static boolean containsSkull(List<ItemRef> drops) {
    for (ItemRef drop : drops) {
      if (drop != null && WITHER_SKELETON_SKULL.equals(drop.type())) {
        return true;
      }
    }
    return false;
  }

  private int getBonusBones(int level) {
    return bonusAmount(getLevelPercent(level), getConfig().bonusBonesBase, getConfig().bonusBonesFactor);
  }

  private int getBonusCoal(int level) {
    return bonusAmount(getLevelPercent(level), getConfig().bonusCoalBase, getConfig().bonusCoalFactor);
  }

  private double getSkullChance(int level) {
    return skullChance(getLevelPercent(level), getConfig().skullChanceBase, getConfig().skullChanceFactor, getConfig().maxSkullChance);
  }

  public static int bonusAmount(double levelPercent, double base, double factor) {
    return Math.max(1, (int) Math.round(base + (levelPercent * factor)));
  }

  public static double skullChance(double levelPercent, double base, double factor, double cap) {
    return Math.min(cap, base + (levelPercent * factor));
  }


  static void harvestFx(Adaptation<?> owner, PlayerRef p, LivingRef skeleton, boolean skull) {
    if (skull) {
      Fx.now(owner, skeleton.location().add(0D, 1.0D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, p)
          .column(Particles.END_ROD, 4, 1.4D)
          .particle(Particles.SOUL, 4, 0D, 0.3D, 0D, 0.2D, 0.0D)
          .chord(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.5F, 1.2F, Sounds.ENTITY_WITHER_SKELETON_DEATH, 0.4F, 1.3F);
    } else {
      Fx.now(owner, skeleton.location().add(0D, 0.6D, 0D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p)
          .particle(Particles.SOUL, 3, 0.2D, 0.2D, 0.2D, 0.15D, 0.0D)
          .particle(Particles.SMOKE, 2, 0D, 0.1D, 0D, 0.15D, 0.0D)
          .sound(Sounds.ENTITY_WITHER_SKELETON_HURT, 0.4F, 1.1F);
    }
  }

  @ConfigDescription("Wither skeletons yield extra bones and coal, with slightly improved skull odds.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Bonus Bones Base for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusBonesBase = 1;
    @ConfigDoc(value = "Controls Bonus Bones Factor for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusBonesFactor = 2;
    @ConfigDoc(value = "Controls Bonus Coal Base for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusCoalBase = 0.5;
    @ConfigDoc(value = "Controls Bonus Coal Factor for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusCoalFactor = 2;
    @ConfigDoc(value = "Controls Skull Chance Base for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double skullChanceBase = 0.03;
    @ConfigDoc(value = "Controls Skull Chance Factor for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double skullChanceFactor = 0.12;
    @ConfigDoc(value = "Controls Max Skull Chance for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxSkullChance = 0.15;
    @ConfigDoc(value = "Controls Xp Per Harvest for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerHarvest = 12;
    @ConfigDoc(value = "Controls Xp On Skull for the Nether Wither Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpOnSkull = 40;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }
}
