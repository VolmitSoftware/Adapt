package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingAscension;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Chronos leading Enchanting, third ability: a chrono bottle in the main hand with an enchanted item in the off hand
 * lifts the item's enchantments onto books at their own levels, highest first, paying stored time for each. Curses and
 * enchantments past the vanilla maximum stay on the item.
 */
public final class Unwritten extends PairAbility<Unwritten.Config> {
  static final Id CUE = Id.adapt("chronos/unwritten");
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final Id PUT = Id.minecraft("item.book.put");
  private static final Set<Id> CURSES = Set.of(Id.minecraft("binding_curse"), Id.minecraft("vanishing_curse"));

  public Unwritten(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int lifted = byLevel(getConfig().liftedByLevel, level);
    statLore(v, lifted >= getConfig().allLabelFrom ? "All" : String.valueOf(lifted), 1);
    statLore(v, Format.f(byLevel(getConfig().secondsPerEnchantmentByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.hand() != Hand.MAIN_HAND
        || (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || (e.clickedBlock() != null && e.clickedBlock().type().path().endsWith("anvil"))
        || getActiveLevel(player) <= 0 || !AuraKit.bottles(player)
        || !ChronoTimeBottle.isBindableItem(player.inventory().mainHand())
        || !liftable(player.inventory().offHand()) || !UseDebounce.mayUse(e)) {
      return;
    }
    if (fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  private static boolean liftable(ItemRef item) {
    return item != null && !item.isEmpty() && !item.type().equals(BOOK) && !item.enchantments().isEmpty();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef item = player.inventory().offHand();
    if (!liftable(item)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double each = byLevel(getConfig().secondsPerEnchantmentByLevel, level);
    int affordable = (int) Math.floor((AuraKit.stored(player, Hand.MAIN_HAND) + 1.0E-6D) / each);
    List<Map.Entry<Id, Integer>> picked = candidates(item).stream()
        .limit(Math.min(byLevel(getConfig().liftedByLevel, level), affordable)).toList();
    if (picked.isEmpty() || !AuraKit.spend(player, Hand.MAIN_HAND, each * picked.size())) {
      return Outcome.MISSED;
    }
    List<ItemRef> books = new ArrayList<>();
    for (Map.Entry<Id, Integer> entry : picked) {
      item.removeEnchantment(entry.getKey());
      ItemRef book = AdaptApi.platform().host().items().create(BOOK, 1);
      book.setStoredEnchantment(entry.getKey(), entry.getValue());
      books.add(book);
    }
    player.inventory().setOffHand(item);
    for (ItemRef book : books) {
      for (ItemRef overflow : player.inventory().addItem(book)) {
        player.world().dropItem(player.location().position(), overflow);
      }
    }
    cue(player, new FxCue(CUE, FxArgs.builder().number("count", books.size()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.ENCHANT, 14, 0, 0.5D, 0, 0.4D, 0.4D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.5F, 0.6F)
        .sound(PUT, 0.6F, 1.0F));
    return Outcome.INSTANT;
  }

  /** The item's enchantments that may leave it, highest level first. */
  private List<Map.Entry<Id, Integer>> candidates(ItemRef item) {
    Set<Id> ascended = EnchantingAscension.ascended(item);
    List<Map.Entry<Id, Integer>> list = new ArrayList<>();
    for (Map.Entry<Id, Integer> entry : item.enchantments().entrySet()) {
      int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(entry.getKey());
      if (!CURSES.contains(entry.getKey()) && !ascended.contains(entry.getKey()) && entry.getValue() <= max) {
        list.add(Map.entry(entry.getKey(), entry.getValue()));
      }
    }
    list.sort(Comparator.comparingInt((Map.Entry<Id, Integer> entry) -> entry.getValue()).reversed()
        .thenComparing((Map.Entry<Id, Integer> entry) -> entry.getKey().toString()));
    return list;
  }

  @ConfigDescription("A Time in a Bottle in your main hand lifts the enchantments of the item in your off hand onto books.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enchantments lifted per use at levels 1, 2 and 3.", impact = "Higher values lift more at once.")
    int[] liftedByLevel = {1, 3, 99};
    @ConfigDoc(value = "Stored bottle seconds each lifted enchantment costs at levels 1, 2 and 3.", impact = "Lower values make lifting cheaper.")
    double[] secondsPerEnchantmentByLevel = {60D, 45D, 30D};
    @ConfigDoc(value = "Lifted count from which the stat line reads All.", impact = "Only changes the displayed text.")
    int allLabelFrom = 99;
  }
}
