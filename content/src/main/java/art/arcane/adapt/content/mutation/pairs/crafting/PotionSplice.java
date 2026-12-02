package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Crafting leading Brewing, second ability: two potions of one effect craft into a single longer bottle. */
public final class PotionSplice extends PairAbility<PotionSplice.Config> {
  static final Id RECIPE = Id.adapt("crafting-potion-splice");
  private static final Id POTION = Id.minecraft("potion");

  public PotionSplice(MutationSlot slot) {
    super(slot, Config.class, POTION);
    ItemRef potion = AdaptApi.platform().host().items().create(POTION, 1);
    Ingredient brewed = new Ingredient.Matching(POTION, potion, (ItemRef item) -> !FoodMarks.effects(item).isEmpty());
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(brewed, brewed), potion));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shorterShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PrepareItemCraftEvent e) {
    if (!RECIPE.equals(e.recipeKey())) {
      return;
    }
    int level = getActiveLevel(e.player());
    ItemRef spliced = level > 0 ? spliced(e.matrix(), level) : null;
    e.setResult(spliced == null ? AdaptApi.platform().host().items().empty() : spliced);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    if (RECIPE.equals(e.recipeKey()) && spliced(e.matrix(), 1) != null && (!Refunds.takes(e) || !fire(e.player(), null, e.player().location(), false, e))) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    ItemRef spliced = e == null ? null : spliced(e.matrix(), use.level());
    if (spliced == null) {
      return Outcome.MISSED;
    }
    e.setCurrentItem(spliced);
    return Outcome.INSTANT;
  }

  /** One bottle of the shared effect lasting the longer length plus a share of the shorter, or null. */
  @Nullable ItemRef spliced(List<ItemRef> matrix, int level) {
    List<ItemRef> potions = new ArrayList<>();
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty()) {
        potions.add(cell);
      }
    }
    if (potions.size() != 2) {
      return null;
    }
    List<EffectInstance> first = FoodMarks.effects(potions.get(0));
    List<EffectInstance> second = FoodMarks.effects(potions.get(1));
    if (first.isEmpty() || second.isEmpty() || !first.getFirst().type().equals(second.getFirst().type())) {
      return null;
    }
    EffectInstance a = first.getFirst();
    EffectInstance b = second.getFirst();
    EffectInstance longer = a.durationTicks() >= b.durationTicks() ? a : b;
    EffectInstance shorter = longer == a ? b : a;
    int ticks = longer.durationTicks() + (int) Math.round(shorter.durationTicks() * byLevel(getConfig().shorterShareByLevel, level));
    ItemRef spliced = (longer == a ? potions.get(0) : potions.get(1)).copyWithAmount(1);
    PotionContents contents = spliced.potionContents().orElse(PotionContents.EMPTY);
    spliced.setPotionContents(contents.withPotion(null).withCustomEffects(List.of(EffectInstance.of(longer.type(), ticks,
        Math.max(longer.amplifier(), shorter.amplifier())))));
    ItemVariants.apply(spliced, ItemVariants.POTION_SPLICE);
    return spliced;
  }

  @ConfigDescription("Two potions of the same effect craft into one bottle lasting the longer length plus part of the shorter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the shorter potion's length added at levels 1, 2 and 3.", impact = "Higher values make spliced potions last longer.")
    double[] shorterShareByLevel = {0.25D, 0.4D, 0.6D};
  }
}
