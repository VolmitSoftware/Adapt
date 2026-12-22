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
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.XpSource;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.AnvilCostPort;
import art.arcane.adapt.api.world.AnvilLimitPort;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingAnvilSavant;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingArcaneSiphon;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBookshelfAttunement;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoOfKnowledge;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstoneRecovery;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingInfusionTransfer;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingLapisReturn;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOfferReroll;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingQuickEnchant;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingRuneSight;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulLink;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingTomeRebinding;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingXPReturn;
import art.arcane.adapt.content.adaptation.enchanting.GrindersArt;
import art.arcane.adapt.content.adaptation.enchanting.SoulDropsEvent;
import art.arcane.adapt.content.adaptation.enchanting.Soulwright;
import art.arcane.adapt.content.adaptation.enchanting.blocks.EnchantingFuel;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.ArcaneHand;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.FateWeaver;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.Soulforged;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.Set;

public class SkillEnchanting extends SimpleSkill<SkillEnchanting.Config> {
  private static final long ASCENSION_SLEEP_MILLIS = 1000L;
  public static final Id ID = Id.adapt("enchanting");
  private final XpSource enchant = xpSource("enchant", Text.key("adapt.xp_guide.enchanting.enchant"));
  private final Cooldowns cooldowns = cooldowns();
  private final Subscription steadyAnvil;

  public SkillEnchanting() {
    super(ID);
    registerConfiguration(Config.class);
    setColor(SkillMaterial.ENCHANTING.primary());
    setInterval(3909);
    setIcon(Id.minecraft("knowledge_book"));
    registerAdaptation(EnchantingQuickEnchant.ID, EnchantingQuickEnchant::new);
    registerAdaptation(EnchantingLapisReturn.ID, EnchantingLapisReturn::new);
    registerAdaptation(EnchantingXPReturn.ID, EnchantingXPReturn::new); //
    registerAdaptation(EnchantingAnvilSavant.ID, EnchantingAnvilSavant::new);
    registerAdaptation(EnchantingOfferReroll.ID, EnchantingOfferReroll::new);
    registerAdaptation(EnchantingBookshelfAttunement.ID, EnchantingBookshelfAttunement::new);
    registerAdaptation(EnchantingGrindstoneRecovery.ID, EnchantingGrindstoneRecovery::new);
    registerAdaptation(EnchantingCurseCleansing.ID, EnchantingCurseCleansing::new);
    registerAdaptation(EnchantingTomeRebinding.ID, EnchantingTomeRebinding::new);
    registerAdaptation(EnchantingSoulLink.ID, EnchantingSoulLink::new);
    registerAdaptation(EnchantingArcaneSiphon.ID, EnchantingArcaneSiphon::new);
    registerAdaptation(EnchantingRuneSight.ID, EnchantingRuneSight::new);
    registerAdaptation(EnchantingInfusionTransfer.ID, EnchantingInfusionTransfer::new);
    registerAdaptation(EnchantingEchoOfKnowledge.ID, EnchantingEchoOfKnowledge::new);
    pulseLearners(() -> ASCENSION_SLEEP_MILLIS, this::sleepAscensions);
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.enchanting"), Text.key("adapt.mutated.adjective.enchanting"))
        .fuel(EnchantingFuel::new)
        .upgrade(ArcaneHand.ID, ArcaneHand::new,
            List.of(EnchantingQuickEnchant.ID, EnchantingInfusionTransfer.ID, EnchantingTomeRebinding.ID), Set.of())
        .upgrade(FateWeaver.ID, FateWeaver::new,
            List.of(EnchantingOfferReroll.ID, EnchantingRuneSight.ID, EnchantingBookshelfAttunement.ID), Set.of())
        .upgrade(Soulforged.ID, Soulforged::new,
            List.of(EnchantingSoulLink.ID, EnchantingEchoOfKnowledge.ID, EnchantingCurseCleansing.ID), Set.of())
        .sounds(SoundPalette.of(Id.minecraft("item.ink_sac.use"), Id.minecraft("item.book.put"),
            Id.minecraft("block.chiseled_bookshelf.insert"), Id.minecraft("block.candle.ambient")))
        .tint(Rgb.of(0xffa8d8))
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("crafting_table")).key("challenge_enchant_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED).child(AdaptAdvancement.builder()
            .icon(Id.minecraft("knowledge_book"))
            .key("challenge_enchant_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchant_1k", "enchanted.items", 1000, () -> getConfig().challengeEnchantReward);
    registerMilestone("challenge_enchant_5k", "enchanted.items", 5000, () -> getConfig().challengeEnchantReward);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("experience_bottle"))
        .key("challenge_enchant_power_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("enchanting_table"))
            .key("challenge_enchant_power_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchant_power_100", "enchanted.power", 100, () -> getConfig().challengeEnchantReward);
    registerMilestone("challenge_enchant_power_1k", "enchanted.power", 1000, () -> getConfig().challengeEnchantReward * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bookshelf"))
        .key("challenge_enchant_high_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("enchanted_book"))
            .key("challenge_enchant_high_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchant_high_25", "enchanting.high.level", 25, () -> getConfig().challengeEnchantReward);
    registerMilestone("challenge_enchant_high_250", "enchanting.high.level", 250, () -> getConfig().challengeEnchantReward * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("experience_bottle"))
        .key("challenge_enchant_total_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("dragon_breath"))
            .key("challenge_enchant_total_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchant_total_500", "enchanting.total.levels", 500, () -> getConfig().challengeEnchantReward);
    registerMilestone("challenge_enchant_total_5k", "enchanting.total.levels", 5000, () -> getConfig().challengeEnchantReward * 2);
    registerMastery(GrindersArt.ID, Text.key("adapt.skill.enchanting.mastery.grinders_art"), GrindersArt.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_GRINDSTONE_USE, 0.75F));
    registerMastery(Soulwright.ID, Text.key("adapt.skill.enchanting.mastery.soulwright"), Soulwright.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.9F));
    registerGroup(Text.key("adapt.skill.enchanting.group.table"), List.of(Id.parseAdapt("adapt:enchanting/lapis_return"), Id.parseAdapt("adapt:enchanting/rune_sight"), Id.parseAdapt("adapt:enchanting/bookshelf_attunement"), Id.parseAdapt("adapt:enchanting/offer_reroll"), Id.parseAdapt("adapt:enchanting/xp_return")));
    registerGroup(Text.key("adapt.skill.enchanting.group.anvil"), List.of(Id.parseAdapt("adapt:enchanting/anvil_savant"), Id.parseAdapt("adapt:enchanting/grindstone_recovery"), Id.parseAdapt("adapt:enchanting/curse_cleansing"), Id.parseAdapt("adapt:enchanting/tome_rebinding"), Id.parseAdapt("adapt:enchanting/infusion_transfer"), Id.parseAdapt("adapt:enchanting/soul_link")));
    registerGroup(Text.key("adapt.skill.enchanting.group.books"), List.of(Id.parseAdapt("adapt:enchanting/arcane_siphon"), Id.parseAdapt("adapt:enchanting/echo_of_knowledge"), Id.parseAdapt("adapt:enchanting/quick_enchant")));
    steadyAnvil = AnvilLimitPort.current().onLift(this::steadiesAnvil);
  }

  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("cap", Format.f(getConfig().masterworkAnvilCostCap, 0));
  }

  @Override
  public Map<String, String> masterworkCapstoneValues() {
    return Map.of("cap", Format.f(getConfig().capstoneAnvilCostCap, 0), "was", Format.f(getConfig().masterworkAnvilCostCap, 0));
  }

  @Override
  public void unregister() {
    steadyAnvil.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    if (!e.platformCancelled() && !e.keepInventory() && !e.drops().isEmpty()) {
      AdaptApi.events().post(new SoulDropsEvent(e));
    }
  }

  /** The masterwork perk lets the player's anvil work past "Too Expensive!"; {@link #on(PrepareAnvilEvent)} prices it. */
  boolean steadiesAnvil(PlayerRef p) {
    return masterworked(p) && !shouldReturnForPlayer(p);
  }

  /**
   * The masterwork perk: prior work on the inputs adds nothing and the cost stops at the cap. Runs before the anvil
   * discounts so they cut the steadied cost. A stacked left input keeps its vanilla refusal.
   */
  @Handle(priority = EventPriority.LOW)
  public void on(PrepareAnvilEvent e) {
    PlayerRef p = e.player();
    ItemRef result = e.result();
    int cost = e.repairCost();
    List<ItemRef> inputs = e.inputs();
    if (p == null || result == null || result.isEmpty() || cost <= 0 || inputs.isEmpty() || present(inputs.get(0)) == null
        || inputs.get(0).amount() > 1 || !steadiesAnvil(p)) {
      return;
    }
    int priorWork = 0;
    for (int slot = 0; slot < Math.min(2, inputs.size()); slot++) {
      ItemRef input = present(inputs.get(slot));
      priorWork += input == null ? 0 : Math.max(0, input.priorWork());
    }
    int steadied = steadyCost(cost, priorWork, capstone(p) ? getConfig().capstoneAnvilCostCap : getConfig().masterworkAnvilCostCap);
    if (steadied < cost) {
      e.setRepairCost(steadied);
      AnvilCostPort.current().show(p, cost, steadied);
    }
  }

  /** {@code cost} without {@code priorWork}, at most {@code cap} and at least 1, never above {@code cost}. */
  static int steadyCost(int cost, int priorWork, int cap) {
    return Math.min(cost, Math.max(1, Math.min(Math.max(1, cap), cost - priorWork)));
  }

  private static ItemRef present(ItemRef item) {
    return item == null || item.isEmpty() ? null : item;
  }


  /**
   * Ascended gear physically carries one level past maximum where no level hook exists, and only Soulforged wakes or
   * settles it; while Soulforged is disabled or gone, the skill puts that gear to sleep.
   */
  private void sleepAscensions(PlayerRef p, long elapsedMillis) {
    for (Adaptation<?> upgrade : getUpgrades()) {
      if (upgrade instanceof Soulforged && upgrade.isEnabled()) {
        return;
      }
    }
    Soulforged.sleep(p.inventory());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      handleEnchantItemEvent(p, e);
    });

  }

  private void handleEnchantItemEvent(PlayerRef p, EnchantItemEvent e) {
    PlayerProfile adaptPlayer = getPlayer(p);
    int power = 0;
    for (int level : e.enchantsToAdd().values()) {
      power += level;
    }
    adaptPlayer.addStat("enchanted.items", 1);
    adaptPlayer.addStat("enchanted.power", power);
    Loc tableLocation = e.table().location().add(0.5D, 0.9D, 0.5D);
    if (e.expLevelCost() >= 30) {
      adaptPlayer.addStat("enchanting.high.level", 1);
      celebrateHighEnchant(p, tableLocation);
    }
    adaptPlayer.addStat("enchanting.total.levels", e.expLevelCost());

    if (!cooldowns.isReady(p.uuid(), getConfig().cooldownDelay)) {
      return;
    }
    cooldowns.mark(p.uuid());
    enchant.award(p, getConfig().enchantPowerXPMultiplier * power);
    int sparks = Math.min(20, 6 + (power * 2));
    EnchantingCues.play(this, tableLocation, EnchantingDeclarations.CUE_ENCHANT_SPARK,
        FxArgs.builder().integer("power", power).build(), FxPriority.AMBIENT, p, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, sparks, 0, 0, 0, 0.5D, 0.05D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.2F));
  }

  private void celebrateHighEnchant(PlayerRef cause, Loc location) {
    if (EnchantingCues.registered()) {
      EnchantingCues.play(this, location, EnchantingDeclarations.CUE_HIGH_ENCHANT, FxArgs.EMPTY, FxPriority.TRANSITION,
          cause, (FxEmitter ignored) -> {
          });
      return;
    }
    timeline(location, FxKind.AESTHETIC, cause)
        .duration(10)
        .priority(FxPriority.TRANSITION)
        .cullRadius(20.0D)
        .frame((f, tick, progress) -> {
          if ((tick & 1) == 0) {
            double curl = progress * progress;
            f.particle(Particles.END_ROD, 1, -0.29 + curl, 0.12 + progress, 0.2 - curl * 0.61, 0, 0);
          }
          if (tick == 0) {
            f.chord(Sounds.BLOCK_BEACON_ACTIVATE, 0.6F, 1.0F, Sounds.ENTITY_PLAYER_LEVELUP, 0.5F, 1.3F);
          }
        })
        .start();
  }


  protected static class Config extends SkillConfig {
    @ConfigDoc(value = "Controls Enchant Power XPMultiplier for the Enchanting skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double enchantPowerXPMultiplier = 45;
    @ConfigDoc(value = "Controls Cooldown Delay for the Enchanting skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long cooldownDelay = 5250;
    @ConfigDoc(value = "Controls Challenge Enchant Reward for the Enchanting skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeEnchantReward = 2500;
    @ConfigDoc(value = "Masterwork: highest level cost your anvil jobs can reach, after prior work is taken off.", impact = "Lower values make heavy anvil jobs cheaper; values of 40 or more let the vanilla refusal return for jobs that reach 40.")
    int masterworkAnvilCostCap = 30;
    @ConfigDoc(value = "Capstone: highest level cost your anvil jobs can reach once the Capstone is bought.", impact = "Lower values make heavy anvil jobs cheaper.")
    int capstoneAnvilCostCap = 20;

    public Config() {
    }
  }
}
