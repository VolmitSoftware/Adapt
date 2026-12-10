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
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.XpSource;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.Tools;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.pickaxe.Borer;
import art.arcane.adapt.content.adaptation.pickaxe.OreReader;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDropToInventory;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeGemPolish;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeGlowMiner;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeObsidianRush;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeRepairRhythm;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeSilkSpawner;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeTunnelBore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeUnbreakablePact;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVeinminer;
import art.arcane.adapt.content.adaptation.pickaxe.Veinbreaker;
import art.arcane.adapt.content.adaptation.pickaxe.blocks.PickaxesFuel;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.api.content.Adaptation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

public class SkillPickaxes extends SimpleSkill<SkillPickaxes.Config> {
  public static final Id ID = Id.adapt("pickaxe");
  private final XpSource combat = xpSource("combat", Text.key("adapt.xp_guide.pickaxe.combat"));
  private final XpSource mine = xpSource("mine", Text.key("adapt.xp_guide.pickaxe.mine"));
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final Id MASTERWORK_REACH = Id.adapt("pickaxe_masterwork_reach");
  private static final String REACH_CRACK = "pickaxe-masterwork-reach";
  private final Cooldowns cooldowns = cooldowns();
  private final ToolSkillRules toolRules = new ToolSkillRules(ToolKind.PICKAXE, ID);
  private final ReachMining reachMining = new ReachMining();

  public SkillPickaxes() {
    super(ID);
    registerConfiguration(Config.class);
    setColor(Rgb.of(0xFFAA00));
    setInterval(2750);
    setIcon(Id.minecraft("netherite_pickaxe"));
    registerAdaptation(PickaxeChisel.ID, PickaxeChisel::new);
    registerAdaptation(PickaxeVeinminer.ID, PickaxeVeinminer::new);
    registerAdaptation(PickaxeAutosmelt.ID, PickaxeAutosmelt::new);
    registerAdaptation(PickaxeDropToInventory.ID, PickaxeDropToInventory::new);
    registerAdaptation(PickaxeSilkSpawner.ID, PickaxeSilkSpawner::new);
    registerAdaptation(PickaxeQuarrySense.ID, PickaxeQuarrySense::new);
    registerAdaptation(PickaxeTunnelBore.ID, PickaxeTunnelBore::new);
    registerAdaptation(PickaxeDeepCore.ID, PickaxeDeepCore::new);
    registerAdaptation(PickaxeObsidianRush.ID, PickaxeObsidianRush::new);
    registerAdaptation(PickaxeUnbreakablePact.ID, PickaxeUnbreakablePact::new);
    registerAdaptation(PickaxeRepairRhythm.ID, PickaxeRepairRhythm::new);
    registerAdaptation(PickaxeGemPolish.ID, PickaxeGemPolish::new);
    registerAdaptation(PickaxeStoneSkin.ID, PickaxeStoneSkin::new);
    registerAdaptation(PickaxeGlowMiner.ID, PickaxeGlowMiner::new);
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.pickaxe"), Text.key("adapt.mutated.adjective.pickaxe"))
        .fuel(PickaxesFuel::new)
        .upgrade(Motherlode.ID, Motherlode::new, List.of(PickaxeVeinminer.ID, PickaxeAutosmelt.ID, PickaxeChisel.ID), Set.of())
        .toolUpgrade(Earthshaker.ID, Earthshaker::new,
            List.of(PickaxeTunnelBore.ID, PickaxeDeepCore.ID, PickaxeObsidianRush.ID), Set.of())
        .upgrade(EternalPick.ID, EternalPick::new,
            List.of(PickaxeUnbreakablePact.ID, PickaxeRepairRhythm.ID, PickaxeStoneSkin.ID), Set.of())
        .sounds(SoundPalette.of(Id.minecraft("block.stone.break"), Id.minecraft("block.ancient_debris.break"),
            Id.minecraft("block.lodestone.hit"), Id.minecraft("block.stone.hit")))
        .tint(Rgb.of(0xb8c2cc))
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wooden_pickaxe"))
        .key("challenge_pickaxe_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("stone_pickaxe"))
            .key("challenge_pickaxe_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .child(AdaptAdvancement.builder()
                .icon(Id.minecraft("iron_pickaxe"))
                .key("challenge_pickaxe_50k")
                .frame(AdvancementFrame.CHALLENGE)
                .visibility(AdvancementVisibility.PARENT_GRANTED)
                .build())
            .build())
        .build());

    registerMilestone("challenge_pickaxe_1k", "pickaxe.blocks.broken", 1000, () -> getConfig().emeraldBonus * 2);
    registerMilestone("challenge_pickaxe_5k", "pickaxe.blocks.broken", 5000, () -> getConfig().emeraldBonus * 5);
    registerMilestone("challenge_pickaxe_50k", "pickaxe.blocks.broken", 50000, () -> getConfig().emeraldBonus * 10);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("golden_pickaxe")).key("challenge_pick_damage_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_pickaxe"))
            .key("challenge_pick_damage_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_pick_damage_1k", "pickaxe.damage", 1000, () -> getConfig().emeraldBonus);
    registerMilestone("challenge_pick_damage_10k", "pickaxe.damage", 10000, () -> getConfig().emeraldBonus * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("raw_iron")).key("challenge_pick_value_5k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("raw_gold"))
            .key("challenge_pick_value_50k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_pick_value_5k", "pickaxe.blocks.value", 5000, () -> getConfig().emeraldBonus);
    registerMilestone("challenge_pick_value_50k", "pickaxe.blocks.value", 50000, () -> getConfig().emeraldBonus * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ore")).key("challenge_pick_ores_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_ore"))
            .key("challenge_pick_ores_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_pick_ores_500", "pickaxe.ores", 500, () -> getConfig().emeraldBonus);
    registerMilestone("challenge_pick_ores_5k", "pickaxe.ores", 5000, () -> getConfig().emeraldBonus * 2);
    registerMastery(Veinbreaker.ID, Text.key("adapt.skill.pickaxe.mastery.veinbreaker"), Veinbreaker.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_DEEPSLATE_BREAK, 0.7F));
    registerMastery(Borer.ID, Text.key("adapt.skill.pickaxe.mastery.borer"), Borer.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.84F));
    registerMastery(OreReader.ID, Text.key("adapt.skill.pickaxe.mastery.ore_reader"), OreReader.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.94F));
    registerGroup(Text.key("adapt.skill.pickaxe.group.mining"), List.of(Id.parseAdapt("adapt:pickaxe/veinminer"), Id.parseAdapt("adapt:pickaxe/tunnel_bore"), Id.parseAdapt("adapt:pickaxe/deep_core"), Id.parseAdapt("adapt:pickaxe/obsidian_rush"), Id.parseAdapt("adapt:pickaxe/stone_skin")));
    registerGroup(Text.key("adapt.skill.pickaxe.group.yield"), List.of(Id.parseAdapt("adapt:pickaxe/autosmelt"), Id.parseAdapt("adapt:pickaxe/chisel"), Id.parseAdapt("adapt:pickaxe/drop_to_inventory"), Id.parseAdapt("adapt:pickaxe/silk_spawner"), Id.parseAdapt("adapt:pickaxe/gem_polish")));
    registerGroup(Text.key("adapt.skill.pickaxe.group.senses"), List.of(Id.parseAdapt("adapt:pickaxe/quarry_sense"), Id.parseAdapt("adapt:pickaxe/glow_miner")));
    registerGroup(Text.key("adapt.skill.pickaxe.group.upkeep"), List.of(Id.parseAdapt("adapt:pickaxe/unbreakable_pact"), Id.parseAdapt("adapt:pickaxe/repair_rhythm")));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!getConfig().getXpForAttackingWithTools
        || !(e.damager() instanceof PlayerRef p)
        || !checkValidEntity(e.entity())
        || !ItemKinds.isPickaxe(p.inventory().mainHand())) {
      return;
    }

    shouldReturnForPlayer(p, e, () -> {
      if (!cooldowns.isReady(p.uuid(), getConfig().cooldownDelay)) {
        return;
      }
      double creditedDamage = CombatXp.credit(getId().toString(), p, e);
      if (creditedDamage <= 0D) {
        return;
      }
      cooldowns.mark(p.uuid());
      PlayerProfile adaptPlayer = getPlayer(p);
      adaptPlayer.addStat("pickaxe.damage", creditedDamage);
      combat.award(p, e.entity().location(), getConfig().damageXPMultiplier * creditedDamage);
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    ItemRef mainHand = p.inventory().mainHand();
    if (!Tools.serves(mainHand, e.block().state(), ToolKind.PICKAXE)) {
      return;
    }

    shouldReturnForPlayer(p, e, () -> {
      if (XpProvenance.breakXpMultiplier(this, e.block()) <= 0D) {
        return;
      }
      Id blockType = e.block().type();
      OptionalDouble listed = Tools.rules(ToolKind.PICKAXE).blockXp(blockType);
      double blockValue = listed.isPresent() ? listed.getAsDouble() : blockValue(blockType);
      PlayerProfile adaptPlayer = getPlayer(p);

      adaptPlayer.addStat("pickaxe.blocks.broken", 1);
      adaptPlayer.addStat("pickaxe.blocks.value", blockValue);
      if (blockType.path().contains("_ore")) {
        adaptPlayer.addStat("pickaxe.ores", 1);
      }

      Loc blockLocation = e.block().center();
      if (mainHand.enchantmentLevel(SILK_TOUCH) > 0) {
        mine.award(p, blockLocation, 5);
      } else {
        mine.award(p, blockLocation, blockXP(e.block(), blockValue));
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    reach(e.player(), e.player().inventory().item(e.newSlot()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    reach(e.player(), e.mainHand());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    if (e.slot() == e.player().inventory().heldSlot()) {
      reach(e.player(), e.newItem());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    reach(e.player(), e.player().inventory().mainHand());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    reach(e.player(), e.player().inventory().mainHand());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    e.player().removeModifier(Attributes.BLOCK_INTERACTION_RANGE, MASTERWORK_REACH);
    reachMining.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerDeathEvent e) {
    e.player().removeModifier(Attributes.BLOCK_INTERACTION_RANGE, MASTERWORK_REACH);
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    reach(player, player.inventory().mainHand());
  }

  /** Masterwork perk: drops of a block mined past vanilla reach go to the miner, with any overflow at their feet. */
  @Handle(priority = EventPriority.HIGH)
  public void onRangedDrops(BlockDropItemEvent e) {
    PlayerRef p = e.player();
    if (!masterworked(p) || !ItemKinds.isPickaxe(p.inventory().mainHand())
        || p.eyeLocation().position().distance(e.block().center().position()) <= ReachMining.VANILLA_REACH
        || getAdaptations().stream().anyMatch((Adaptation<?> a) -> a instanceof PickaxeDropToInventory && a.hasActiveAdaptation(p))) {
      return;
    }
    for (ItemEntityRef drop : new ArrayList<>(e.items())) {
      int remaining = p.inventory().remainingAfterAdd(drop.item().copy());
      if (!ProtectionProbes.attemptBlockDropPickup(p, drop, remaining, e.block().location()) || drop.isDead()) {
        continue;
      }
      ItemRef stack = drop.item().copy();
      if (!e.items().remove(drop)) {
        continue;
      }
      List<ItemRef> spilled = p.inventory().addItem(stack);
      for (ItemRef spill : spilled == null ? List.<ItemRef>of() : spilled) {
        p.world().dropItem(p.location().position(), spill);
      }
    }
  }

  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("reach", Format.f(getConfig().masterworkReach, 2));
  }

  @Override
  public Map<String, String> masteryPerkValues(Id mastery) {
    Config config = getConfig();
    if (Veinbreaker.ID.equals(mastery)) {
      return Map.of("gap", Integer.toString(config.veinbreakerGap));
    }
    if (Borer.ID.equals(mastery)) {
      return Map.of("seconds", Format.f(config.borerBonusTicks / 20D, 1));
    }
    if (OreReader.ID.equals(mastery)) {
      return Map.of("seconds", Format.f(config.oreReaderGlowMillis / 1000D, 1), "factor", Format.f(config.oreReaderRangeFactor, 1));
    }
    return Map.of();
  }

  @Override
  public Map<String, String> masterworkCapstoneValues() {
    return Map.of("reach", Format.f(getConfig().capstoneReach, 2), "range", Integer.toString(getConfig().capstoneVeinminerRange));
  }

  /** Veinbreaker: blocks of stone a vein jumps. */
  public int veinbreakerGap() {
    return Math.max(0, getConfig().veinbreakerGap);
  }

  /** Borer: ticks added to the deepslate and obsidian speed boosts. */
  public int borerBonusTicks() {
    return Math.max(0, getConfig().borerBonusTicks);
  }

  /** Ore Reader: how long a scan widens Glow Miner, in milliseconds. */
  public long oreReaderGlowMillis() {
    return Math.max(0L, getConfig().oreReaderGlowMillis);
  }

  /** Ore Reader: what a scan multiplies Glow Miner's range by. */
  public double oreReaderRangeFactor() {
    return Math.max(1D, getConfig().oreReaderRangeFactor);
  }

  /** Capstone on Bukkit servers: blocks added to {@code player}'s Veinminer range, 0 without the capstone. */
  public int veinminerBonusRange(PlayerRef player) {
    return !AdaptApi.platform().host().family().isModded() && capstone(player) ? Math.max(0, getConfig().capstoneVeinminerRange) : 0;
  }

  /** The extra reach of {@code player}'s pickaxe: the capstone's on mod loaders, else the masterwork's. */
  private double reachBlocks(PlayerRef player) {
    return AdaptApi.platform().host().family().isModded() && capstone(player) ? getConfig().capstoneReach : getConfig().masterworkReach;
  }

  /**
   * Masterwork perk on versions without block reach: a swing with a pickaxe at a block past vanilla reach mines it at
   * vanilla speed, and the player breaks it as their own.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    PlayerRef p = e.player();
    ItemRef held = p.inventory().mainHand();
    if (e.animation() != PlayerAnimationEvent.Animation.ARM_SWING || !ItemKinds.isPickaxe(held)
        || p.hasAttribute(Attributes.BLOCK_INTERACTION_RANGE) || !masterworked(p)) {
      return;
    }
    ReachMining.Swing swing = reachMining.swing(p, held, reachBlocks(p), AdaptApi.platform().host().currentTick());
    if (swing == null) {
      return;
    }
    if (swing.broken()) {
      MarkPort.current().clearViewerKey(REACH_CRACK, REACH_CRACK, p.uuid());
      AdaptApi.platform().protection().attemptBreak(p, swing.block());
    } else {
      MarkPort.current().crack(REACH_CRACK, REACH_CRACK, p, swing.block().location(), swing.crackStage(),
          ReachMining.RESET_TICKS);
    }
  }

  /**
   * Masterwork perk: a pickaxe in hand reaches farther, as far as the capstone's reach on mod loaders; anything else, or
   * no masterwork, takes the reach away. Versions without block reach mine past it through the swing handler instead.
   */
  private void reach(PlayerRef player, ItemRef held) {
    if (!player.hasAttribute(Attributes.BLOCK_INTERACTION_RANGE)) {
      return;
    }
    if (!masterworked(player) || !ItemKinds.isPickaxe(held)) {
      if (player.modifier(Attributes.BLOCK_INTERACTION_RANGE, MASTERWORK_REACH) != null) {
        player.removeModifier(Attributes.BLOCK_INTERACTION_RANGE, MASTERWORK_REACH);
      }
      return;
    }
    AttributeMod current = player.modifier(Attributes.BLOCK_INTERACTION_RANGE, MASTERWORK_REACH);
    double amount = reachBlocks(player);
    if (current == null || current.amount() != amount) {
      player.setTransientModifier(Attributes.BLOCK_INTERACTION_RANGE,
          new AttributeMod(MASTERWORK_REACH, amount, AttributeOperation.ADD_VALUE));
    }
  }

  @Override
  protected void onRuntimeActivated() {
    applyToolRules(getConfig());
  }

  @Override
  protected void onConfigReload(Config previousConfig, Config newConfig) {
    super.onConfigReload(previousConfig, newConfig);
    applyToolRules(newConfig);
  }

  @Handle
  public void on(ResourcesReloadedEvent e) {
    Tools.invalidate();
  }

  private void applyToolRules(Config c) {
    toolRules.apply(c, c.extraTools, c.excludedTools, c.extraBlocks, c.excludedBlocks, c.toolTagRule,
        c.toolCapabilityRule, c.toolBehaviourRule);
  }

  /** The XP value of mining one block of {@code type}, before tool and level scaling. */
  public double blockValue(Id type) {
    Config c = getConfig();
    ItemOps items = AdaptApi.platform().host().items();
    double value = getValue(type) * c.blockValueMultiplier;
    value += Math.min(c.maxHardnessBonus, items.blockHardness(type));
    value += Math.min(c.maxBlastResistanceBonus, items.blastResistance(type));

    value += switch (type.isMinecraft() ? type.path() : "") {
      case "coal_ore" -> c.coalBonus;
      case "copper_ore" -> c.copperBonus;
      case "iron_ore" -> c.ironBonus;
      case "gold_ore" -> c.goldBonus;
      case "lapis_ore" -> c.lapisBonus;
      case "diamond_ore" -> c.diamondBonus;
      case "emerald_ore" -> c.emeraldBonus;
      case "nether_gold_ore" -> c.netherGoldBonus;
      case "nether_quartz_ore" -> c.netherQuartzBonus;
      case "redstone_ore" -> c.redstoneBonus;
      case "ancient_debris" -> c.debrisBonus;
      case "deepslate_coal_ore" -> c.coalBonus * c.deepslateMultiplier;
      case "deepslate_copper_ore" -> c.copperBonus * c.deepslateMultiplier;
      case "deepslate_iron_ore" -> c.ironBonus * c.deepslateMultiplier;
      case "deepslate_gold_ore" -> c.goldBonus * c.deepslateMultiplier;
      case "deepslate_lapis_ore" -> c.lapisBonus * c.deepslateMultiplier;
      case "deepslate_diamond_ore" -> c.diamondBonus * c.deepslateMultiplier;
      case "deepslate_emerald_ore" -> c.emeraldBonus * c.deepslateMultiplier;
      case "deepslate_redstone_ore" -> c.redstoneBonus * c.deepslateMultiplier;
      default -> 0;
    };

    return value * 0.48;
  }



  protected static class Config extends SkillConfig {
    @ConfigDoc(value = "Controls Debris Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double debrisBonus = 210;
    @ConfigDoc(value = "Controls Get Xp For Attacking With Tools for the Pickaxes skill.", impact = "True enables this behavior and false disables it.")
    boolean getXpForAttackingWithTools = true;
    @ConfigDoc(value = "Controls Damage XPMultiplier for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageXPMultiplier = 6.0;
    @ConfigDoc(value = "Controls Block Value Multiplier for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double blockValueMultiplier = 0.125;
    @ConfigDoc(value = "Controls Max Hardness Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxHardnessBonus = 9;
    @ConfigDoc(value = "Controls Max Blast Resistance Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxBlastResistanceBonus = 10;
    @ConfigDoc(value = "Controls Coal Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double coalBonus = 18;
    @ConfigDoc(value = "Controls Iron Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double ironBonus = 30;
    @ConfigDoc(value = "Controls Redstone Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double redstoneBonus = 55;
    @ConfigDoc(value = "Controls Copper Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double copperBonus = 22;
    @ConfigDoc(value = "Controls Gold Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double goldBonus = 38;
    @ConfigDoc(value = "Controls Lapis Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double lapisBonus = 75;
    @ConfigDoc(value = "Milliseconds between Pickaxes combat XP awards.", impact = "Higher values reduce repeated combat XP frequency; lower values reward hits more often.")
    long cooldownDelay = 1250;
    @ConfigDoc(value = "Controls Diamond Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double diamondBonus = 175;
    @ConfigDoc(value = "Controls Emerald Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double emeraldBonus = 210;
    @ConfigDoc(value = "Controls Nether Gold Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double netherGoldBonus = 105;
    @ConfigDoc(value = "Controls Nether Quartz Bonus for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double netherQuartzBonus = 125;
    @ConfigDoc(value = "Controls Deepslate Multiplier for the Pickaxes skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double deepslateMultiplier = 1.35;

    @ConfigDoc(value = "Item ids or #tags that also count as a pickaxe for this skill and all its adaptations, such as mekanismtools:osmium_paxel or #forge:tools/hammers.", impact = "Listed tools earn Pickaxes XP and trigger its adaptations; a tag covers every item in it.")
    public List<String> extraTools = new ArrayList<>();
    @ConfigDoc(value = "Item ids or #tags that never count as a pickaxe for this skill, whatever a tag or other rule says.", impact = "Wins over every other rule, the extra tools list included.")
    public List<String> excludedTools = new ArrayList<>();
    @ConfigDoc(value = "Block ids or #tags that count as this skill's work, each with the XP one block gives before placed-block scaling.", impact = "Listed blocks use this XP instead of the derived value, and any tool of this skill earns it.")
    public Map<String, Double> extraBlocks = new LinkedHashMap<>();
    @ConfigDoc(value = "Block ids or #tags that never give Pickaxes XP or count as its work.", impact = "Use it to stop XP from a modded block the automatic rules pick up.")
    public List<String> excludedBlocks = new ArrayList<>();
    @ConfigDoc(value = "Counts items in the pickaxe tags minecraft:pickaxes, forge:tools/pickaxes, c:pickaxes and fabric:pickaxes as a pickaxe.", impact = "Set to false to recognise tools only by the other rules.")
    public boolean toolTagRule = true;
    @ConfigDoc(value = "Counts items the mod loader says dig as a pickaxe (Forge tool actions, NeoForge 1.21.1 item abilities) as a pickaxe.", impact = "Set to false to ignore loader tool actions; Fabric and newer loaders have none.")
    public boolean toolCapabilityRule = true;
    @ConfigDoc(value = "Counts items that are the correct tool for stone as a pickaxe, and pays Pickaxes XP for a mineable/pickaxe, ore or stone block broken with its correct tool.", impact = "Set to false to recognise tools only by lists, tags and loader actions.")
    public boolean toolBehaviourRule = true;
    @ConfigDoc(value = "Blocks of extra reach a masterworked player gets while holding a pickaxe.", impact = "Higher values let masterworked miners break and place blocks from farther away.")
    double masterworkReach = 3D;
    @ConfigDoc(value = "Veinbreaker Mastery: blocks of stone between two ores of the same vein that Veinminer jumps.", impact = "Higher values join ores farther apart into one vein.")
    int veinbreakerGap = 1;
    @ConfigDoc(value = "Borer Mastery: ticks the Deep Core and Obsidian Rush speed boosts last longer.", impact = "Higher values keep the boosts running longer between swings.")
    int borerBonusTicks = 100;
    @ConfigDoc(value = "Ore Reader Mastery: how long a Quarry Sense scan widens Glow Miner's range, in milliseconds.", impact = "Higher values keep the wider range longer after each scan.")
    long oreReaderGlowMillis = 60000L;
    @ConfigDoc(value = "Ore Reader Mastery: what a Quarry Sense scan multiplies Glow Miner's range by.", impact = "Higher values light ores farther away after each scan.")
    double oreReaderRangeFactor = 2D;
    @ConfigDoc(value = "Capstone on mod loaders: blocks of extra reach while holding a pickaxe, in place of the masterwork reach.", impact = "Higher values let miners break and place blocks from farther away.")
    double capstoneReach = 5D;
    @ConfigDoc(value = "Capstone on Bukkit servers: blocks added to the Veinminer range.", impact = "Higher values let Veinminer follow a vein farther.")
    int capstoneVeinminerRange = 2;

    public Config() {
    }
  }
}
