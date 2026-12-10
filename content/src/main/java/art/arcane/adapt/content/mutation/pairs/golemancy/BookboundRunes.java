package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Golemancy leading Enchanting, second ability: sneak and use a golem rune with an enchanted book in your off hand.
 * The book is used up and the rune comes out a tier higher.
 */
public final class BookboundRunes extends PairAbility<BookboundRunes.Config> {

  private static final Id BOOK = Id.minecraft("enchanted_book");

  public BookboundRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().tiersByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().bookLevelByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.isUseDenied() && e.hand() == Hand.MAIN_HAND && e.action().isRightClick() && player.isSneaking()
        && bind(player)) {
      e.setCancelled(true);
    }
  }

  private boolean bind(PlayerRef player) {
    ItemRef held = player.inventory().mainHand();
    ItemRef book = player.inventory().offHand();
    int level = getActiveLevel(player);
    Optional<GolemRune> rune = GolemItems.runeOf(held);
    if (level <= 0 || rune.isEmpty() || book == null || !BOOK.equals(book.type())) {
      return false;
    }
    String refusal = refusal(held, rune.get(), book, level);
    if (refusal != null) {
      HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + "." + refusal).resolve(player));
      fx(player.location().add(0, 1.2D, 0), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_DISPENSER_FAIL, 0.5F, 1.2F);
      return true;
    }
    fire(player, null, player.location(), false);
    return true;
  }

  /** The message key suffix saying why this rune and book cannot bind at {@code level}, or null when they can. */
  private @Nullable String refusal(ItemRef held, GolemRune rune, ItemRef book, int level) {
    if (held.amount() != 1) {
      return "one_rune";
    }
    if (rune.tier() >= GolemRuneType.MAX_TIER) {
      return "max_tier";
    }
    return bookLevel(book) < byLevel(getConfig().bookLevelByLevel, level) ? "weak_book" : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef held = player.inventory().mainHand();
    ItemRef book = player.inventory().offHand();
    Optional<GolemRune> rune = GolemItems.runeOf(held);
    if (rune.isEmpty() || book == null || !BOOK.equals(book.type()) || refusal(held, rune.get(), book, use.level()) != null) {
      return Outcome.MISSED;
    }
    int tier = Math.min(GolemRuneType.MAX_TIER, rune.get().tier() + byLevel(getConfig().tiersByLevel, use.level()));
    player.inventory().setMainHand(GolemItems.rune(new GolemRune(rune.get().aspect(), tier)));
    player.inventory().setOffHand(AdaptApi.platform().host().items().empty());
    cue(player.location().add(0, 1.2D, 0), FxCue.of(GolemancyDeclarations.CUE_PAGE_FOLD), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 16, 0.6D));
    return Outcome.INSTANT;
  }

  private static int bookLevel(ItemRef book) {
    int best = 0;
    for (int level : book.storedEnchantments().values()) {
      best = Math.max(best, level);
    }
    return best;
  }

  @ConfigDescription("Sneak and use a golem rune with an enchanted book in your off hand to raise its tier.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tiers a rune rises at levels 1, 2 and 3.", impact = "Higher values raise runes further.")
    int[] tiersByLevel = {1, 1, 2};
    @ConfigDoc(value = "Lowest enchantment level the book must hold at levels 1, 2 and 3.", impact = "Lower values accept weaker books.")
    int[] bookLevelByLevel = {3, 2, 1};
  }
}
