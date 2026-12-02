package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Enchanting, first ability: an enchanted book of Fortune or Silk Touch you carry lends its
 * enchantment to your pickaxe on ore, Silk Touch while you sneak and Fortune otherwise. The book is kept.
 */
public final class BookBoundPick extends PairAbility<BookBoundPick.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");
  static final Id FORTUNE = Id.minecraft("fortune");
  static final Id SILK_TOUCH = Id.minecraft("silk_touch");

  public BookBoundPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.toRoman(byLevel(getConfig().fortuneCapByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    ItemRef tool = player.inventory().mainHand();
    if (getActiveLevel(player) <= 0 || e.items().isEmpty() || !PickaxeVein.isOre(e.brokenState().type())
        || !ItemKinds.isPickaxe(tool) || tool.enchantments().containsKey(SILK_TOUCH)
        || tool.enchantments().containsKey(FORTUNE)) {
      return;
    }
    if (bookLevel(player, stance(player) ? SILK_TOUCH : FORTUNE) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    boolean landed = stance(player) ? silk(e) : fortune(e, Math.min(bookLevel(player, FORTUNE),
        byLevel(getConfig().fortuneCapByLevel, use.level())));
    if (!landed) {
      return Outcome.MISSED;
    }
    cue(e.block().center(),
        new FxCue(PickaxesDeclarations.CUE_BOOK_GLINT, FxArgs.builder().flag("silk", stance(player)).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.ENCHANT, 10, 0, 0, 0, 0.4D, 0.4D));
    return Outcome.INSTANT;
  }

  private static boolean silk(BlockDropItemEvent e) {
    ItemRef block = AdaptApi.platform().host().items().create(e.brokenState().type(), 1);
    if (block == null || block.isEmpty()) {
      return false;
    }
    List<ItemEntityRef> items = e.items();
    ItemEntityRef kept = items.getFirst();
    for (int index = items.size() - 1; index > 0; index--) {
      items.remove(index).remove();
    }
    kept.setItem(block);
    return true;
  }

  private static boolean fortune(BlockDropItemEvent e, int level) {
    if (level <= 0) {
      return false;
    }
    int bonus = Math.max(0, ThreadLocalRandom.current().nextInt(level + 2) - 1);
    if (bonus <= 0) {
      return false;
    }
    boolean grew = false;
    for (ItemEntityRef entity : e.items()) {
      ItemRef stack = entity.item();
      if (stack.type().equals(e.brokenState().type())) {
        continue;
      }
      entity.setItem(stack.copyWithAmount(Math.min(stack.maxStackSize(), stack.amount() * (bonus + 1))));
      grew = true;
    }
    return grew;
  }

  /** The best level of {@code enchantment} stored on an enchanted book in the player's inventory. */
  static int bookLevel(PlayerRef player, Id enchantment) {
    int best = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && BOOK.equals(item.type())) {
        best = Math.max(best, item.storedEnchantments().getOrDefault(enchantment, 0));
      }
    }
    return best;
  }

  @ConfigDescription("A Fortune or Silk Touch book you carry lends its enchantment to your pickaxe on ore.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest Fortune level a book lends at levels 1, 2 and 3.", impact = "Higher values let stronger books pay off.")
    int[] fortuneCapByLevel = {1, 2, 3};
  }

  private static boolean stance(PlayerRef player) {
    return BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.MINING_STANCE) ? player.isSneaking() : BindingRoute.down(player, PickaxesDeclarations.Bindings.MINING_STANCE);
  }
}
