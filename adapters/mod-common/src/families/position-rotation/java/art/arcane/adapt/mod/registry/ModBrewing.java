package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.declare.CustomPotion;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Brewing of declared potions that name an ingredient and a base potion, as vanilla potion mixes. */
public final class ModBrewing {
    private static final Logger LOGGER = LoggerFactory.getLogger("Adapt");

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

    /** Adds the mixes to the brewing table a server builds. */
    public static void register(PotionBrewing.Builder builder) {
        for (Mix mix : mixes()) {
            builder.addMix(mix.base(), mix.ingredient(), mix.result());
        }
    }

    /** The recipe map gains nothing on this version; brewing is a mix table. */
    public static List<RecipeHolder<?>> recipes() {
        return List.of();
    }
}
