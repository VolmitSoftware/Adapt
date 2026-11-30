package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Crafting leading Brewing, first ability: a food crafted with a potion comes out as several portions, each giving
 * the potion's first effect when eaten.
 */
public final class BrewedRations extends PairAbility<BrewedRations.Config> {
  static final String RECIPE_PREFIX = "crafting-brewed-ration-";
  private static final DataKey<String> BREW = DataKey.adapt("brewed_ration", DataCodecs.STRING);
  private static final Id POTION = Id.minecraft("potion");
  static final List<String> FOODS = List.of("bread", "cooked_beef", "cooked_porkchop", "cooked_chicken", "cooked_mutton",
      "cooked_rabbit", "cooked_cod", "cooked_salmon", "baked_potato", "apple", "carrot", "potato", "beetroot",
      "melon_slice", "sweet_berries", "cookie", "pumpkin_pie", "dried_kelp");

  public BrewedRations(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    ItemRef potion = AdaptApi.platform().host().items().create(POTION, 1);
    Ingredient brewed = new Ingredient.Matching(POTION, potion, (ItemRef item) -> !FoodMarks.effects(item).isEmpty());
    for (String food : FOODS) {
      ItemRef shown = AdaptApi.platform().host().items().create(Id.minecraft(food), 1);
      registerRecipe(RecipeSpec.shapeless(recipe(food), List.of(new Ingredient.Matching(Id.minecraft(food), shown,
          (ItemRef item) -> true), brewed), shown));
    }
  }

  /**
   * The recipe for one food. Each food has its own recipe of two matched ingredients, the shape Potion Splice crafts
   * with, since a type list beside a matched potion never showed a result on Paper.
   */
  static Id recipe(String food) {
    return Id.adapt(RECIPE_PREFIX + food.replace('_', '-'));
  }

  private static boolean isRation(@Nullable Id recipe) {
    return recipe != null && "adapt".equals(recipe.namespace()) && recipe.path().startsWith(RECIPE_PREFIX);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().portionsByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().lengthByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PrepareItemCraftEvent e) {
    if (!isRation(e.recipeKey())) {
      return;
    }
    int level = getActiveLevel(e.player());
    ItemRef rations = level > 0 ? rations(e.matrix(), level) : null;
    e.setResult(rations == null ? AdaptApi.platform().host().items().empty() : rations);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    if (!isRation(e.recipeKey()) || rations(e.matrix(), 1) == null) {
      return;
    }
    if (!Refunds.takes(e) || Refunds.batch(e) || !fire(e.player(), null, e.player().location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    EffectInstance effect = FoodMarks.read(e.item().data().get(BREW));
    if (effect != null) {
      e.player().addEffect(effect);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    ItemRef rations = e == null ? null : rations(e.matrix(), use.level());
    if (rations == null) {
      return Outcome.MISSED;
    }
    e.setCurrentItem(rations);
    return Outcome.INSTANT;
  }

  /** The food in the grid as portions carrying the potion's first effect, or null when the grid is not a ration. */
  @Nullable ItemRef rations(List<ItemRef> matrix, int level) {
    ItemRef food = null;
    EffectInstance effect = null;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      List<EffectInstance> effects = FoodMarks.effects(cell);
      if (!effects.isEmpty()) {
        effect = effects.getFirst();
      } else if (FOODS.contains(cell.type().path())) {
        food = cell;
      }
    }
    if (food == null || effect == null) {
      return null;
    }
    int ticks = Math.max(20, (int) Math.round(effect.durationTicks() * byLevel(getConfig().lengthByLevel, level)));
    EffectInstance carried = EffectInstance.of(effect.type(), ticks, effect.amplifier());
    ItemRef rations = food.copyWithAmount(Math.min(food.maxStackSize(), byLevel(getConfig().portionsByLevel, level)));
    rations.data().set(BREW, FoodMarks.write(carried));
    List<String> lore = new ArrayList<>(rations.lore());
    lore.add(TextFormat.AQUA + carried.type().path().replace('_', ' ') + " " + TextFormat.GRAY + Format.duration(ticks * 50L, 0));
    rations.setLore(lore);
    return rations;
  }

  @ConfigDescription("A food crafted with a potion comes out as portions that each give the potion's effect when eaten.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Portions one food and one potion make at levels 1, 2 and 3.", impact = "Higher values stretch a potion over more meals.")
    int[] portionsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of the potion's length each portion gives at levels 1, 2 and 3.", impact = "Higher values make each portion last longer.")
    double[] lengthByLevel = {0.5D, 0.75D, 1D};
  }
}
