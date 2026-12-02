package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Crafting leading Blocking, second ability: a damaged shield crafted with planks or iron comes out repaired. */
public final class PatchKit extends PairAbility<PatchKit.Config> {
  static final String RECIPE_PREFIX = "crafting-shield-patch-";
  private static final Id PLANKS = Id.minecraft("planks");
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final int MOST_PATCHES = 8;

  public PatchKit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_planks"));
    ItemRef shield = AdaptApi.platform().host().items().create(TunedShield.SHIELD, 1);
    for (int patches = 1; patches <= MOST_PATCHES; patches++) {
      registerRecipe(RecipeSpec.shapeless(Id.adapt(RECIPE_PREFIX + "planks-" + patches),
          with(new Ingredient.Tag(PLANKS), patches), shield));
      registerRecipe(RecipeSpec.shapeless(Id.adapt(RECIPE_PREFIX + "iron-" + patches),
          with(Ingredient.of(IRON), patches), shield));
    }
  }

  private static List<Ingredient> with(Ingredient patch, int patches) {
    List<Ingredient> ingredients = new ArrayList<>();
    ingredients.add(Ingredient.of(TunedShield.SHIELD));
    for (int count = 0; count < patches; count++) {
      ingredients.add(patch);
    }
    return ingredients;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().repairByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PrepareItemCraftEvent e) {
    if (!isPatch(e.recipeKey())) {
      return;
    }
    ItemRef repaired = getActiveLevel(e.player()) > 0 ? repaired(e.matrix(), getActiveLevel(e.player())) : null;
    e.setResult(repaired == null ? AdaptApi.platform().host().items().empty() : repaired);
  }

  /** The shield in {@code matrix} mended by each patch beside it, or null when there is no damaged shield. */
  @Nullable ItemRef repaired(List<ItemRef> matrix, int level) {
    ItemRef shield = null;
    int patches = 0;
    int iron = 0;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      if (BlockingShields.isShield(cell)) {
        if (shield != null) {
          return null;
        }
        shield = cell;
      } else {
        patches++;
        iron += IRON.equals(cell.type()) ? 1 : 0;
      }
    }
    if (shield == null || shield.damage() <= 0 || patches <= 0) {
      return null;
    }
    ItemRef repaired = shield.copyWithAmount(1);
    repaired.setDamage(Math.max(0, shield.damage() - (patches * byLevel(getConfig().repairByLevel, level))));
    ItemVariants.apply(repaired, iron * 2 >= patches ? ItemVariants.PATCH_IRON : ItemVariants.PATCH_PLANK);
    return repaired;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (isPatch(e.recipeKey()) && Refunds.takes(e)) {
      fire(e.player(), null, e.player().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    cue(use.player().location().add(0, 1, 0), new FxCue(CraftingPairCues.PATCH_KIT, FxArgs.builder()
            .vector("direction", use.player().location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC,
        use.player(), (FxEmitter fx) -> fx.sound(Sounds.BLOCK_ANVIL_USE, 0.4F, 1.5F));
    return Outcome.INSTANT;
  }

  private static boolean isPatch(@Nullable Id recipe) {
    return recipe != null && "adapt".equals(recipe.namespace()) && recipe.path().startsWith(RECIPE_PREFIX);
  }

  @ConfigDescription("A damaged shield crafted with planks or iron ingots beside it comes out repaired, with no anvil and no level cost.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability each plank or ingot restores at levels 1, 2 and 3.", impact = "Higher values repair more per item.")
    int[] repairByLevel = {25, 50, 100};
  }
}
