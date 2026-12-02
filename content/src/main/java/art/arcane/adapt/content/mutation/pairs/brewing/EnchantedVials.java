package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Enchanting, first ability: an enchanted book goes into your stand as a last ingredient on a finished
 * potion. The book is spent and the potions gain a second effect matching its highest enchantment. The book is read
 * when you put it in, since the stand eats it before the brew completes.
 */
public final class EnchantedVials extends PairAbility<EnchantedVials.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final int INGREDIENT_SLOT = 3;
  private static final List<String> BASES = List.of("swiftness", "strength", "regeneration", "fire_resistance",
      "night_vision", "water_breathing", "leaping", "invisibility", "slow_falling", "healing", "poison", "weakness");
  private static final Map<Id, Id> GIFTS = Map.of(
      Id.minecraft("sharpness"), Id.minecraft("strength"),
      Id.minecraft("protection"), Id.minecraft("resistance"),
      Id.minecraft("feather_falling"), Id.minecraft("slow_falling"),
      Id.minecraft("respiration"), Id.minecraft("water_breathing"),
      Id.minecraft("fire_protection"), Id.minecraft("fire_resistance"),
      Id.minecraft("efficiency"), Id.minecraft("haste"),
      Id.minecraft("depth_strider"), Id.minecraft("dolphins_grace"));
  private final Map<BlockRef, ItemRef> books = new ConcurrentHashMap<>();

  public EnchantedVials(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bookshelf"));
    for (String base : BASES) {
      ItemRef potion = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft(base));
      registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-vial-" + base.replace('_', '-')), BOOK, potion,
          potion.copy(), 400, 20));
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  /**
   * A stand takes no book by itself, so a book gets in only as the ingredient clicked into an empty slot: that book
   * is the one that brews, and one with nothing to give is refused there.
   */
  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    ItemRef book = e.cursor();
    if (e.viewKind() != InventoryKind.BREWING || e.clickedKind() != InventoryKind.BREWING || e.rawSlot() != INGREDIENT_SLOT
        || book == null || !BOOK.equals(book.type())) {
      return;
    }
    Optional<BlockRef> stand = e.player().openContainerBlock();
    if (stand.isEmpty() || !stand.get().brewingStand().map((BrewingStandRef inside) -> inside.ingredient().isEmpty()).orElse(false)) {
      return;
    }
    if (gift(book) == null && getActiveLevel(e.player()) > 0) {
      e.setCancelled(true);
      return;
    }
    books.put(stand.get(), book.copyWithAmount(1));
  }

  /** The stand used the book up before anyone could take its gift, so a brew that gave nothing hands the book back. */
  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    if (StandBrews.recipe(this, e) == null) {
      return;
    }
    ItemRef book = books.remove(e.block());
    if (book == null) {
      return;
    }
    PlayerRef brewer = StandBrews.brewer(e);
    boolean given = brewer != null && getActiveLevel(brewer) > 0
        && fire(brewer, null, e.block().center(), false, new Vial(e, book));
    if (!given) {
      StandBrews.stand(e).ifPresent((BrewingStandRef stand) -> giveBack(e.block(), stand, book));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Vial vial = context(Vial.class);
    BrewingRecipe recipe = vial == null ? null : StandBrews.recipe(this, vial.event());
    Optional<BrewingStandRef> stand = vial == null ? Optional.empty() : StandBrews.stand(vial.event());
    Id gift = vial == null ? null : gift(vial.book());
    if (recipe == null || stand.isEmpty() || gift == null) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().shareByLevel, use.level());
    for (int slot : StandBrews.filled(stand.get(), recipe)) {
      ItemRef bottle = stand.get().bottle(slot);
      List<EffectInstance> effects = Brews.effects(bottle);
      int longest = 0;
      for (EffectInstance effect : effects) {
        longest = Math.max(longest, Brews.instant(effect.type()) ? 0 : effect.durationTicks());
      }
      List<EffectInstance> added = new ArrayList<>(bottle.potionContents().orElseThrow().customEffects());
      added.add(EffectInstance.of(gift, Math.max(getConfig().shortestTicks, (int) Math.round(longest * share)), 0));
      Brews.setEffects(bottle, added);
      BrewingDeclarations.VIAL_ENCHANT.write(bottle, gift.toString());
      stand.get().setBottle(slot, bottle);
    }
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.VIAL_GLINT), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.ENCHANT, 16, 0.3D, 0.4D, 0.3D, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  private static void giveBack(BlockRef block, BrewingStandRef stand, ItemRef book) {
    if (stand.ingredient().isEmpty()) {
      stand.setIngredient(book);
    } else {
      block.world().dropItemNaturally(block.center().position(), book);
    }
  }

  private record Vial(AdaptBrewCompleteEvent event, ItemRef book) {
  }

  /** The effect the book's highest enchantment with a match gives, or null. */
  static Id gift(ItemRef book) {
    Id best = null;
    int bestLevel = 0;
    for (Map.Entry<Id, Integer> entry : book.storedEnchantments().entrySet()) {
      if (GIFTS.containsKey(entry.getKey()) && entry.getValue() > bestLevel) {
        best = GIFTS.get(entry.getKey());
        bestLevel = entry.getValue();
      }
    }
    return best;
  }

  @ConfigDescription("An enchanted book in your stand adds a second effect matching its enchantment to your potions.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the potion's length the second effect lasts at levels 1, 2 and 3.", impact = "Higher values keep the second effect longer.")
    double[] shareByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Shortest the second effect lasts, in ticks, for instant potions.", impact = "Higher values give instant potions a longer second effect.")
    int shortestTicks = 600;
  }
}
