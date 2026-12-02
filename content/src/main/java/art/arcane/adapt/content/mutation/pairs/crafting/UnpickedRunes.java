package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.CraftingDeclarations;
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
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;

/** Crafting leading Enchanting, second ability: taking apart enchanted gear can give back one enchantment as a book. */
public final class UnpickedRunes extends PairAbility<UnpickedRunes.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private Subscription salvageKey = Subscription.NONE;

  public UnpickedRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    salvageKey = CraftingDeconstruction.PRESSES.takeover(this, (PlayerRef p) -> salvage(p, false));
  }

  @Override
  public void unregister() {
    salvageKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() == Hand.OFF_HAND || !BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_DECONSTRUCTION)) {
      return;
    }
    if (salvage(e.player(), true)) {
      e.setCancelled(true);
    }
  }

  private boolean salvage(PlayerRef player, boolean gesture) {
    if ((gesture && !player.isSneaking()) || !Salvage.SHEARS.equals(player.inventory().mainHand().type())
        || getActiveLevel(player) <= 0) {
      return false;
    }
    ItemEntityRef drop = Salvage.lookedAt(player);
    return drop != null && !drop.item().enchantments().isEmpty() && canSnatchItem(player, drop)
        && fire(player, null, drop.location(), false, drop);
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
    if (ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chanceByLevel, use.level())) {
      Map.Entry<Id, Integer> kept = pick(source.enchantments(), use.level());
      if (kept != null) {
        ItemRef book = AdaptApi.platform().host().items().create(BOOK, 1);
        book.setStoredEnchantment(kept.getKey(), kept.getValue());
        materials.add(book);
        cue(drop.location(), new FxCue(CraftingPairCues.UNPICKED_RUNE, FxArgs.builder()
                .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter unused) -> {
            });
      }
    }
    Salvage.replace(drop, materials);
    Salvage.wear(player, player.inventory().mainHand(), 8 * source.amount());
    cue(drop.location(), CraftingDeconstruction.deconstructCue(source, false, false, null), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 20, 0, 0.2D, 0, 0.3D, 0.3D)
        .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.9F, 1.2F));
    return Outcome.INSTANT;
  }

  /** The lowest level enchantment at level 1, a random one at level 2, the highest from level 3. */
  static Map.@Nullable Entry<Id, Integer> pick(Map<Id, Integer> enchantments, int level) {
    if (enchantments.isEmpty()) {
      return null;
    }
    List<Map.Entry<Id, Integer>> entries = new ArrayList<>(enchantments.entrySet());
    entries.sort(Map.Entry.comparingByValue());
    if (level <= 1) {
      return entries.getFirst();
    }
    if (level == 2) {
      return entries.get(ThreadLocalRandom.current().nextInt(entries.size()));
    }
    return entries.getLast();
  }

  @ConfigDescription("Taking apart an enchanted item can give back one of its enchantments as a book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the book at levels 1, 2 and 3.", impact = "Higher values return enchantments more often.")
    double[] chanceByLevel = {0.2D, 0.35D, 0.5D};
  }
}
