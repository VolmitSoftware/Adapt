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

import art.arcane.adapt.content.fx.GearRigs;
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
import java.util.Set;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

public class AxeLeafVeinminer extends SimpleAdaptation<AxeLeafVeinminer.Config> {
  public static final Id ID = Id.adapt("axe/leaf_veinminer");
  public AxeLeafVeinminer() {
    super(ID);
    registerConfiguration(AxeLeafVeinminer.Config.class);
    setLocalizationKey("adapt.axe.leaf_miner");
    setIcon(Id.minecraft("birch_leaves"));
    setInterval(5849);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("oak_leaves"))
        .key("challenge_axe_leaf_5k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_axe_leaf_5k", "axe.leaf-veinminer.leaves-broken", 5000, 400);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, AxePreferences.TRIGGER, AxePreferences.WORK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.axe.leaf_miner.lore1").resolve());
    statLore(v, TextFormat.GREEN, "", level + getConfig().baseRange, 2);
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
    if (!preference(p, AxePreferences.TRIGGER).accepts(p.isSneaking()) || !ItemKinds.isAxe(tool)) {
      return;
    }

    Id blockType = e.block().type();
    if (!AxeFelling.isFoliage(blockType) || !hasActiveAdaptation(p)) {
      return;
    }

    if (!canBlockBreak(p, e.block().location())) {
      return;
    }

    VEIN_MINED.add(e.block());

    BlockRef block = e.block();
    BlockStateRef leafData = block.state();
    double scale = masterworked(p) ? getConfig().masterworkReachMultiplier : 1D;
    int radius = (int) Math.round(getRadius(getActiveLevel(p)) * scale) + Woodsman.reach(this, p);
    int maxBlocks = Math.max(1, (int) Math.floor(getConfig().maxBlocks * scale * preference(p, AxePreferences.WORK).multiplier()));
    Set<BlockRef> blockMap = AxeFelling.floodFoliage(this, p, block, radius, maxBlocks);

    Set<BlockRef> siblings = new HashSet<>(blockMap);
    siblings.remove(block);
    boolean scheduled = AdaptApi.scheduler().runEntity(
        p,
        () -> mineLeaves(p, block, blockType, leafData, siblings, radius),
        1
    );
    if (!scheduled) {
      VEIN_MINED.remove(block);
    }
  }

  private void mineLeaves(PlayerRef player, BlockRef origin, Id blockType, BlockStateRef leafData,
                          Set<BlockRef> targets, int radius) {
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

    cue(player.eyeLocation(), new FxCue(AxesDeclarations.CUE_LEAF_SWEEP, FxArgs.builder().vector("to", origin.location().add(0.5D, 0.5D, 0.5D).position())
            .id("block", leafData.type()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          GearRigs.streak(this, player.eyeLocation(), origin.location().add(0.5D, 0.5D, 0.5D).position(), GearRigs.LEAVES, 0.12D, 8,
              FxKind.AESTHETIC, player, GearRigs.FALLBACK);
          fallback.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.2F);
        });
    List<BlockRef> brokenBlocks = AxeFelling.breakAll(this, player, origin, blockType, targets);
    emitLeafFeedback(player, origin, leafData, brokenBlocks, radius);
  }

  private void emitLeafFeedback(PlayerRef player, BlockRef origin, BlockStateRef leafData,
                                List<BlockRef> brokenBlocks, int radius) {
    int leavesBroken = brokenBlocks.size();
    if (leavesBroken > 0) {
      addStat(player, "axe.leaf-veinminer.leaves-broken", leavesBroken);
      double sumX = 0.0D;
      double sumY = 0.0D;
      double sumZ = 0.0D;
      for (BlockRef selected : brokenBlocks) {
        sumX += selected.x();
        sumY += selected.y();
        sumZ += selected.z();
      }
      Loc center = new Loc(origin.world(), (sumX / leavesBroken) + 0.5D, (sumY / leavesBroken) + 0.5D, (sumZ / leavesBroken) + 0.5D);
      double extent = Math.min(3.0D, 1.0D + (radius * 0.35D));
      AxeFidelity.cue(this, center, AxesDeclarations.CUE_LEAF_FALL, FxArgs.builder().id("block", leafData.type())
          .integer("count", leavesBroken).number("extent", extent).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player, () -> {
          timeline(center, FxKind.AESTHETIC, player)
              .duration(8)
              .priority(FxPriority.TRANSITION)
              .cullRadius(24)
              .frame((fx, tick, progress) -> {
                fx.particle(Particles.blockCrack(leafData), 3, 0.0D, extent * 0.4D * (1.0D - progress), 0.0D, extent, 0.02D);
                if (tick == 0) {
                  fx.chord(Sounds.BLOCK_AZALEA_LEAVES_BREAK, 0.7F, 1.0F, Sounds.BLOCK_GRASS_BREAK, 0.4F, 1.3F);
                }
                if ((tick & 1) == 0) {
                  fx.particle(Particles.VILLAGER_HAPPY, 1, 0.0D, 0.0D, 0.0D, extent, 0.0D);
                }
              })
              .start();
      });
      if (leavesBroken >= 40) {
        cue(center, new FxCue(AxesDeclarations.CUE_CANOPY_CLEAR, FxArgs.EMPTY),
            FxPriority.AMBIENT, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> fallback
                .burst(Particles.VILLAGER_HAPPY, 6, 0.4D)
                .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.5F));
      }
    }
  }



  /** The most leaves a masterworked break takes, before the player's work preference. */
  int masterworkCap() {
    return Math.max(1, (int) Math.floor(getConfig().maxBlocks * getConfig().masterworkReachMultiplier));
  }

  @ConfigDescription("Break bulk leaves at once while sneaking.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Base Range for the Axe Leaf Veinminer adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseRange = 5;
    @ConfigDoc(value = "Controls Max Blocks for the Axe Leaf Veinminer adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int maxBlocks = 128;
    @ConfigDoc(value = "Multiplier on the leaf radius and block cap while the Axes skill is masterworked.", impact = "Higher values let a masterworked break strip larger canopies.")
    double masterworkReachMultiplier = 2;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
