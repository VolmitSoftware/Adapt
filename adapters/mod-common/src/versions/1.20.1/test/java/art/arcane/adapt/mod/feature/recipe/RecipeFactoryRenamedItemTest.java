package art.arcane.adapt.mod.feature.recipe;

import art.arcane.adapt.mod.platform.item.ModItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Recipes speak 26.x ids; on 1.20.1 a renamed item resolves to its older name instead of failing the recipe. */
class RecipeFactoryRenamedItemTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void turtleScuteResolvesToScute() {
        RecipeSpec spec = RecipeSpec.shapeless(Id.adapt("renamed-item"),
            List.of(new Ingredient.AnyOf(Set.of(Id.minecraft("turtle_scute")))),
            new ModItemRef(new ItemStack(Items.TURTLE_HELMET)));

        Recipe<?> recipe = RecipeFactory.build(spec);

        ShapelessRecipe shapeless = (ShapelessRecipe) recipe;
        assertTrue(shapeless.getIngredients().get(0).test(new ItemStack(Items.SCUTE)));
    }

    @Test
    void anItemNoVersionHasIsStillRejected() {
        RecipeSpec spec = RecipeSpec.shapeless(Id.adapt("missing-item"),
            List.of(new Ingredient.AnyOf(Set.of(Id.minecraft("armadillo_scute")))),
            new ModItemRef(new ItemStack(Items.TURTLE_HELMET)));

        assertThrows(IllegalArgumentException.class, () -> RecipeFactory.build(spec));
    }
}
