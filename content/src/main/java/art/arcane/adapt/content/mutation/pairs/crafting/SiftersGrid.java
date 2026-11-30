package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Crafting leading Excavation, first ability: gravel, sand and mud sift through string, and some sifts turn up treasure. */
public final class SiftersGrid extends PairAbility<SiftersGrid.Config> {
  static final Id FLINT_SIEVE = Id.adapt("crafting-sieve-flint");
  static final Id CLAY_SIEVE = Id.adapt("crafting-sieve-clay");
  static final Id MUD_SIEVE = Id.adapt("crafting-sieve-mud");
  private static final Set<Id> SIEVES = Set.of(FLINT_SIEVE, CLAY_SIEVE, MUD_SIEVE);
  private static final Set<Id> SIFTED = Set.of(Id.minecraft("flint"), Id.minecraft("clay_ball"), Id.minecraft("packed_mud"));
  private final ExcavationLoot loot = new ExcavationLoot();
  private final Map<UUID, Integer> sifted = playerState();

  public SiftersGrid(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
    sieve(FLINT_SIEVE, "gravel", "flint");
    sieve(CLAY_SIEVE, "sand", "clay_ball");
    sieve(MUD_SIEVE, "mud", "packed_mud");
  }

  private void sieve(Id key, String input, String output) {
    registerRecipe(RecipeSpec.shapeless(key, List.of(Ingredient.of(Id.minecraft(input)), Ingredient.of(Id.minecraft("string"))),
        AdaptApi.platform().host().items().create(Id.minecraft(output), 1)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().siftsPerRollByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemCraftedEvent e) {
    PlayerRef player = e.player();
    if (!isSieve(e.recipeKey(), e.crafted().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  /** Paper reports no recipe id, so a sifted output type stands in for it there. */
  private static boolean isSieve(@Nullable Id recipe, Id output) {
    return recipe != null ? SIEVES.contains(recipe) : SIFTED.contains(output);
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemCraftedEvent e = context(ItemCraftedEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int every = Math.max(1, byLevel(getConfig().siftsPerRollByLevel, use.level()));
    int total = sifted.getOrDefault(player.uuid(), 0) + Math.max(1, e.crafted().amount());
    int rolls = total / every;
    sifted.put(player.uuid(), total % every);
    int found = 0;
    for (int roll = 0; roll < rolls; roll++) {
      ExcavationLoot.Roll find = loot.roll(getConfig().lootTable, ThreadLocalRandom.current());
      if (find != null) {
        ExcavationFinds.unearthTreasure(this, player, player.location().add(0, 1, 0), find);
        found++;
      }
    }
    return found > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Gravel, sand or mud crafted with string sieves into flint, clay or packed mud, with a treasure roll every so many sifts.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sifted items between treasure rolls at levels 1, 2 and 3.", impact = "Lower values roll treasure more often.")
    int[] siftsPerRollByLevel = {16, 12, 8};
    @ConfigDoc(value = "Weighted treasure entries formatted as MATERIAL:weight:min:max.", impact = "Adding entries or raising weights changes what sifting turns up.")
    List<String> lootTable = new ArrayList<>(ExcavationFinds.TREASURE_TABLE);
  }
}
