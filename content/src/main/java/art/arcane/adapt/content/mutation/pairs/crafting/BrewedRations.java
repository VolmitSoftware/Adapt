package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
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
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Crafting leading Brewing, first ability: a food crafted with a potion comes out as several portions, each giving
 * the potion's first effect when eaten. Portions of an instant effect stack to a smaller size than the rest.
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
    for (String food : FOODS) {
      ItemRef shown = AdaptApi.platform().host().items().create(Id.minecraft(food), 1);
      registerRecipe(RecipeSpec.shapeless(recipe(food), List.of(Ingredient.of(Id.minecraft(food)), Ingredient.of(POTION)),
          shown));
    }
  }

  /**
   * The recipe for one food: the food and any potion, by type alone, so no predicate ingredient lets a recipe count a
   * potion stack twice. The prepare handler shows nothing for a potion without an effect.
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

  @Handle(priority = EventPriority.HIGH)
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
    if (effect == null || getActiveLevel(e.player()) <= 0) {
      return;
    }
    if (Brews.instant(effect.type())) {
      Brews.apply(e.player(), List.of(effect), null);
    } else {
      e.player().addEffect(effect);
    }
    play(e.player(), "eat", effect, e.item().type());
  }

  private void play(PlayerRef player, String kind, EffectInstance effect, Id food) {
    Rgb potion = BrewFx.color(List.of(effect));
    boolean craft = "craft".equals(kind);
    Loc at = craft ? Refunds.bench(player) : FxAnchors.hand(player, Hand.MAIN_HAND);
    FxArgs args = FxArgs.builder().text("kind", kind).color("potion", potion).id("item", food).build();
    cue(at, new FxCue(CraftingPairCues.BREWED_RATIONS, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.dustBurst(potion, craft ? 8 : 5, 0.25D, 0.8F);
          if (craft) {
            fx.sound(Id.minecraft("item.bottle.empty"), 0.7F, 1.2F);
          }
        });
    if (craft) {
      GuardFx.packDrop(this, at, player, PackLook.FRAGMENT, potion, 3, 0.12D, Vec3.UP, 0.3D, 8);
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
    play(use.player(), "craft", FoodMarks.read(rations.data().get(BREW)), rations.type());
    return Outcome.QUIET;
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
    if (Brews.instant(carried.type())) {
      rations.setMaxStackSize(getConfig().instantStackSize);
    }
    List<String> lore = new ArrayList<>(rations.lore());
    lore.add(TextFormat.AQUA + carried.type().path().replace('_', ' ') + " " + TextFormat.GRAY + Format.duration(ticks * 50L, 0));
    rations.setLore(lore);
    ItemVariants.apply(rations, ItemVariants.BREWED_RATIONS);
    return rations;
  }

  @ConfigDescription("A food crafted with a potion comes out as portions that each give the potion's effect when eaten.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Portions one food and one potion make at levels 1, 2 and 3.", impact = "Higher values stretch a potion over more meals.")
    int[] portionsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of the potion's length each portion gives at levels 1, 2 and 3.", impact = "Higher values make each portion last longer.")
    double[] lengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Largest stack of portions that carry an instant effect such as Healing.", impact = "Higher values let one slot hold more instant doses.")
    int instantStackSize = 16;
  }
}
