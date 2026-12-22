package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;

/**
 * Crafting leading Enchanting, second ability: taking apart enchanted gear with shears returns its enchantments as
 * books, the best one at level 1, the two best at level 2 and all of them at level 3. Gear a farmed mob dropped and
 * anything caught while fishing is refused.
 */
public final class UnpickedRunes extends PairAbility<UnpickedRunes.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final DataKey<Byte> FARMED = DataKey.adapt("farmed", DataCodecs.BYTE);
  private static final DataKey<Byte> FISHED = DataKey.adapt("fished", DataCodecs.BYTE);

  public UnpickedRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int books = byLevel(getConfig().booksByLevel, level);
    statLore(v, books >= getConfig().allFrom ? "All" : Format.f(books), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  /** Whether {@code item} dropped from a farmed mob or came out of the water on a line. */
  static boolean refused(ItemRef item) {
    return item.data().has(FARMED) || item.data().has(FISHED);
  }

  /** Tags what a line pulls out as fished, so it can never be unpicked. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerFishEvent e) {
    if (e.isCancelled() || e.state() != PlayerFishEvent.State.CAUGHT_FISH || !(e.caught() instanceof ItemEntityRef caught)
        || !caught.isValid() || caught.item().isEmpty() || caught.item().maxStackSize() != 1) {
      return;
    }
    ItemRef tagged = caught.item().copy();
    tagged.data().set(FISHED, (byte) 1);
    caught.setItem(tagged);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() == Hand.OFF_HAND) {
      return;
    }
    if (salvage(e.player())) {
      e.setCancelled(true);
    }
  }

  private boolean salvage(PlayerRef player) {
    if (!player.isSneaking() || !Salvage.SHEARS.equals(player.inventory().mainHand().type())
        || getActiveLevel(player) <= 0) {
      return false;
    }
    ItemEntityRef drop = Salvage.lookedAt(player);
    if (drop == null || drop.item().enchantments().isEmpty() || BOOK.equals(drop.item().type()) || refused(drop.item())
        || !canSnatchItem(player, drop)) {
      return false;
    }
    return Salvage.attempt(player, drop, () -> confirm(player, "salvage:" + drop.uuid(), drop.item()),
        () -> fire(player, null, drop.location(), false, drop));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemEntityRef drop = context(ItemEntityRef.class);
    if (drop == null || !drop.isValid()) {
      return Outcome.MISSED;
    }
    ItemRef source = drop.item().copy();
    List<ItemRef> materials = new ArrayList<>(Salvage.materials(source, 0.5D));
    if (materials.isEmpty()) {
      return Outcome.MISSED;
    }
    List<Map.Entry<Id, Integer>> returned = ranked(source, use.level());
    List<Map.Entry<Id, Integer>> kept = returned.subList(0, Math.min(returned.size(), byLevel(getConfig().booksByLevel, use.level())));
    for (Map.Entry<Id, Integer> enchantment : kept) {
      ItemRef book = AdaptApi.platform().host().items().create(BOOK, 1);
      book.setStoredEnchantment(enchantment.getKey(), enchantment.getValue());
      materials.add(book);
    }
    Salvage.replace(drop, materials);
    ScribedLibrary.learn(player, kept);
    Salvage.wear(player, player.inventory().mainHand(), 8 * source.amount());
    cue(drop.location(), CraftingDeconstruction.deconstructCue(source, false), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 20, 0, 0.2D, 0, 0.3D, 0.3D));
    cue(drop.location(), new FxCue(CraftingPairCues.UNPICKED_RUNE, FxArgs.builder().integer("books", kept.size()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 12, 0, 0.5D, 0, 0.3D, 0.3D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.9F, 1.2F));
    return Outcome.QUIET;
  }

  /**
   * The enchantments of {@code source} a take apart returns, curses removed, forged raises taken back, highest level
   * first and the ranked treasure kinds ahead of the rest of an equal level.
   */
  List<Map.Entry<Id, Integer>> ranked(ItemRef source, int level) {
    Set<String> cursed = Set.of(getConfig().cursed);
    List<String> rare = List.of(getConfig().rareFirst);
    List<Map.Entry<Id, Integer>> entries = new ArrayList<>();
    for (Map.Entry<Id, Integer> enchantment : source.enchantments().entrySet()) {
      if (!cursed.contains(enchantment.getKey().path())) {
        entries.add(Map.entry(enchantment.getKey(), EtchedReforge.unraised(source, enchantment.getKey(), enchantment.getValue())));
      }
    }
    entries.sort(Comparator.<Map.Entry<Id, Integer>>comparingInt(Map.Entry::getValue).reversed()
        .thenComparingInt((Map.Entry<Id, Integer> entry) -> rare.contains(entry.getKey().path()) ? 0 : 1)
        .thenComparing((Map.Entry<Id, Integer> entry) -> entry.getKey().toString()));
    return entries;
  }

  @ConfigDescription("Taking apart enchanted gear with shears returns its enchantments as books.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Books returned at levels 1, 2 and 3, best enchantments first; a number past the item's count returns all.", impact = "Higher values return more of an item's enchantments.")
    int[] booksByLevel = {1, 2, 99};
    @ConfigDoc(value = "Enchantments that rank ahead of others of the same level, as vanilla names without the minecraft prefix.", impact = "Listed enchantments are returned first when only some can be.")
    String[] rareFirst = {"mending", "frost_walker", "swift_sneak", "soul_speed"};
    @ConfigDoc(value = "Curses, as vanilla names without the minecraft prefix.", impact = "Listed enchantments are lost when the item is taken apart.")
    String[] cursed = {"binding_curse", "vanishing_curse"};
    @ConfigDoc(value = "A books count at or above this shows as All in the tooltip.", impact = "Only changes how the stat reads.")
    int allFrom = 99;
  }
}
