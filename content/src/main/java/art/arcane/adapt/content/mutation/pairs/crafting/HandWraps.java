package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Unarmed, first ability: string around leather makes hand wraps for the off hand. Punching bare
 * handed with them on adds fist damage, and crafted wraps can roll Masterwork, which makes them last longer.
 */
public final class HandWraps extends PairAbility<HandWraps.Config> {
  static final Id RECIPE = Id.adapt("crafting-hand-wraps");

  public HandWraps(MutationSlot slot) {
    super(slot, Config.class, Wraps.BASE);
    registerRecipe(RecipeSpec.shaped(RECIPE, List.of("SSS", "SLS", "SSS"),
        Map.of('S', Ingredient.of(Id.minecraft("string")), 'L', Ingredient.of(Wraps.BASE)),
        AdaptApi.platform().host().items().create(Wraps.BASE, 1)));
    registerPairItem("hand_wraps", () -> Wraps.create(getConfig().punches));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (RECIPE.equals(e.recipeKey())) {
      e.setResult(getActiveLevel(e.player()) > 0 ? Wraps.create(getConfig().punches)
          : AdaptApi.platform().host().items().empty());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (!RECIPE.equals(e.recipeKey()) || !Refunds.takes(e) || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef rolled = Forging.roll(player, Wraps.create(getConfig().punches), 1D, ThreadLocalRandom.current()::nextDouble);
    e.setCurrentItem(Wraps.withMax(rolled, getConfig().punches + Forging.points(rolled)));
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && player.inventory().mainHand().isEmpty()
        && Wraps.is(player.inventory().offHand()) && Wraps.left(player.inventory().offHand()) > 0
        && getActiveLevel(player) > 0) {
      fire(player, null, e.entity().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    refresh(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    refresh(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    refresh(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    refresh(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    refresh(e.player());
  }

  /** Redraws the arm wrap from whatever the off hand holds once the event has moved the items. */
  private static void refresh(PlayerRef player) {
    AdaptApi.scheduler().runEntity(player, () -> Wraps.show(player, player.inventory().offHand()), 1L);
  }

  /** The wrap on the arm is the feedback, so punches add no shared pair voice. */
  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    ItemRef wraps = player.inventory().offHand();
    if (e == null || !Wraps.is(wraps) || Wraps.left(wraps) <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().damageByLevel, use.level()));
    ItemRef worn = Wraps.withLeft(wraps, Wraps.left(wraps) - 1);
    player.inventory().setOffHand(worn);
    Wraps.show(player, worn);
    return Outcome.INSTANT;
  }

  @ConfigDescription("String around leather makes hand wraps for the off hand that add fist damage to bare handed punches.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fist damage the wraps add at levels 1, 2 and 3.", impact = "Higher values punch harder.")
    double[] damageByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Punches fresh wraps last before Masterwork adds its points.", impact = "Higher values make wraps last longer.")
    int punches = 96;
  }
}
