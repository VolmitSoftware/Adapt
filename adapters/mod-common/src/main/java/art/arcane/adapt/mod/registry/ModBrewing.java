package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.declare.CustomPotion;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.predicates.PotionsPredicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.BrewingRecipe;
import net.minecraft.world.item.crafting.PotionIngredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Brewing of declared potions that name an ingredient and a base potion, as brewing recipes, one per bottle kind. */
public final class ModBrewing {
    private static final Logger LOGGER = LoggerFactory.getLogger("Adapt");
    private static final List<Item> BOTTLES = List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION);

    /** Adding {@code ingredient} to a bottle of {@code base} brews {@code result}. */
    public record Mix(Id id, Holder<Potion> base, Item ingredient, Holder<Potion> result) {
    }

    private ModBrewing() {
    }

    public static List<Mix> mixes() {
        List<Mix> mixes = new ArrayList<>();
        for (CustomPotion.Definition potion : ModRegistries.declare().potions().values()) {
            CustomPotion.Recipe recipe = potion.recipe();
            if (recipe == null) {
                continue;
            }
            Optional<Potion> base = BuiltInRegistries.POTION.getOptional(ModRefs.identifier(recipe.basePotion()));
            Optional<Potion> result = BuiltInRegistries.POTION.getOptional(ModRefs.identifier(potion.id()));
            Optional<Item> ingredient = BuiltInRegistries.ITEM.getOptional(ModRefs.identifier(recipe.ingredient()));
            if (base.isEmpty() || result.isEmpty() || ingredient.isEmpty() || ingredient.get() == Items.AIR) {
                LOGGER.warn("Adapt could not register the brewing recipe of {}", potion.id());
                continue;
            }
            mixes.add(new Mix(potion.id(), BuiltInRegistries.POTION.wrapAsHolder(base.get()), ingredient.get(),
                    BuiltInRegistries.POTION.wrapAsHolder(result.get())));
        }
        return mixes;
    }

    /** The recipes the recipe map gains for {@link #mixes()}. */
    public static List<RecipeHolder<?>> recipes() {
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        for (Mix mix : mixes()) {
            for (Item bottle : BOTTLES) {
                PotionIngredient input = PotionIngredient.of(bottle, PotionsPredicate.ofPotions(HolderSet.direct(List.of(mix.base()))));
                ItemStackTemplate output = ItemStackTemplate.fromNonEmptyStack(PotionContents.createItemStack(bottle, mix.result()));
                Id id = Id.of(mix.id().namespace(), "brewing/" + BuiltInRegistries.ITEM.getKey(bottle).getPath() + "_" + mix.id().path());
                ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE, ModRefs.identifier(id));
                recipes.add(new RecipeHolder<>(key, new BrewingRecipe(input, PotionIngredient.of(mix.ingredient()), output)));
            }
        }
        return recipes;
    }
}
