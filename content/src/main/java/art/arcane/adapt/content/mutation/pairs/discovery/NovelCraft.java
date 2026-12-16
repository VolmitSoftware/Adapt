package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.HashSet;
import java.util.Set;

/**
 * Discovery leading Crafting, first ability: the first time you ever craft an item, the craft pays experience for each
 * different material in the recipe, and from level 2 it gives a second result.
 */
public final class NovelCraft extends PairAbility<NovelCraft.Config> {
  private static final String CRAFTED = "discovery.pairs.novel-craft.crafted.";

  public NovelCraft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("knowledge_book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, perMaterial(level), 1);
    statLore(v, level >= getConfig().doubleFromLevel ? "2x" : "1x", 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    ItemRef result = e.currentItem();
    if (result == null || result.isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    PlayerProfile data = getPlayer(player);
    if (data == null || data.stat(CRAFTED + result.type()) > 0) {
      return;
    }
    Set<Id> materials = new HashSet<>();
    for (ItemRef ingredient : e.matrix()) {
      if (ingredient != null && !ingredient.isEmpty()) {
        materials.add(ingredient.type());
      }
    }
    ItemRef output = result.copy();
    SkillCrafting.afterCraft(e, receipt -> {
      String key = CRAFTED + output.type();
      if (data.stat(key) == 0 && getActiveLevel(player) > 0) {
        data.addStat(key, 1);
        int made = Math.min(output.amount(), receipt.made());
        fire(player, null, player.location(), false, new FirstCraft(output.copyWithAmount(made), materials.size()));
      }
    });
  }

  private record FirstCraft(ItemRef result, int materials) {
  }

  @Override
  public Outcome run(BlockUse use) {
    FirstCraft craft = context(FirstCraft.class);
    if (craft == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    player.giveExp(Math.max(1, craft.materials()) * perMaterial(use.level()));
    if (use.level() >= getConfig().doubleFromLevel && !BackpackItem.isBackpack(craft.result())) {
      // Dye recipes carry the old contents into the result. Only the newly crafted shell is a bonus.
      ItemRef bonus = craft.result().copy();
      bonus.clearStoredItems();
      if (bonus.storedItems().isEmpty()) {
        PairFinds.give(player, bonus);
      }
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(Id.adapt("discovery/novel_craft"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 8, 0.4D));
    return Outcome.INSTANT;
  }

  int perMaterial(int level) {
    return Math.max(0, byLevel(getConfig().experiencePerMaterialByLevel, level));
  }

  @ConfigDescription("Your first craft of an item pays experience for each material, and from level 2 gives a second result.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience points per different material at levels 1, 2 and 3.", impact = "Higher values pay more for new recipes.")
    int[] experiencePerMaterialByLevel = {2, 3, 5};
    @ConfigDoc(value = "The level from which a first craft gives a second result.", impact = "Lower values give the double result sooner.")
    int doubleFromLevel = 2;
  }
}
