package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ExactIngredient;
import art.arcane.adapt.api.item.MaterialNames;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingRefusals;
import art.arcane.adapt.content.adaptation.crafting.CraftingThriftyHands;
import art.arcane.adapt.content.golem.item.GolemItemGuard;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.plinth.InfusionRecipe;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Golemancy, first ability: tier 1 runes craft at a crafting table from their four plinth items
 * around a blank rune, for fewer levels than the ritual and no ritual at all.
 */
public final class BenchRunes extends PairAbility<BenchRunes.Config> {
  static final String RECIPE_PREFIX = GolemItemGuard.RECIPE_PREFIX + "bench-rune-";
  private final Map<Id, Rune> runes = new LinkedHashMap<>();

  public BenchRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
    for (Map.Entry<String, InfusionRecipe> spec : InfusionRecipe.defaults().entrySet()) {
      Rune rune = rune(spec.getKey(), spec.getValue());
      if (rune != null) {
        runes.put(rune.recipe().key(), rune);
        GolemItems.recipeBook().set(rune.recipe().key(), List.of(rune.blank()));
        registerRecipe(rune.recipe(), () -> Text.key("adapt.mutated.signature.crafting.golemancy.first.condition"));
      }
    }
  }

  /** A crafting recipe for a tier 1 rune infusion, or null for any other infusion or one that does not resolve. */
  private static @Nullable Rune rune(String name, InfusionRecipe spec) {
    if (!spec.isEnabled() || !spec.getResult().startsWith(GolemItems.NAMESPACE + ":rune/") || !spec.getResult().endsWith("/1")
        || spec.getPedestals().size() != 4) {
      return null;
    }
    ExactIngredient blank = GolemItems.ingredient(Id.parse(spec.getCenter()));
    ItemRef result = GolemItems.resolve(Id.parse(spec.getResult()));
    if (blank == null || result == null || result.isEmpty()) {
      return null;
    }
    Map<Character, Ingredient> key = new LinkedHashMap<>();
    key.put('X', new Ingredient.Matching(blank.base(), GolemItems.blankRune(), blank.matches()));
    List<Id> pedestals = new ArrayList<>();
    char letter = 'A';
    for (String pedestal : spec.getPedestals()) {
      Id material = MaterialNames.exact(pedestal.trim());
      if (material == null) {
        return null;
      }
      pedestals.add(material);
      key.put(letter++, Ingredient.of(material));
    }
    RecipeSpec recipe = RecipeSpec.shaped(Id.adapt(RECIPE_PREFIX + name.replace('_', '-')), List.of(" A ", "BXC", " D "), key, result);
    return new Rune(recipe, pedestals, spec.getEssenceLevels(), blank);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().levelShareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    Rune rune = e.recipeKey() == null ? null : runes.get(e.recipeKey());
    if (rune == null) {
      return;
    }
    PlayerRef player = e.player();
    if (!blankIn(e.matrix(), rune)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    if (!Refunds.takes(e) || Refunds.batch(e)) {
      e.setCancelled(true);
      CraftingRefusals.refuse(this, player, CraftingRefusals.ONE_AT_A_TIME);
      return;
    }
    int cost = cost(rune, level);
    if (player.level() < cost) {
      e.setCancelled(true);
      CraftingRefusals.refuse(this, player, Text.key(CraftingRefusals.LEVELS).withMarkup("levels", String.valueOf(cost)));
      return;
    }
    if (!fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    Rune rune = e == null ? null : runes.get(e.recipeKey());
    PlayerRef player = use.player();
    if (rune == null) {
      return Outcome.MISSED;
    }
    int cost = cost(rune, use.level());
    if (player.level() < cost) {
      return Outcome.MISSED;
    }
    player.giveExpLevels(-cost);
    SkillCrafting.onCraftFailure(e, () -> player.giveExpLevels(cost));
    if (use.level() >= 3 && Parents.learned(player, CraftingThriftyHands.ID)
        && ThreadLocalRandom.current().nextDouble() < getConfig().thriftChance) {
      Id part = rune.pedestals().get(ThreadLocalRandom.current().nextInt(rune.pedestals().size()));
      SkillCrafting.afterCraft(e, receipt -> {
        if (receipt.claim(part)) {
          Refunds.give(player, part, 1);
        }
      });
    }
    return Outcome.INSTANT;
  }

  private int cost(Rune rune, int level) {
    return (int) Math.ceil(rune.levels() * byLevel(getConfig().levelShareByLevel, level));
  }

  private static boolean blankIn(List<ItemRef> matrix, Rune rune) {
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty() && rune.blank().matches().test(cell)) {
        return true;
      }
    }
    return false;
  }

  private record Rune(RecipeSpec recipe, List<Id> pedestals, int levels, ExactIngredient blank) {
  }

  @ConfigDescription("Tier 1 runes craft at a table from their plinth items around a blank rune, for part of the ritual's levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the ritual's levels a bench rune costs at levels 1, 2 and 3.", impact = "Lower values make bench runes cheaper.")
    double[] levelShareByLevel = {0.75D, 0.6D, 0.5D};
    @ConfigDoc(value = "Chance at level 3 that Thrifty Hands hands back one of the four plinth items.", impact = "Higher values return items more often.")
    double thriftChance = 0.25D;
  }
}
