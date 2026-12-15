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

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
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
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

public class AxeWoodVeinminer extends SimpleAdaptation<AxeWoodVeinminer.Config> {
  public static final Id ID = Id.adapt("axe/wood_veinminer");
  public AxeWoodVeinminer() {
    super(ID);
    registerConfiguration(AxeWoodVeinminer.Config.class);
    setLocalizationKey("adapt.axe.wood_miner");
    setIcon(Id.minecraft("diamond_axe"));
    setInterval(5849);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("oak_log"))
        .key("challenge_axe_wood_vein_2500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("diamond_axe"))
        .key("challenge_axe_wood_vein_cascade")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_axe_wood_vein_2500", "axe.wood-veinminer.logs-veinmined", 2500, 500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, AxePreferences.TRIGGER, AxePreferences.WORK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.axe.wood_miner.lore1").resolve());
    statLore(v, TextFormat.GREEN, "", level + getConfig().baseRange, 2);
    v.addLore(TextFormat.ITALIC + Text.key("adapt.axe.wood_miner.lore3").resolve());
  }

  /** The Woodsman amounts its joint-effect text names. */
  public Map<String, String> woodsmanValues() {
    return Map.of("reach", String.valueOf(Math.max(0, getConfig().masteryWoodsmanReach)));
  }

  private int getRadius(int lvl) {
    return lvl + getConfig().baseRange;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (VEIN_MINED.get(e.block()) || Integrations.isFellingBreak(e)) {
      return;
    }

    PlayerRef p = e.player();
    ItemRef tool = p.inventory().mainHand();
    if (!preference(p, AxePreferences.TRIGGER).accepts(p.isSneaking()) || !ItemKinds.isAxe(tool) || !AxeFelling.isWood(e.block().type())) {
      return;
    }

    if (!hasActiveAdaptation(p)) {
      return;
    }

    VEIN_MINED.add(e.block());
    BlockRef block = e.block();
    Id blockType = block.type();
    BlockStateRef logData = block.state();
    boolean masterworked = masterworked(p);
    int cap = masterworked ? Math.max(getConfig().maxBlocks, getConfig().masterworkMaxBlocks) : getConfig().maxBlocks;
    int radius = (masterworked ? Math.max(getRadius(getActiveLevel(p)), getConfig().masterworkRange) : getRadius(getActiveLevel(p)))
        + Woodsman.reach(this, p);
    boolean crown = p.isSneaking();
    int maxBlocks = Math.max(1, (int) Math.floor(cap * preference(p, AxePreferences.WORK).multiplier()));
    Set<BlockRef> blockMap = AxeFelling.scanWood(this, p, block, radius, maxBlocks);

    Set<BlockRef> siblings = new HashSet<>(blockMap);
    siblings.remove(block);
    boolean scheduled = AdaptApi.scheduler().runEntity(
        p,
        () -> mineWood(p, block, blockType, logData, siblings, crown ? radius : 0),
        1
    );
    if (!scheduled) {
      VEIN_MINED.remove(block);
    }
  }

  /** Breaks the logs, and with a {@code crownRadius} above 0 the Woodsman canopy within it. */
  private void mineWood(PlayerRef player, BlockRef origin, Id blockType, BlockStateRef logData,
                        Set<BlockRef> targets, int crownRadius) {
    Loc originLocation = origin.location();
    if (!player.isOnline() || getActiveLevel(player) <= 0
        || !player.world().uid().equals(origin.world().uid())
        || (AdaptApi.scheduler().isRegionized()
        && (!AdaptApi.scheduler().owns(player) || !AdaptApi.scheduler().owns(originLocation)))
        || origin.type().equals(blockType)) {
      VEIN_MINED.remove(origin);
      return;
    }

    ItemRef tool = player.inventory().mainHand();
    if (!ItemKinds.isAxe(tool)) {
      VEIN_MINED.remove(origin);
      return;
    }

    FxAttach bite = Fx.attach(this, player, new FxCue(AxesDeclarations.CUE_VEIN_BITE, FxArgs.builder()
        .vector("at", originLocation.add(0.5D, 0.5D, 0.5D).position()).id("block", logData.type()).build()), FxKind.AESTHETIC, player);
    if (bite.active()) {
      AdaptApi.scheduler().runEntity(player, bite::end, 5L, bite::end);
    } else {
      GearRigs.stroke(BrushPath.CUT, this, originLocation.add(0.5D, 0.5D, 0.5D), Vec3.UP, 0.7D, 0.1D, logData.type(), 6, FxKind.AESTHETIC, player,
          GearRigs.EVERYONE);
      timeline(originLocation.add(0.5D, 0.5D, 0.5D), FxKind.AESTHETIC, player)
          .duration(3)
          .priority(FxPriority.GAMEPLAY)
          .cullRadius(24)
          .frame((fx, tick, progress) -> {
            if (tick == 0) {
              fx.sound(Sounds.ITEM_AXE_STRIP, 1.0F, 0.7F);
            }
          })
          .start();
    }
    List<BlockRef> brokenBlocks = AxeFelling.breakAll(this, player, origin, blockType, targets);
    if (crownRadius > 0) {
      Woodsman.canopy(this, player, origin, targets, crownRadius);
    }
    emitWoodFeedback(player, origin, logData, brokenBlocks);
  }

  private void emitWoodFeedback(PlayerRef player, BlockRef origin, BlockStateRef logData,
                                List<BlockRef> brokenBlocks) {
    int logsVeinmined = brokenBlocks.size();
    if (logsVeinmined > 0) {
      addStat(player, "axe.wood-veinminer.logs-veinmined", logsVeinmined);
      int minY = Integer.MAX_VALUE;
      int maxY = Integer.MIN_VALUE;
      double sumX = 0.0D;
      double sumZ = 0.0D;
      for (BlockRef b : brokenBlocks) {
        minY = Math.min(minY, b.y());
        maxY = Math.max(maxY, b.y());
        sumX += b.x();
        sumZ += b.z();
      }
      double climb = maxY - minY;
      int steps = Math.min(10, Math.max(3, logsVeinmined));
      int lastTick = steps - 1;
      Loc cascade = new Loc(origin.world(), (sumX / logsVeinmined) + 0.5D, minY + 0.5D, (sumZ / logsVeinmined) + 0.5D);
      AxeFidelity.cue(this, cascade, AxesDeclarations.CUE_FELL, FxArgs.builder().id("block", logData.type())
          .integer("count", logsVeinmined).number("climb", climb).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player, () -> {
          timeline(cascade, FxKind.AESTHETIC, player)
              .duration(steps)
              .priority(FxPriority.TRANSITION)
              .cullRadius(28)
              .frame((fx, tick, progress) -> {
                fx.particle(Particles.blockCrack(logData), 4, 0.0D, climb * progress, 0.0D, 0.2D, 0.02D);
                if ((tick & 1) == 0) {
                  fx.sound(Sounds.BLOCK_WOOD_BREAK, 0.6F, (float) (0.8D + (0.5D * progress)));
                }
                if (tick == lastTick) {
                  fx.sound(Sounds.ENTITY_RAVAGER_STUNNED, 0.3F, 0.5F);
                }
              })
              .start();
      });
      if (logsVeinmined >= 15 && grantOnce(player, "challenge_axe_wood_vein_cascade")) {
        cue(player.location().add(0.0D, 1.0D, 0.0D), new FxCue(AxesDeclarations.CUE_TROPHY,
                FxArgs.builder().id("block", logData.type()).number("volume", 0.6D).build()),
            FxPriority.TRANSITION, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> fallback
                .column(Particles.TOTEM, 16, 2.0D)
                .chord(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1.1F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.5F));
      }
    }
  }

  @ConfigDescription("Break bulk wood at once while sneaking.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Max Blocks for the Axe Wood Veinminer adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int maxBlocks = 20;
    @ConfigDoc(value = "Controls Base Range for the Axe Wood Veinminer adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseRange = 3;
    @ConfigDoc(value = "Log cap while the Axes skill is masterworked, enough for a large dark oak or jungle tree.", impact = "Higher values let a masterworked break fell bigger trees in one go.")
    int masterworkMaxBlocks = 96;
    @ConfigDoc(value = "Search range in blocks while the Axes skill is masterworked.", impact = "Higher values reach the top of taller trees.")
    int masterworkRange = 32;
    @ConfigDoc(value = "Mastery Woodsman: extra blocks the Wood-Miner and Leaf-Miner reach.", impact = "Higher values fell taller trees and wider canopies.")
    int masteryWoodsmanReach = 4;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
