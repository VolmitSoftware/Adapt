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

package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.integration.HiddenVein;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

public class PickaxeVeinminer extends SimpleAdaptation<PickaxeVeinminer.Config> {
  private static final Rgb VEIN_SPARK = new Rgb(180, 220, 255);
  public static final Id ID = Id.adapt("pickaxe/veinminer");
  private static final List<VeinListener> VEIN_LISTENERS = new CopyOnWriteArrayList<>();
  public PickaxeVeinminer() {
    super(ID);
    registerConfiguration(PickaxeVeinminer.Config.class);
    setLocalizationKey("adapt.pickaxe.vein_miner");
    setIcon(Id.minecraft("iron_pickaxe"));
    setInterval(8484);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("diamond_pickaxe"))
        .key("challenge_pickaxe_veinminer_2500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("diamond_pickaxe"))
        .key("challenge_pickaxe_veinminer_20")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_pickaxe_veinminer_2500", "pickaxe.veinminer.ores-veinmined", 2500, 500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, PickaxePreferences.TRIGGER, PickaxePreferences.MATERIALS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.GREEN, "", level + getConfig().baseRange, 2);
  }

  private int getRadius(int lvl) {
    return lvl + getConfig().baseRange;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    if (VEIN_MINED.get(e.block()) || (BonusBreaks.isActive(p) && masterworked(p))) {
      return;
    }

    ItemRef tool = p.inventory().mainHand();
    if (!preference(p, PickaxePreferences.TRIGGER).accepts(p.isSneaking()) || !ItemKinds.isPickaxe(tool)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    if (!PickaxeVein.isVeinminable(e.block().type())) {
      chainHiddenVein(e.block(), p, level);
      return;
    }
    BlockRef block = e.block();
    if (!preference(p, PickaxePreferences.MATERIALS).accepts(block.type())) {
      return;
    }
    Id targetFamily = PickaxeVein.veinFamily(block.type());
    int range = getRadius(level) + (getSkill() instanceof SkillPickaxes pickaxes ? pickaxes.veinminerBonusRange(p) : 0);
    List<BlockRef> siblings = PickaxeVein.siblings(this, p, block, range, getConfig().maxBlocks, Veinbreaker.gap(this, p));
    Id ore = block.type();
    AdaptApi.scheduler().runEntity(p, () -> mineConnectedVein(p, block, ore, targetFamily, siblings), 1);
  }

  /**
   * The connected natural ore of {@code origin}'s family that Veinminer would take for {@code owner}, origin left out,
   * up to {@code cap} blocks, skipping blocks a player placed. Empty when Veinminer is not registered.
   */
  public static List<BlockRef> vein(PlayerRef owner, BlockRef origin, int cap) {
    PickaxeVeinminer veinminer = AdaptApi.content().adaptation(ID).filter(PickaxeVeinminer.class::isInstance)
        .map(PickaxeVeinminer.class::cast).orElse(null);
    if (veinminer == null || cap <= 0 || !PickaxeVein.isVeinminable(origin.type())) {
      return List.of();
    }
    int radius = veinminer.getRadius(Math.max(1, veinminer.getActiveLevel(owner)));
    List<BlockRef> vein = PickaxeVein.siblings(veinminer, owner, origin, radius, cap + 1);
    vein.removeIf(Mutations::farmed);
    return vein.size() > cap ? new ArrayList<>(vein.subList(0, cap)) : vein;
  }

  /** Hears every Veinminer and Motherlode vein once it finished, with the blocks it broke. */
  public static Subscription onVeinBroken(VeinListener listener) {
    VEIN_LISTENERS.add(listener);
    return () -> VEIN_LISTENERS.remove(listener);
  }

  /** Tells the {@link #onVeinBroken} listeners a vein of {@code ore} from {@code origin} broke {@code broken}. */
  public static void veinBroken(PlayerRef player, Id ore, BlockRef origin, Set<BlockRef> broken) {
    if (broken.isEmpty()) {
      return;
    }
    Set<BlockRef> cells = Set.copyOf(broken);
    for (VeinListener listener : VEIN_LISTENERS) {
      listener.broken(player, ore, origin, cells);
    }
  }

  private void mineConnectedVein(PlayerRef player, BlockRef origin, Id ore, Id targetFamily, List<BlockRef> siblings) {
    Set<BlockRef> brokenCells = new LinkedHashSet<>();
    int successful = PickaxeVein.breakSiblings(this, player, origin, targetFamily, siblings,
        (Id type) -> preference(player, PickaxePreferences.MATERIALS).accepts(type),
        (BlockRef sibling, BlockStateRef blockData, int broken) -> {
          brokenCells.add(sibling);
          boolean sound = (broken & 3) == 0;
          float pitch = (float) (0.8D + Math.min(0.5D, broken * 0.02D));
          cue(sibling.center(), new FxCue(PickaxesDeclarations.CUE_VEIN_CRUMB, FxArgs.builder().id("block", blockData.type())
                  .vector("to", origin.center().position()).flag("sound", sound).number("pitch", pitch).build()),
              FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
                FxEmitter crumble = fallback.particle(Particles.blockCrack(blockData), 3, 0, 0, 0, 0.25, 0.0);
                if (sound) {
                  crumble.sound(Sounds.BLOCK_STONE_BREAK, 0.5f, pitch);
                }
              });
        }, (int done) -> veinBroken(player, ore, origin, brokenCells));
    completeVeinFeedback(player, origin, successful);
    if (successful > 0 && masterworked(player)) {
      findNextVein(player, origin.location(), targetFamily);
    }
  }

  /** Looks around a finished vein for the nearest ore of the same family and lights that vein for {@code player}. */
  private void findNextVein(PlayerRef player, Loc origin, Id family) {
    int radius = Math.max(1, getConfig().masterworkNextVeinRadius);
    int side = (radius * 2) + 1;
    BlockScan.around(origin)
        .radius(radius)
        .denseRadius(radius)
        .maxSamples(side * side * side)
        .maxResults(1)
        .matching((Id type) -> PickaxeVein.veinFamily(type).equals(family))
        .onComplete((BlockScan.Result result) -> {
          if (result.matches().isEmpty()) {
            return;
          }
          BlockScan.Match match = result.matches().getFirst();
          AdaptApi.scheduler().runEntity(player, () -> showNextVein(player, result.world(), match, family));
        })
        .build()
        .submit(this, player.uuid());
  }

  private void showNextVein(PlayerRef player, WorldRef world, BlockScan.Match match, Id family) {
    if (!player.isOnline() || !player.world().uid().equals(world.uid())) {
      return;
    }
    BlockRef found = world.blockAt(match.x(), match.y(), match.z());
    if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(found.location()))
        || !PickaxeVein.veinFamily(found.type()).equals(family)) {
      return;
    }
    int ticks = getConfig().masterworkNextVeinGlowTicks;
    PickaxeQuarrySense.showOre(this, player, found.location(), found.type(), PickaxeQuarrySense.oreColor(found.type()), ticks);
    for (BlockRef block : PickaxeVein.siblings(this, player, found, getConfig().masterworkNextVeinRadius,
        getConfig().maxBlocks)) {
      PickaxeQuarrySense.showOre(this, player, block.location(), block.type(), PickaxeQuarrySense.oreColor(block.type()),
          ticks);
    }
  }

  private void completeVeinFeedback(PlayerRef player, BlockRef origin, int successful) {
    if (successful <= 0) {
      return;
    }
    PlayerProfile adaptPlayer = getPlayer(player);
    if (adaptPlayer == null) {
      return;
    }
    addStat(player, "pickaxe.veinminer.ores-veinmined", successful);
    double ringRadius = Math.min(4.0D, 0.8D + (successful * 0.03D));
    cue(origin.center(), new FxCue(PickaxesDeclarations.CUE_VEIN, FxArgs.builder().integer("count", successful)
            .id("block", origin.type()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          Looks.waveRig(this, origin.center().add(0, -0.3D, 0), 0.3D, ringRadius, 8, VEIN_SPARK, FxKind.AESTHETIC, player);
          fallback.chord(Sounds.BLOCK_AMETHYST_CLUSTER_BREAK, 0.7f, 0.9f, Sounds.BLOCK_DEEPSLATE_BREAK, 0.5f, 0.6f);
        });
    if (successful < 20) {
      return;
    }
    cue(player, new FxCue(PickaxesDeclarations.CUE_VEIN_CROWN, FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> {
          Looks.gatherRig(this, player.location(), 0.8D, 2.0D, 12, fallback.color(), FxKind.AESTHETIC, player);
          fallback.sound(Sounds.ENTITY_PLAYER_LEVELUP, 0.4f, 2.0f);
        });
    if (AdaptApi.settings().advancements()
        && !adaptPlayer.isGranted(getId(), "challenge_pickaxe_veinminer_20")) {
      adaptPlayer.grant(getId(), "challenge_pickaxe_veinminer_20");
    }
  }

  private void chainHiddenVein(BlockRef block, PlayerRef p, int level) {
    PickaxePreferences.Materials selection = preference(p, PickaxePreferences.MATERIALS);
    if (selection != PickaxePreferences.Materials.ALL) {
      boolean accepted = false;
      for (HiddenVein target : Integrations.hiddenVeins(block.location(), 1)) {
        if (sameBlock(target.location(), block) && selection.accepts(target.display())) {
          accepted = true;
          break;
        }
      }
      if (!accepted) {
        return;
      }
    }
    List<BlockRef> siblings = Integrations.hiddenVeinSiblings(block);
    if (siblings.isEmpty()) {
      return;
    }

    int radius = getRadius(level);
    int radiusSquared = radius * radius;
    Loc origin = block.location();
    Id originType = block.type();
    List<BlockRef> targets = new ArrayList<>();
    for (BlockRef sibling : siblings) {
      Loc siblingLocation = sibling.location();
      if ((!AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(siblingLocation))
          && siblingLocation.distanceSquared(origin) <= radiusSquared
          && canBlockBreak(p, siblingLocation)) {
        targets.add(sibling);
      }
    }

    if (targets.isEmpty()) {
      return;
    }

    AdaptApi.scheduler().runEntity(p, () -> {
      if (!p.isOnline() || getActiveLevel(p) <= 0
          || !p.world().uid().equals(block.world().uid())
          || (AdaptApi.scheduler().isRegionized()
          && (!AdaptApi.scheduler().owns(p) || !AdaptApi.scheduler().owns(block.location())))
          || block.type().equals(originType)) {
        return;
      }
      int successful = 0;
      for (BlockRef target : targets) {
        if (!p.isOnline()
            || !p.world().uid().equals(target.world().uid())
            || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(target.location()))
            || !canBlockBreak(p, target.location())
            || VEIN_MINED.get(target)) {
          continue;
        }
        VEIN_MINED.add(target);
        try {
          if (ProtectionProbes.attemptBlockBreak(p, target)) {
            successful++;
          }
        } finally {
          VEIN_MINED.remove(target);
        }
      }
      if (successful > 0) {
        addStat(p, "pickaxe.veinminer.ores-veinmined", successful);
        int glints = Math.min(12, successful * 2);
        cue(block.center(), new FxCue(PickaxesDeclarations.CUE_HIDDEN_VEIN, FxArgs.builder().integer("count", glints)
                .build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(Particles.WAX_ON, glints, 0, 0.3, 0, 0.4, 0.02)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.5f, 1.4f));
      }
    }, 1);
  }

  /** Sees a finished vein: its ore, the swung origin and the sibling blocks it broke. */
  @FunctionalInterface
  public interface VeinListener {
    void broken(PlayerRef player, Id ore, BlockRef origin, Set<BlockRef> broken);
  }

  private static boolean sameBlock(Loc location, BlockRef block) {
    return location.world() != null && location.world().uid().equals(block.world().uid())
        && location.blockX() == block.x() && location.blockY() == block.y() && location.blockZ() == block.z();
  }

  @ConfigDescription("Break connected ore veins, or connected obsidian, at once while sneaking.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Base Range for the Pickaxe Veinminer adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseRange = 2;
    @ConfigDoc(value = "Maximum blocks mined by one Veinminer activation.", impact = "Higher values allow larger artificial veins but increase the worst-case block update cost.")
    int maxBlocks = 64;
    @ConfigDoc(value = "Blocks around a finished masterworked vein searched for the next vein of the same ore.", impact = "Higher values find veins farther away at a higher block-read cost.")
    int masterworkNextVeinRadius = 6;
    @ConfigDoc(value = "Ticks the next vein glows after a masterworked vein finishes.", impact = "Higher values keep the next vein lit longer.")
    int masterworkNextVeinGlowTicks = 100;

    public Config() {
      baseCost = 7;
      costFactor = 0.7;
      initialCost = 6;
    }
  }
}
