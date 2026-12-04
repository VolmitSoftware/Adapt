package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Crafting leading Seaborne, first ability: a trident recipe, and tridents you craft can roll Masterwork. */
public final class TridentPattern extends PairAbility<TridentPattern.Config> {
  static final Id RECIPE = Id.adapt("crafting-trident");
  private static final Id TRIDENT = Id.minecraft("trident");

  public TridentPattern(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_crystals"));
    requires(CraftingMasterwork.ID);
    registerRecipe(RecipeSpec.shaped(RECIPE, List.of("CCC", "HSH", " N "), Map.of(
        'C', Ingredient.of(Id.minecraft("prismarine_crystals")),
        'H', Ingredient.of(Id.minecraft("prismarine_shard")),
        'S', Ingredient.of(Id.minecraft("stick")),
        'N', Ingredient.of(Id.minecraft("nautilus_shell"))), AdaptApi.platform().host().items().create(TRIDENT, 1)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceScaleByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (RECIPE.equals(e.recipeKey()) && Refunds.takes(e) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ItemRef trident = e.currentItem();
    ItemRef rolled = Forging.roll(use.player(), trident, byLevel(getConfig().chanceScaleByLevel, use.level()),
        ThreadLocalRandom.current()::nextDouble);
    if (rolled == trident) {
      return Outcome.MISSED;
    }
    e.setCurrentItem(rolled);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Prismarine, a stick and a nautilus shell craft a trident, which can roll Masterwork.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Masterwork chance a crafted trident rolls at levels 1, 2 and 3.", impact = "Higher values give tridents Masterwork more often; 1 is the normal chance.")
    double[] chanceScaleByLevel = {0.5D, 0.75D, 1D};
  }
}
