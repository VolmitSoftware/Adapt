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

package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.XpSource;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.adaptation.architect.ArchitectElevator;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.content.adaptation.architect.ArchitectGlass;
import art.arcane.adapt.content.adaptation.architect.ArchitectGravityShift;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.ArchitectScaffolder;
import art.arcane.adapt.content.adaptation.architect.ArchitectSmartShape;
import art.arcane.adapt.content.adaptation.architect.ArchitectSteadyHands;
import art.arcane.adapt.content.adaptation.architect.ArchitectStonecutterSavant;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.adaptation.architect.HighSteel;
import art.arcane.adapt.content.adaptation.architect.SiteStores;
import art.arcane.adapt.content.adaptation.architect.blocks.ArchitectFuel;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class SkillArchitect extends SimpleSkill<SkillArchitect.Config> {
  public static final Id ID = Id.adapt("architect");
  private final XpSource place = xpSource("place", Text.key("adapt.xp_guide.architect.place"));
  private static final int MASTER_PLAN_PACE = 16;
  private final Cooldowns highBuildPing = cooldowns();

  public SkillArchitect() {
    super(ID);
    xpNote(Text.key("adapt.xp_guide.architect.throw"));
    registerConfiguration(Config.class);
    setColor(SkillMaterial.ARCHITECT.primary());
    setInterval(3100);
    setIcon(Id.minecraft("iron_bars"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("brick")).key("challenge_place_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED).child(AdaptAdvancement.builder()
            .icon(Id.minecraft("brick"))
            .key("challenge_place_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED).child(AdaptAdvancement.builder()
                .icon(Id.minecraft("nether_brick"))
                .key("challenge_place_50k")
                .frame(AdvancementFrame.CHALLENGE)
                .visibility(AdvancementVisibility.PARENT_GRANTED)
                .build())
            .build())
        .build());
    registerMilestone("challenge_place_1k", "blocks.placed", 1000, () -> getConfig().challengePlace1kReward);
    registerMilestone("challenge_place_5k", "blocks.placed", 5000, () -> getConfig().challengePlace1kReward);
    registerMilestone("challenge_place_50k", "blocks.placed", 50000, () -> getConfig().challengePlace1kReward);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_pickaxe")).key("challenge_demolish_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("tnt"))
            .key("challenge_demolish_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_demolish_500", "blocks.broken", 500, () -> getConfig().challengePlace1kReward);
    registerMilestone("challenge_demolish_5k", "blocks.broken", 5000, () -> getConfig().challengePlace1kReward * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("gold_ingot")).key("challenge_value_placed_10k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond"))
            .key("challenge_value_placed_100k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_value_placed_10k", "blocks.placed.value", 10000, () -> getConfig().challengePlace1kReward);
    registerMilestone("challenge_value_placed_100k", "blocks.placed.value", 100000, () -> getConfig().challengePlace1kReward * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("tnt_minecart")).key("challenge_demolish_val_5k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("end_crystal"))
            .key("challenge_demolish_val_50k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_demolish_val_5k", "architect.demolish.value", 5000, () -> getConfig().challengePlace1kReward);
    registerMilestone("challenge_demolish_val_50k", "architect.demolish.value", 50000, () -> getConfig().challengePlace1kReward * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("scaffolding")).key("challenge_high_build_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("lightning_rod"))
            .key("challenge_high_build_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_high_build_100", "architect.builds.high", 100, () -> getConfig().challengePlace1kReward);
    registerMilestone("challenge_high_build_1k", "architect.builds.high", 1000, () -> getConfig().challengePlace1kReward * 2);

    setIcon(Id.minecraft("smithing_table"));
    registerAdaptation(ArchitectGlass.ID, ArchitectGlass::new);
    registerAdaptation(ArchitectFoundation.ID, ArchitectFoundation::new);
    registerAdaptation(ArchitectPlacement.ID, ArchitectPlacement::new);
    registerAdaptation(ArchitectWirelessRedstone.ID, ArchitectWirelessRedstone::new);
    registerAdaptation(ArchitectElevator.ID, ArchitectElevator::new);
    registerAdaptation(ArchitectSmartShape.ID, ArchitectSmartShape::new);
    registerAdaptation(ArchitectScaffolder.ID, ArchitectScaffolder::new);
    registerAdaptation(ArchitectSupplyLine.ID, ArchitectSupplyLine::new);
    registerAdaptation(ArchitectSteadyHands.ID, ArchitectSteadyHands::new);
    registerAdaptation(ArchitectChalkLine.ID, ArchitectChalkLine::new);
    registerAdaptation(ArchitectDemolition.ID, ArchitectDemolition::new);
    registerAdaptation(ArchitectStonecutterSavant.ID, ArchitectStonecutterSavant::new);
    registerAdaptation(ArchitectBrickbat.ID, ArchitectBrickbat::new);
    registerAdaptation(ArchitectGravityShift.ID, ArchitectGravityShift::new);
    registerMastery(HighSteel.ID, Text.key("adapt.skill.architect.mastery.high_steel"), HighSteel.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_CHAIN_PLACE, 0.8F));
    registerMastery(SiteStores.ID, Text.key("adapt.skill.architect.mastery.site_stores"), SiteStores.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_BARREL_CLOSE, 1.12F));
    registerGroup(Text.key("adapt.skill.architect.group.building"), List.of(ArchitectPlacement.ID, ArchitectFoundation.ID,
        ArchitectScaffolder.ID, ArchitectSupplyLine.ID, ArchitectSteadyHands.ID, ArchitectSmartShape.ID, ArchitectChalkLine.ID));
    registerGroup(Text.key("adapt.skill.architect.group.working"), List.of(ArchitectGlass.ID, ArchitectDemolition.ID,
        ArchitectStonecutterSavant.ID, ArchitectBrickbat.ID));
    registerGroup(Text.key("adapt.skill.architect.group.moving"), List.of(ArchitectElevator.ID, ArchitectWirelessRedstone.ID,
        ArchitectGravityShift.ID));
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.architect"), Text.key("adapt.mutated.adjective.architect"))
        .fuel(ArchitectFuel::new)
        .toolUpgrade(MasterBuilder.ID, MasterBuilder::new,
            List.of(ArchitectPlacement.ID, ArchitectSupplyLine.ID, ArchitectChalkLine.ID), Set.of(ArchitectPlacement.ID, ArchitectSupplyLine.ID, ArchitectChalkLine.ID))
        .toolUpgrade(Skyhook.ID, Skyhook::new,
            List.of(ArchitectFoundation.ID, ArchitectScaffolder.ID, ArchitectSteadyHands.ID), Set.of(ArchitectFoundation.ID, ArchitectScaffolder.ID, ArchitectSteadyHands.ID))
        .toolUpgrade(WreckingHand.ID, WreckingHand::new,
            List.of(ArchitectDemolition.ID, ArchitectGlass.ID, ArchitectSmartShape.ID), Set.of(ArchitectDemolition.ID, ArchitectGlass.ID, ArchitectSmartShape.ID))
        .sounds(SoundPalette.of(Id.minecraft("block.polished_deepslate.place"), Id.minecraft("block.stone.place"),
            Id.minecraft("block.packed_mud.place"), Id.minecraft("block.scaffolding.step")))
        .tint(Rgb.of(0xf6ecd0))
        // Smart Shape, Stonecutter Savant, Chalk Line and Wireless Redstone.
        .build());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      BlockRef block = e.block();
      if (XpProvenance.placeXpMultiplier(this, block) <= 0D) {
        return;
      }
      if (!ItemKinds.isStorage(AdaptApi.platform().host().items().blockState(block.type()))) {
        double v = getValue(block) * getConfig().xpValueMultiplier;
        PlayerProfile adaptPlayer = getPlayer(p);
        adaptPlayer.addStat("blocks.placed", 1);
        adaptPlayer.addStat("blocks.placed.value", v);
        if (block.y() > 128) {
          adaptPlayer.addStat("architect.builds.high", 1);
          if (highBuildPing.isReady(p.uuid(), 5000)) {
            highBuildPing.mark(p.uuid());
            cue(block.location().add(0.5, 1.0, 0.5), new FxCue(ArchitectDeclarations.Cues.HIGH_BUILD,
                    FxArgs.builder().integer("y", block.y()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
                (FxEmitter fallback) -> fallback
                    .column(Particles.END_ROD, 3, 1.4)
                    .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.25f, 1.9f));
          }
        }

        try {
          double integrity = XpProvenance.placeXpMultiplier(this, block);
          double adjacency = XpProvenance.adjacencyBonusMultiplier(p, block);
          place.award(p, block.location().add(0.5, 0.5, 0.5), blockXP(block, getConfig().xpBase + v) * integrity * adjacency);
        } catch (Exception ignored) {
          AdaptApi.log().verbose("Failed to give XP to " + p.name() + " for placing " + block.type().path().toUpperCase(Locale.ROOT));
        }
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      if (XpProvenance.breakXpMultiplier(this, e.block()) <= 0D) {
        return;
      }
      PlayerProfile adaptPlayer = getPlayer(p);
      adaptPlayer.addStat("blocks.broken", 1);
      adaptPlayer.addStat("architect.demolish.value", getValue(e.block()));
    });
  }



  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("side", String.valueOf(getConfig().masterworkPlanSide));
  }

  @Override
  public Map<String, String> masterworkCapstoneValues() {
    return Map.of("side", String.valueOf(getConfig().capstonePlanSide));
  }

  @Override
  public Map<String, String> masteryPerkValues(Id mastery) {
    if (HighSteel.ID.equals(mastery)) {
      return Map.of("range", Format.f(getConfig().highSteelRange, 0), "hold", String.valueOf(getConfig().highSteelMaxHoldSeconds));
    }
    if (SiteStores.ID.equals(mastery)) {
      for (Adaptation<?> adaptation : getAdaptations()) {
        if (adaptation instanceof ArchitectDemolition eraser) {
          return Map.of("blocks", Integer.toString(eraser.siteStoresRowBlocks()));
        }
      }
    }
    return Map.of();
  }

  /** High Steel: how far, in blocks, the owner may stand from a temporary block it holds. */
  public double highSteelRange() {
    return getConfig().highSteelRange;
  }

  /** High Steel: ticks between checks of whether the owner still holds a temporary block past its timer. */
  public int highSteelCheckTicks() {
    return getConfig().highSteelCheckTicks;
  }

  /** High Steel: most ticks one temporary block may stand past its timer. */
  public int highSteelMaxHoldTicks() {
    return Math.max(0, getConfig().highSteelMaxHoldSeconds) * 20;
  }

  /**
   * Masterwork perk, Master Plan: sneak-right-clicking with a chalk wand holding a flat rectangle and a block in the off
   * hand fills the rectangle as one Builder's Wand batch, one inventory block per spot.
   */
  @Handle(priority = EventPriority.HIGH)
  public void plan(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.hand() != Hand.MAIN_HAND
        || (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || !masterworked(p) || shouldReturnForPlayer(p)
        || !(BindingRoute.vanilla(p, ArchitectDeclarations.BIND_CHALK_FILL) ? p.isSneaking()
        : BindingRoute.down(p, ArchitectDeclarations.BIND_CHALK_FILL))) {
      return;
    }
    WandData wand = ChalkWandItem.read(p.inventory().mainHand());
    ItemRef off = p.inventory().offHand();
    BlockStateRef state = ArchitectBuilds.placedState(off);
    if (wand == null || state == null || !isRectangle(wand)) {
      return;
    }
    e.setCancelled(true);
    List<BlockRef> canvas = masterPlan(p, wand);
    ArchitectPlacement wandOwner = ArchitectBuilds.find(ArchitectPlacement.ID, ArchitectPlacement.class);
    List<BlockRef> open = canvas.isEmpty() || wandOwner == null || BuildBatches.isRunning(p) ? List.of()
        : ArchitectBuilds.openSpots(p.world(), points(canvas));
    if (open.isEmpty()) {
      fx(p.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p).sound(Sounds.BLOCK_DISPENSER_FAIL, 0.4f, 1.0f);
      return;
    }
    BuildBatch.Builder batch = BuildBatch.of(wandOwner, p)
        .pace(MASTER_PLAN_PACE)
        .undoable(WreckingHand.kept(p))
        .onDone((BuildResult result) -> {
          HudStatus.show(p, ArchitectBuilds.report(result));
          WreckingHand.site(p, result.blocks());
        });
    ItemRef unit = off.copyWithAmount(1);
    for (BlockRef spot : open) {
      batch.place(spot, state, unit);
    }
    if (BuildBatches.start(batch.build())) {
      fx(open.getFirst().center(), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p).sound(ArchitectBuilds.setSound(state), 0.6f, 1.0f);
    }
  }

  /**
   * Every block of the wand's flat Chalk Line rectangle, in the player's world and inside the build height, when the
   * player is masterworked and no side is longer than {@code masterworkPlanSide}, or {@code capstonePlanSide} with the
   * capstone; else none.
   */
  public List<BlockRef> masterPlan(PlayerRef p, @Nullable WandData wand) {
    if (wand == null || !masterworked(p) || !isRectangle(wand) || !p.world().uid().equals(wand.plan().worldId())) {
      return List.of();
    }
    Point first = wand.plan().points().getFirst();
    Point second = wand.plan().points().get(1);
    int side = capstone(p) ? getConfig().capstonePlanSide : getConfig().masterworkPlanSide;
    int minX = Math.min(first.x(), second.x());
    int minY = Math.min(first.y(), second.y());
    int minZ = Math.min(first.z(), second.z());
    int maxX = Math.max(first.x(), second.x());
    int maxY = Math.max(first.y(), second.y());
    int maxZ = Math.max(first.z(), second.z());
    if (maxX - minX >= side || maxY - minY >= side || maxZ - minZ >= side
        || minY < p.world().minHeight() || maxY >= p.world().maxHeight()) {
      return List.of();
    }
    List<BlockRef> blocks = new ArrayList<>();
    for (int y = minY; y <= maxY; y++) {
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          blocks.add(p.world().blockAt(x, y, z));
        }
      }
    }
    return blocks;
  }

  /** A finished box guide one block thick along some axis: a floor, a ceiling or an upright wall. */
  private static boolean isRectangle(WandData wand) {
    if (wand.mode() != Mode.CUBE || wand.plan() == null || wand.plan().points().size() != 2) {
      return false;
    }
    Point first = wand.plan().points().getFirst();
    Point second = wand.plan().points().get(1);
    return first.x() == second.x() || first.y() == second.y() || first.z() == second.z();
  }

  private static List<Point> points(List<BlockRef> blocks) {
    List<Point> points = new ArrayList<>(blocks.size());
    for (BlockRef block : blocks) {
      points.add(new Point(block.x(), block.y(), block.z()));
    }
    return points;
  }

  protected static class Config extends SkillConfig {
    @ConfigDoc(value = "Controls Challenge Place1k Reward for the Architect skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengePlace1kReward = 1750;
    @ConfigDoc(value = "Controls Xp Value Multiplier for the Architect skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpValueMultiplier = 1.5;
    @ConfigDoc(value = "Controls Xp Base for the Architect skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpBase = 3;
    @ConfigDoc(value = "Masterwork: longest side, in blocks, of a Chalk Line rectangle Master Plan fills or turns.", impact = "Higher values allow larger canvases per click.")
    int masterworkPlanSide = 16;
    @ConfigDoc(value = "Capstone: longest side, in blocks, of a Chalk Line rectangle Master Plan fills or turns.", impact = "Higher values allow larger canvases per click.")
    int capstonePlanSide = 24;
    @ConfigDoc(value = "High Steel: how far, in blocks, the owner may stand from their temporary scaffolds and foundations to keep them standing past their timer.", impact = "Higher values let the owner wander farther before the blocks dissolve.")
    double highSteelRange = 10;
    @ConfigDoc(value = "High Steel: ticks between checks of whether the owner is still in range of a held temporary block.", impact = "Lower values dissolve blocks sooner after the owner leaves, at a small cost per block.")
    int highSteelCheckTicks = 20;
    @ConfigDoc(value = "High Steel: most seconds one temporary scaffold or foundation may stand past its timer, however close the owner stays.", impact = "Higher values let held blocks stand longer; 0 turns the hold off.")
    int highSteelMaxHoldSeconds = 300;

    public Config() {
    }
  }
}
