package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Discovery, second ability: gear you find in a structure chest is marked, and grinding it always
 * gives up its enchantments as books.
 */
public final class RelicGrind extends PairAbility<RelicGrind.Config> {
  private static final DataKey<Byte> RELIC = DataKey.adapt("enchanting-relic", DataCodecs.BYTE);


  public RelicGrind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().booksByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerLootGenerateEvent e) {
    PlayerRef player = e.player();
    Loc at = e.location();
    if (getActiveLevel(player) <= 0 || at.world() == null) {
      return;
    }
    AdaptApi.scheduler().runAt(at, () -> mark(at.world().blockAt(at).container()), 1L);
  }

  private static void mark(InventoryRef loot) {
    if (loot == null) {
      return;
    }
    for (int slot = 0; slot < loot.size(); slot++) {
      ItemRef item = loot.item(slot);
      if (ItemKinds.isItem(item) && !item.enchantments().isEmpty() && !item.data().has(RELIC)) {
        ItemRef marked = item.copy();
        marked.data().set(RELIC, (byte) 1);
        if (EnchantingCues.registered()) {
          EnchantingDeclarations.RELIC.write(marked, loot.size() > 0 ? "the ruins" : "");
        }
        loot.setItem(slot, marked);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    EnchantingGrindstones.Pull pull = level <= 0 ? null : EnchantingGrindstones.pull(e, level);
    if (pull == null || !pull.source().data().has(RELIC) || books(pull.source(), level).isEmpty()) {
      return;
    }
    List<ItemRef> books = books(pull.source(), level);
    EnchantingPairKit.afterGrind(player, pull, () -> fire(player, null, player.location(), false, new Recovered(books)));
  }

  @Override
  public Outcome run(BlockUse use) {
    Recovered recovered = context(Recovered.class);
    if (recovered == null || recovered.books().isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc grindstone = EnchantingCues.menuTop(player);
    for (ItemRef book : recovered.books()) {
      EnchantingCues.flyIn(book, grindstone, player);
      EnchantingGrindstones.deliver(player, book);
    }
    EnchantingCues.play(this, player.eyeLocation(), EnchantingDeclarations.CUE_GRIND_GATHER, FxArgs.EMPTY,
        FxPriority.TRANSITION, player, (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 12, 0, 0, 0, 0.5D, 0.05D));
    return Outcome.INSTANT;
  }

  /** The books a relic gives up: random enchantments, or the highest first from the top level. */
  private List<ItemRef> books(ItemRef relic, int level) {
    List<Map.Entry<Id, Integer>> enchants = new ArrayList<>();
    for (Map.Entry<Id, Integer> entry : relic.enchantments().entrySet()) {
      if (!EnchantingCurseCleansing.isCurse(entry.getKey())) {
        enchants.add(Map.entry(entry.getKey(), entry.getValue()));
      }
    }
    if (level >= getConfig().highestFirstLevel) {
      enchants.sort(Comparator.comparingInt((Map.Entry<Id, Integer> entry) -> entry.getValue()).reversed());
    } else {
      Collections.shuffle(enchants, ThreadLocalRandom.current());
    }
    List<ItemRef> books = new ArrayList<>();
    for (int i = 0; i < Math.min(enchants.size(), byLevel(getConfig().booksByLevel, level)); i++) {
      ItemRef book = EnchantingGrindstones.book(enchants.get(i).getKey(), enchants.get(i).getValue());
      if (book != null) {
        books.add(book);
      }
    }
    return books;
  }

  private record Recovered(List<ItemRef> books) {
  }

  @ConfigDescription("Gear you find in structure chests always gives up books at the grindstone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Books one found piece gives up at levels 1, 2 and 3.", impact = "Higher values recover more enchantments.")
    int[] booksByLevel = {1, 1, 2};
    @ConfigDoc(value = "Level from which the highest enchantments come first.", impact = "Lower values pick the best enchantments sooner.")
    int highestFirstLevel = 3;
  }
}
