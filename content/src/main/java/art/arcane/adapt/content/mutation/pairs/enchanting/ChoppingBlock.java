package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Enchanting leading Axes, third ability: chopping a log with an axe while a book of several enchantments sits in
 * your off hand splits enchantments off it into single books, as Tome Rebinding does at an anvil.
 */
public final class ChoppingBlock extends PairAbility<ChoppingBlock.Config> {
  public ChoppingBlock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().booksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null
        || !ItemKinds.isLog(block.type()) || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !EnchantingBooks.isMultiEnchantBook(player.inventory().offHand())) {
      return;
    }
    if (fire(player, null, block.center(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef book = player.inventory().offHand();
    if (!EnchantingBooks.isMultiEnchantBook(book)) {
      return Outcome.MISSED;
    }
    List<Map.Entry<Id, Integer>> stored = new ArrayList<>(book.storedEnchantments().entrySet());
    int split = Math.min(byLevel(getConfig().booksByLevel, use.level()), stored.size() - 1);
    ItemRef left = book.copy();
    List<ItemRef> singles = new ArrayList<>(split);
    for (int i = 0; i < split; i++) {
      Map.Entry<Id, Integer> enchant = stored.get(i);
      left.removeStoredEnchantment(enchant.getKey());
      ItemRef single = AdaptApi.platform().host().items().create(EnchantingBooks.ENCHANTED_BOOK);
      single.setStoredEnchantment(enchant.getKey(), EnchantingBooks.normalizedStoredLevel(enchant.getValue()));
      singles.add(single);
    }
    if (singles.isEmpty()) {
      return Outcome.MISSED;
    }
    player.inventory().setOffHand(left);
    for (ItemRef single : singles) {
      player.inventory().addItem(single).forEach((ItemRef over) -> player.world().dropItemNaturally(player.location().position(), over));
    }
    EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_REBIND,
        FxArgs.builder().integer("books", Math.min(singles.size(), 8)).integer("lost", 0).build(), FxPriority.TRANSITION,
        player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 12, 0, 0.3D, 0, 0.4D, 0.05D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 0.9F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Chopping a log with a book of several enchantments in your off hand splits single books off it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Single books split off per chop at levels 1, 2 and 3.", impact = "Higher values split books faster.")
    int[] booksByLevel = {1, 2, 3};
  }
}
