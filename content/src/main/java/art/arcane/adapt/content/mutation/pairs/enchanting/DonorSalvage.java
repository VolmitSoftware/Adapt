package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.ArcaneHand;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Crafting, third ability: sneak while a transfer moves the last enchantment off a donor and the
 * bare donor breaks down into part of its main crafting ingredient, as Deconstruction returns it.
 */
public final class DonorSalvage extends PairAbility<DonorSalvage.Config> {
  private final Map<UUID, ItemRef> donors = new ConcurrentHashMap<>();

  public DonorSalvage(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shears"));
    requires(ArcaneHand.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().returnByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void remember(InventoryClickEvent e) {
    PlayerRef player = e.player();
    donors.remove(player.uuid());
    ItemRef donor = e.cursor();
    if (e.click() == ClickKind.RIGHT && player.isSneaking() && ItemKinds.isItem(donor) && ItemKinds.isItem(e.currentItem())
        && !EnchantingBooks.ENCHANTED_BOOK.equals(donor.type()) && !donor.enchantments().isEmpty() && getActiveLevel(player) > 0) {
      donors.put(player.uuid(), donor.copy());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    ItemRef donor = donors.get(player.uuid());
    ItemRef after = e.cursor();
    if (donor == null || !ItemKinds.isItem(after) || !after.type().equals(donor.type()) || !after.enchantments().isEmpty()) {
      donors.remove(player.uuid());
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef donor = donors.remove(player.uuid());
    if (donor == null) {
      return Outcome.MISSED;
    }
    List<ItemRef> returned = new ArrayList<>();
    for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(donor)) {
      for (ItemRef part : CraftingDeconstruction.getDeconstructionOfferings(donor, recipe)) {
        int amount = (int) Math.round(part.amount() * byLevel(getConfig().returnByLevel, use.level()));
        if (amount > 0) {
          returned.add(part.copyWithAmount(amount));
        }
      }
      if (!returned.isEmpty()) {
        break;
      }
    }
    InventoryClickEvent e = context(InventoryClickEvent.class);
    if (returned.isEmpty() || e == null) {
      return Outcome.MISSED;
    }
    e.setCursor(AdaptApi.platform().host().items().empty());
    Loc anvil = EnchantingCues.menuTop(player);
    for (ItemRef part : returned) {
      EnchantingCues.flyIn(part, anvil, player);
      player.inventory().addItem(part).forEach((ItemRef over) -> player.world().dropItemNaturally(player.location().position(), over));
    }
    Loc eye = player.eyeLocation();
    EnchantingCues.play(this, eye, EnchantingDeclarations.CUE_SHATTER, FxArgs.builder().number("x", anvil.x() - eye.x())
            .number("y", anvil.y() - eye.y()).number("z", anvil.z() - eye.z()).build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx.particle(Particles.CRIT, 8, 0, 0, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A donor stripped bare by a transfer while you sneak breaks down into part of its main ingredient.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the main ingredient returned at levels 1, 2 and 3.", impact = "Higher values return more.")
    double[] returnByLevel = {0.4D, 0.55D, 0.75D};
  }
}
