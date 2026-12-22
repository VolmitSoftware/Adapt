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
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.XpSource;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.FieldHand;
import art.arcane.adapt.content.adaptation.herbalism.ForagersTable;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCraftableCobweb;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCraftableMushroomBlocks;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismDropToInventory;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismLuck;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismMyconid;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismRootedFooting;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismTerralid;
import art.arcane.adapt.content.adaptation.herbalism.TendedGround;
import art.arcane.adapt.content.adaptation.herbalism.blocks.HerbalismFuel;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerHarvestBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerShearEntityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class SkillHerbalism extends SimpleSkill<SkillHerbalism.Config> {
  public static final Id ID = Id.adapt("herbalism");
  private final XpSource harvest = xpSource("harvest", Text.key("adapt.xp_guide.herbalism.harvest"));
  private final XpSource eat = xpSource("eat", Text.key("adapt.xp_guide.herbalism.eat"));
  private final XpSource shear = xpSource("shear", Text.key("adapt.xp_guide.herbalism.shear"));
  private final XpSource compost = xpSource("compost", Text.key("adapt.xp_guide.herbalism.compost"));
  private static final Id COMPOSTER = Id.minecraft("composter");
  private static final Set<Id> POTION_ITEMS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"), Id.minecraft("tipped_arrow"));
  /** Plants a player places already at a late growth stage, so breaking a placed one is no harvest. */
  private static final Set<Id> PLACED_GROWN = Set.of(Id.minecraft("bamboo"), Id.minecraft("mangrove_propagule"));
  /** Harvest Moon's field steps: the four sides, level and one block up or down. */
  private static final int[][] FIELD_STEPS = {
      {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1},
      {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1},
      {1, -1, 0}, {-1, -1, 0}, {0, -1, 1}, {0, -1, -1}};
  /** Long Rows' steps for cocoa: every block around a pod, so a sweep climbs and circles its trunk. */
  private static final int[][] POD_STEPS = podSteps();
  private static final Id COCOA = Id.minecraft("cocoa");
  private final Cooldowns cooldown = cooldowns();
  private final Cooldowns compostCooldowns = cooldowns();
  /** Keyed by the sheared animal, not the player. */
  private final Cooldowns shornAnimals = cooldowns();


  public SkillHerbalism() {
    super(ID);
    registerConfiguration(Config.class);
    setColor(SkillMaterial.HERBALISM.primary());
    setInterval(3990);
    setIcon(Id.minecraft("wheat"));
    registerAdaptation(HerbalismGrowthAura.ID, HerbalismGrowthAura::new);
    registerAdaptation(HerbalismReplant.ID, HerbalismReplant::new);
    registerAdaptation(HerbalismHungryShield.ID, HerbalismHungryShield::new);
    registerAdaptation(HerbalismHungryHippo.ID, HerbalismHungryHippo::new);
    registerAdaptation(HerbalismDropToInventory.ID, HerbalismDropToInventory::new);
    registerAdaptation(HerbalismLuck.ID, HerbalismLuck::new);
    registerAdaptation(HerbalismMyconid.ID, HerbalismMyconid::new);
    registerAdaptation(HerbalismTerralid.ID, HerbalismTerralid::new);
    registerAdaptation(HerbalismCraftableMushroomBlocks.ID, HerbalismCraftableMushroomBlocks::new);
    registerAdaptation(HerbalismCraftableCobweb.ID, HerbalismCraftableCobweb::new);
    registerAdaptation(HerbalismSeedSower.ID, HerbalismSeedSower::new);
    registerAdaptation(HerbalismCompostCascade.ID, HerbalismCompostCascade::new);
    registerAdaptation(HerbalismRootedFooting.ID, HerbalismRootedFooting::new);
    registerAdaptation(HerbalismBeeShepherd.ID, HerbalismBeeShepherd::new);
    registerAdaptation(HerbalismSporeBloom.ID, HerbalismSporeBloom::new);
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.herbalism"), Text.key("adapt.mutated.adjective.herbalism"))
        .fuel(HerbalismFuel::new)
        .upgrade(Wildgrowth.ID, Wildgrowth::new,
            List.of(HerbalismGrowthAura.ID, HerbalismBeeShepherd.ID, HerbalismSeedSower.ID), Set.of())
        .toolUpgrade(HarvestMoon.ID, HarvestMoon::new,
            List.of(HerbalismReplant.ID, HerbalismCompostCascade.ID, HerbalismLuck.ID), Set.of(HerbalismCompostCascade.ID))
        .upgrade(IronStomach.ID, IronStomach::new, List.of(HerbalismHungryShield.ID, HerbalismHungryHippo.ID), Set.of())
        .sounds(SoundPalette.of(Id.minecraft("block.hanging_roots.break"), Id.minecraft("item.hoe.till"),
            Id.minecraft("block.moss.place"), Id.minecraft("block.grass.step")))
        .tint(Rgb.of(0x5ee89a))
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("cooked_beef"))
        .key("challenge_eat_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("cooked_beef"))
            .key("challenge_eat_1000")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED).child(AdaptAdvancement.builder()
                .icon(Id.minecraft("cooked_beef"))
                .key("challenge_eat_10000")
                .frame(AdvancementFrame.CHALLENGE)
                .visibility(AdvancementVisibility.PARENT_GRANTED)
                .build())
            .build())
        .build());
    registerMilestone("challenge_eat_100", "food.eaten", 100, () -> getConfig().challengeEat100Reward);
    registerMilestone("challenge_eat_1000", "food.eaten", 1000, () -> getConfig().challengeEat1kReward);
    registerMilestone("challenge_eat_10000", "food.eaten", 10000, () -> getConfig().challengeEat1kReward * 2);


    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("cooked_beef"))
        .key("challenge_harvest_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("cooked_beef"))
            .key("challenge_harvest_1000")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_harvest_100", "harvest.blocks", 100, () -> getConfig().challengeHarvest100Reward);
    registerMilestone("challenge_harvest_1000", "harvest.blocks", 1000, () -> getConfig().challengeHarvest1kReward);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wheat_seeds"))
        .key("challenge_plant_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("beetroot_seeds"))
            .key("challenge_plant_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .child(AdaptAdvancement.builder()
                .icon(Id.minecraft("golden_carrot"))
                .key("challenge_plant_5k")
                .frame(AdvancementFrame.CHALLENGE)
                .visibility(AdvancementVisibility.PARENT_GRANTED)
                .build())
            .build())
        .build());
    registerMilestone("challenge_plant_100", "harvest.planted", 100, () -> getConfig().challengePlant100Reward);
    registerMilestone("challenge_plant_1k", "harvest.planted", 1000, () -> getConfig().challengePlant1kReward);
    registerMilestone("challenge_plant_5k", "harvest.planted", 5000, () -> getConfig().challengePlant5kReward);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("composter"))
        .key("challenge_compost_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("bone_meal"))
            .key("challenge_compost_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_compost_50", "harvest.composted", 50, () -> getConfig().challengeCompost50Reward);
    registerMilestone("challenge_compost_500", "harvest.composted", 500, () -> getConfig().challengeCompost500Reward);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shears"))
        .key("challenge_shear_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("white_wool"))
            .key("challenge_shear_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_shear_50", "herbalism.sheared", 50, () -> getConfig().challengeShear50Reward);
    registerMilestone("challenge_shear_250", "herbalism.sheared", 250, () -> getConfig().challengeShear250Reward);
    registerMastery(TendedGround.ID, Text.key("adapt.skill.herbalism.mastery.tended_ground"), TendedGround.MEMBERS,
        new Mastery.Voice(Sounds.ITEM_BONE_MEAL_USE, 0.75F));
    registerMastery(FieldHand.ID, Text.key("adapt.skill.herbalism.mastery.field_hand"), FieldHand.MEMBERS,
        new Mastery.Voice(Sounds.ITEM_CROP_PLANT, 0.89F));
    registerMastery(ForagersTable.ID, Text.key("adapt.skill.herbalism.mastery.foragers_table"), ForagersTable.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, 1.0F));
    registerGroup(Text.key("adapt.skill.herbalism.group.farming"), List.of(Id.parseAdapt("adapt:herbalism/replant"), Id.parseAdapt("adapt:herbalism/seed_sower"), Id.parseAdapt("adapt:herbalism/compost_cascade"), Id.parseAdapt("adapt:herbalism/bee_shepherd"), Id.parseAdapt("adapt:herbalism/growth_aura"), Id.parseAdapt("adapt:herbalism/spore_bloom"), Id.parseAdapt("adapt:herbalism/drop_to_inventory")));
    registerGroup(Text.key("adapt.skill.herbalism.group.survival"), List.of(Id.parseAdapt("adapt:herbalism/hippo"), Id.parseAdapt("adapt:herbalism/luck"), Id.parseAdapt("adapt:herbalism/rooted_footing"), Id.parseAdapt("adapt:herbalism/hungry_shield")));
    registerGroup(Text.key("adapt.skill.herbalism.group.recipes"), List.of(Id.parseAdapt("adapt:herbalism/myconid"), Id.parseAdapt("adapt:herbalism/terralid"), Id.parseAdapt("adapt:herbalism/mushroom_blocks"), Id.parseAdapt("adapt:herbalism/cobweb")));
  }



  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      if (e.item() != null && POTION_ITEMS.contains(e.item().type())) {
        return;
      }

      handleHerbCooldown(p, () -> {
        eat.award(p, getConfig().foodConsumeXP);
        addStat(p, "food.eaten", 1);
      });


    });
  }

  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("crops", String.valueOf(getConfig().masterworkSweepCrops),
        "seeds", String.valueOf(getConfig().masterworkSeedsPerStage));
  }

  @Override
  public Map<String, String> masteryPerkValues(Id mastery) {
    Config config = getConfig();
    if (TendedGround.ID.equals(mastery)) {
      return Map.of("blocks", Format.f(config.tendedGroundReach, 0));
    }
    if (FieldHand.ID.equals(mastery)) {
      return Map.of("blocks", Format.f(config.fieldHandCascadeReach, 0));
    }
    if (ForagersTable.ID.equals(mastery)) {
      return Map.of("seconds", Format.f(config.foragersTableResistanceSeconds, 0));
    }
    return Map.of();
  }

  @Override
  public Map<String, String> masterworkCapstoneValues() {
    return Map.of("crops", String.valueOf(getConfig().capstoneSweepCrops),
        "was", String.valueOf(getConfig().masterworkSweepCrops));
  }

  /**
   * Masterwork perk, Harvest Moon: breaking a ripe crop with a hoe harvests it and the ripe crops of its kind joined to it,
   * each replanted with one seed from its own drops and costing the hoe one durability. Every
   * {@code masterworkSeedsPerStage} spare seeds are spent to grow the least grown crop of the field one stage.
   */
  @Handle(priority = EventPriority.HIGHEST)
  public void sweep(BlockBreakEvent e) {
    PlayerRef p = e.player();
    BlockRef origin = e.block();
    if (!masterworked(p) || shouldReturnForPlayer(p) || !HerbalismHarvest.isMature(origin)) {
      return;
    }
    ItemRef hoe = p.inventory().mainHand();
    if (!ItemKinds.isTool(hoe) || !ItemKinds.isHoe(hoe)) {
      return;
    }
    int durability = hoe.maxDamage() > 0 && !hoe.isUnbreakable() ? hoe.maxDamage() - hoe.damage() - 1 : Integer.MAX_VALUE;
    boolean capstone = capstone(p);
    int crops = capstone ? getConfig().capstoneSweepCrops : getConfig().masterworkSweepCrops;
    int budget = Math.min(crops, durability);
    if (budget <= 0) {
      return;
    }
    List<BlockRef> field = field(p, origin, capstone);
    List<BlockRef> swept = new ArrayList<>();
    List<ItemRef> produce = new ArrayList<>();
    List<BlockRef> producedAt = new ArrayList<>();
    // The broken crop is harvested the same way in place of its vanilla break, outside the sweep's crop count.
    if (harvest(p, hoe, origin, produce, producedAt)) {
      e.setCancelled(true);
      swept.add(origin);
      field.add(0, origin);
      budget = 1 + Math.min(crops, durability - 1);
    }
    for (BlockRef crop : field) {
      if (swept.size() >= budget) {
        break;
      }
      if (harvest(p, hoe, crop, produce, producedAt)) {
        swept.add(crop);
      }
    }
    if (swept.isEmpty()) {
      return;
    }
    damageHand(p, swept.size());
    compost(p, field, swept, produce);
    for (int index = 0; index < produce.size(); index++) {
      ItemRef item = produce.get(index);
      if (ItemKinds.isItem(item) && item.amount() > 0) {
        p.world().dropItemNaturally(producedAt.get(index).center().position(), item);
      }
    }
    fx(origin.center(), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p).sound(Sounds.ITEM_HOE_TILL, 0.8f, 0.8f);
  }

  /**
   * Harvests one ripe crop where it stands: its drops less one seed join {@code produce} and the seed replants it.
   * False, with nothing changed, for a crop that is not ripe, drops no seed or may not be planted there.
   */
  private boolean harvest(PlayerRef p, ItemRef hoe, BlockRef crop, List<ItemRef> produce, List<BlockRef> producedAt) {
    BlockStateRef ripe = crop.state();
    if (!HerbalismHarvest.isMature(crop.type(), ripe)) {
      return false;
    }
    List<ItemRef> drops = new ArrayList<>(crop.drops(hoe, p));
    if (!takeOne(drops, ripe.placementItem()) || !ProtectionProbes.attemptBlockPlaceProbe(p, crop)) {
      return false;
    }
    handleHarvest(p, crop);
    crop.setState(ripe.with("age", "0"), true);
    for (ItemRef drop : drops) {
      produce.add(drop);
      producedAt.add(crop);
    }
    return true;
  }

  /**
   * The crops of the origin's kind joined to it side by side, one block up or down allowed, nearest first and without
   * the origin; only crops the player may break and, on Folia, this thread owns.
   */
  private List<BlockRef> field(PlayerRef p, BlockRef origin, boolean capstone) {
    Id type = origin.type();
    int[][] steps = capstone && type.equals(COCOA) ? POD_STEPS : FIELD_STEPS;
    int limit = Math.max(0, getConfig().masterworkFieldScanLimit);
    List<BlockRef> found = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    seen.add(origin.pos());
    ArrayDeque<BlockRef> frontier = new ArrayDeque<>();
    frontier.add(origin);
    boolean regionized = AdaptApi.scheduler().isRegionized();
    while (!frontier.isEmpty() && found.size() < limit) {
      BlockRef from = frontier.poll();
      for (int[] step : steps) {
        BlockRef next = from.relative(step[0], step[1], step[2]);
        if (!seen.add(next.pos()) || !next.type().equals(type)
            || (regionized && !AdaptApi.scheduler().owns(next.location()))
            || !ProtectionProbes.attemptBlockBreakProbe(p, next)) {
          continue;
        }
        found.add(next);
        frontier.add(next);
        if (found.size() >= limit) {
          break;
        }
      }
    }
    return found;
  }

  /**
   * Spends spare seeds, those of a "_seeds" item, from the sweep's produce: each whole lot of
   * {@code masterworkSeedsPerStage} grows the least grown unripe crop of the field one stage. Leftover seeds stay.
   */
  private void compost(PlayerRef p, List<BlockRef> field, List<BlockRef> swept, List<ItemRef> produce) {
    int perStage = getConfig().masterworkSeedsPerStage;
    if (perStage <= 0) {
      return;
    }
    int spare = 0;
    for (ItemRef item : produce) {
      if (isSpareSeed(item)) {
        spare += item.amount();
      }
    }
    List<BlockRef> beds = new ArrayList<>();
    for (BlockRef crop : field) {
      if (!HerbalismHarvest.isMature(crop) && crop.state().age() >= 0
          && (swept.contains(crop) || ProtectionProbes.attemptBlockPlaceProbe(p, crop))) {
        beds.add(crop);
      }
    }
    int spent = 0;
    while (spare - spent >= perStage && !beds.isEmpty()) {
      BlockRef slowest = beds.getFirst();
      for (BlockRef bed : beds) {
        if (bed.state().age() < slowest.state().age()) {
          slowest = bed;
        }
      }
      BlockStateRef state = slowest.state();
      slowest.setState(state.with("age", Integer.toString(state.age() + 1)), true);
      XpProvenance.recordBonemeal(slowest);
      if (HerbalismHarvest.isMature(slowest)) {
        beds.remove(slowest);
      }
      spent += perStage;
      fx(slowest.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, p).particle(Particles.COMPOSTER, 6, 0.3D, 0.2D, 0.3D, 0D, 0D);
    }
    for (ItemRef item : produce) {
      if (spent <= 0) {
        break;
      }
      if (isSpareSeed(item)) {
        int taken = Math.min(spent, item.amount());
        item.setAmount(item.amount() - taken);
        spent -= taken;
      }
    }
  }

  private static boolean isSpareSeed(ItemRef item) {
    return ItemKinds.isItem(item) && item.amount() > 0 && item.type().path().endsWith("_seeds");
  }

  private static boolean takeOne(List<ItemRef> drops, Id seed) {
    if (seed == null || seed.isAir()) {
      return false;
    }
    for (ItemRef drop : drops) {
      if (ItemKinds.isItem(drop) && drop.type().equals(seed) && drop.amount() > 0) {
        drop.setAmount(drop.amount() - 1);
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerShearEntityEvent e) {
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      addStat(p, "herbalism.sheared", 1);
      long repeat = (long) getConfig().shearRepeatMillis;
      UUID animal = e.entity().uuid();
      shornAnimals.clearExpired(repeat);
      if (!shornAnimals.isReady(animal, repeat)) {
        return;
      }
      shornAnimals.mark(animal);
      shear.award(p, e.entity().location(), getConfig().shearXP);
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerHarvestBlockEvent e) {
    shouldReturnForPlayer(e.player(), e, () -> handleHarvest(e.player(), e.harvestedBlock()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    shouldReturnForPlayer(e.player(), e, () -> handlePlanting(e.player(), e.block()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      if (e.useItem() == UseResult.DENY) {
        return;
      }
      if (e.clickedBlock() == null) {
        return;
      }
      if (e.clickedBlock().type().equals(COMPOSTER)) {
        handleComposterInteraction(e.clickedBlock(), p);
      }
    });

  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    shouldReturnForPlayer(e.player(), e, () -> handleHarvest(e.player(), e.block()));
  }

  private void handleHerbCooldown(PlayerRef p, Runnable action) {
    if (!cooldown.isReady(p.uuid(), (long) getConfig().harvestXpCooldown)) {
      return;
    }

    cooldown.mark(p.uuid());
    action.run();
  }

  /** Counts the planting; a placed block's age is never a harvest, since kelp and vines place at a random age. */
  private void handlePlanting(PlayerRef p, BlockRef block) {
    if (block.state().age() >= 0
        && XpProvenance.harvestXpMultiplier(this, block) * XpProvenance.fieldCycleMultiplier(this, p, block) > 0D) {
      addStat(p, "harvest.planted", 1);
    }
  }

  private void handleHarvest(PlayerRef p, BlockRef block) {
    BlockStateRef state = block.state();
    if (state.age() >= 0 && HerbalismGrowables.ageIsRipeness(block.type())) {
      double placed = PLACED_GROWN.contains(block.type()) ? XpProvenance.breakXpMultiplier(this, block) : 1D;
      double integrity = placed * XpProvenance.harvestXpMultiplier(this, block)
          * XpProvenance.fieldCycleMultiplier(this, p, block);
      if (integrity <= 0D) {
        return;
      }
      harvest.award(p, block.center(), getConfig().harvestPerAgeXP * state.age() * integrity);
      addStat(p, "harvest.blocks", 1);
    }
  }

  private void handleComposterInteraction(BlockRef b, PlayerRef p) {
    int ol = composterLevel(b.state());
    if (ol < 0)
      return;
    AdaptApi.scheduler().runAt(b.location(), () -> {
      int nl = composterLevel(b.state());
      if (nl < 0)
        return;
      if ((nl > ol || (ol > 0 && nl == 0)) && compostCooldowns.isReady(p.uuid(), (long) getConfig().composterXpCooldown)) {
        compostCooldowns.mark(p.uuid());
        compost.award(p, b.center(), getConfig().composterBaseXP + (nl * getConfig().composterLevelXPMultiplier) + (nl == 0 ? getConfig().composterEmptyBonus : getConfig().composterNonZeroLevelBonus));
        addStat(p, "harvest.composted", 1);
      }
    }, 1L);
  }

  private static int composterLevel(BlockStateRef state) {
    String level = state.property("level");
    if (level == null) {
      return -1;
    }
    try {
      return Integer.parseInt(level);
    } catch (NumberFormatException ignored) {
      return -1;
    }
  }



  private static int[][] podSteps() {
    List<int[]> steps = new ArrayList<>(26);
    for (int x = -1; x <= 1; x++) {
      for (int y = -1; y <= 1; y++) {
        for (int z = -1; z <= 1; z++) {
          if (x != 0 || y != 0 || z != 0) {
            steps.add(new int[]{x, y, z});
          }
        }
      }
    }
    return steps.toArray(new int[0][]);
  }

  public static class Config extends SkillConfig {
    @ConfigDoc(value = "Milliseconds between Herbalism XP awards for eating.", impact = "Higher values reduce how often eating pays; harvesting crops has no cooldown.")
    public double harvestXpCooldown = 3500;
    @ConfigDoc(value = "Controls Food Consume XP for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double foodConsumeXP = 35;
    @ConfigDoc(value = "Controls Shear XP for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double shearXP = 35;
    @ConfigDoc(value = "Milliseconds before shearing the same animal pays Herbalism XP again.", impact = "Higher values pay less for shearing one flock over and over.")
    public double shearRepeatMillis = 300_000;
    @ConfigDoc(value = "Controls Harvest Per Age XP for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double harvestPerAgeXP = 5.0;
    @ConfigDoc(value = "Controls Plant Crop Seeds XP for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double plantCropSeedsXP = 4.0;
    @ConfigDoc(value = "Controls Composter Base XP for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double composterBaseXP = 2.5;
    @ConfigDoc(value = "Controls Composter Level XPMultiplier for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double composterLevelXPMultiplier = 1.25;
    @ConfigDoc(value = "Controls Composter Non Zero Level Bonus for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double composterNonZeroLevelBonus = 25;
    @ConfigDoc(value = "Bonus XP when a composter empties after collection.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double composterEmptyBonus = 5;
    @ConfigDoc(value = "Milliseconds between Herbalism XP awards for composting.", impact = "Higher values pay less for feeding composters quickly.")
    public double composterXpCooldown = 10_000;
    @ConfigDoc(value = "Controls Challenge Eat100Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengeEat100Reward = 1250;
    @ConfigDoc(value = "Controls Challenge Eat1k Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengeEat1kReward = 4000;
    @ConfigDoc(value = "Controls Challenge Harvest100Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengeHarvest100Reward = 1250;
    @ConfigDoc(value = "Controls Challenge Harvest1k Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengeHarvest1kReward = 4000;
    @ConfigDoc(value = "Controls Challenge Plant100 Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengePlant100Reward = 1250;
    @ConfigDoc(value = "Controls Challenge Plant1k Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengePlant1kReward = 4000;
    @ConfigDoc(value = "Controls Challenge Plant5k Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengePlant5kReward = 8000;
    @ConfigDoc(value = "Controls Challenge Compost50 Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengeCompost50Reward = 1250;
    @ConfigDoc(value = "Controls Challenge Compost500 Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengeCompost500Reward = 4000;
    @ConfigDoc(value = "Controls Challenge Shear50 Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengeShear50Reward = 1250;
    @ConfigDoc(value = "Controls Challenge Shear250 Reward for the Herbalism skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double challengeShear250Reward = 4000;
    @ConfigDoc(value = "Masterwork: most ripe crops one Harvest Moon sweep harvests and replants, besides the one broken.", impact = "Higher values sweep larger fields in one break.")
    public int masterworkSweepCrops = 128;
    @ConfigDoc(value = "Masterwork: most crops of one field, ripe or not, a Harvest Moon sweep looks at.", impact = "Higher values follow larger fields; lower values cap the work of one break.")
    public int masterworkFieldScanLimit = 512;
    @ConfigDoc(value = "Masterwork: spare seeds a Harvest Moon sweep composts to grow the least grown crop of the field one stage.", impact = "Lower values grow the field more from the same seeds; 0 turns composting off.")
    public int masterworkSeedsPerStage = 7;
    @ConfigDoc(value = "Tended Ground: farthest block, in blocks, a flower holder's Growth Aura can work where they look.", impact = "Higher values let the aura reach crops farther away.")
    public double tendedGroundReach = 5;
    @ConfigDoc(value = "Field Hand: blocks added to the Compost Cascade radius.", impact = "Higher values gather drops and crops from farther away.")
    public double fieldHandCascadeReach = 4;
    @ConfigDoc(value = "Forager's Table: seconds of Resistance I a Hungry Hippo meal gives when it runs past full.", impact = "Higher values keep the Resistance longer.")
    public double foragersTableResistanceSeconds = 5;
    @ConfigDoc(value = "Capstone Long Rows: most ripe crops one Harvest Moon sweep harvests and replants, besides the one broken.", impact = "Higher values sweep larger fields in one break.")
    public int capstoneSweepCrops = 192;

    public Config() {
    }
  }
}
