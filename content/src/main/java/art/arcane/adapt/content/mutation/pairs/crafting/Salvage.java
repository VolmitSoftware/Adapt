package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Deconstruction's take apart, reused by the abilities that change how much it gives back. */
final class Salvage {
  static final Id SHEARS = Id.minecraft("shears");
  private static final double REACH = 6D;

  private Salvage() {
  }

  private static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove",
      "cherry", "pale_oak", "bamboo", "crimson", "warped");

  /** The bark of a wooden {@code material}: the log, stem or bamboo block of its planks, oak for a stick, else null. */
  static @Nullable Id barkBlock(Id material) {
    String path = material.path();
    if (path.equals("stick")) {
      return Id.minecraft("oak_log");
    }
    if (!path.endsWith("_planks")) {
      return null;
    }
    String wood = path.substring(0, path.length() - "_planks".length());
    return switch (wood) {
      case "bamboo" -> Id.minecraft("bamboo_block");
      case "crimson", "warped" -> Id.minecraft(wood + "_stem");
      default -> WOODS.contains(wood) ? Id.minecraft(wood + "_log") : null;
    };
  }

  /** Whether steel striking chips of {@code chip} throws sparks: metal, gem and stone, not wood. */
  static boolean sparks(@Nullable Id chip) {
    return chip != null && !chip.path().endsWith("_planks");
  }

  static @Nullable CraftingDeconstruction deconstruction() {
    CraftingDeconstruction deconstruction = PairAbility.owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    return deconstruction == null || !deconstruction.isEnabled() ? null : deconstruction;
  }

  /** What Deconstruction's rules allow for one dropped stack. */
  enum Check {
    /** Take it apart. */
    GO,
    /** Ask the player to repeat the click first, as Deconstruction's Confirmation preference does. */
    CONFIRM,
    /** Leave it whole. */
    REFUSED
  }

  /**
   * Deconstruction's own checks for taking {@code drop} apart: the player's Materials and Confirmation preferences,
   * then whether they may pick the stack up where it lies (region flags, claims, death-drop locks).
   */
  private static Check check(PlayerRef player, ItemEntityRef drop) {
    CraftingDeconstruction deconstruction = deconstruction();
    if (deconstruction == null) {
      return Check.REFUSED;
    }
    ItemRef item = drop.item();
    if (!allows(player, item) || !ProtectionProbes.attemptItemPickup(player, drop, 0)) {
      return Check.REFUSED;
    }
    return deconstruction.preferenceEnabled(player, CraftingDeconstruction.CONFIRM)
        && (item.hasDisplayName() || !item.enchantments().isEmpty()) ? Check.CONFIRM : Check.GO;
  }

  /**
   * Runs {@code salvage} when Deconstruction's checks allow it, after {@code confirmed} where the player asked to
   * confirm. True when the click was used, including a click that only asked for the confirmation, so Deconstruction
   * does not act on it as well.
   */
  static boolean attempt(PlayerRef player, ItemEntityRef drop, BooleanSupplier confirmed, BooleanSupplier salvage) {
    return switch (check(player, drop)) {
      case REFUSED -> false;
      case CONFIRM -> !confirmed.getAsBoolean() || salvage.getAsBoolean();
      case GO -> salvage.getAsBoolean();
    };
  }

  /** Whether the player's Deconstruction Materials preference lets {@code item} be taken apart. */
  static boolean allows(PlayerRef player, ItemRef item) {
    CraftingDeconstruction deconstruction = deconstruction();
    if (deconstruction == null) {
      return false;
    }
    Enum<?> materials = deconstruction.preference(player, CraftingDeconstruction.MATERIALS);
    return allows(materials.name(), item.type());
  }

  /** The Materials categories of Deconstruction, read by name since its preference type is private to it. */
  private static boolean allows(String category, Id type) {
    ItemOps items = AdaptApi.platform().host().items();
    return switch (category) {
      case "BLOCKS" -> items.isBlock(type);
      case "EQUIPMENT" -> items.maxDurability(type) > 0;
      case "FOOD" -> items.isEdible(type);
      case "MINERALS" -> type.isMinecraft() && (type.path().endsWith("_ingot") || type.path().startsWith("raw_")
          || Set.of("diamond", "emerald", "redstone", "lapis_lazuli", "coal", "quartz").contains(type.path()));
      default -> true;
    };
  }

  /** The dropped stack the player looks at within Deconstruction's reach, or null. */
  static @Nullable ItemEntityRef lookedAt(PlayerRef player) {
    Loc eye = player.eyeLocation();
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), REACH, 0D,
        (EntityRef entity) -> entity instanceof ItemEntityRef);
    return hit != null && hit.entity() instanceof ItemEntityRef item && item.isValid() ? item : null;
  }

  /**
   * The materials {@code source} breaks into, as Deconstruction picks them: the main ingredient of its recipe, scaled
   * so {@code share} 1 gives back all of it (Deconstruction itself gives half). Where an item has several recipes the
   * one returning the least is used, so a take apart never pays more than the cheapest way to craft it. A recipe that
   * takes the item itself, such as a repair or a crate packed around it, is no way to make it and is skipped, as is
   * any of Adapt's own ability recipes. Empty when it does not break down.
   */
  static List<ItemRef> materials(ItemRef source, double share) {
    if (deconstruction() == null || source == null || source.isEmpty() || GolemItems.isGolemItem(source)
        || (Armor.is(source) && source.damage() > 0)) {
      return List.of();
    }
    Id best = null;
    int bestFull = Integer.MAX_VALUE;
    ItemRef plain = lookup(source);
    for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(plain)) {
      Map<Id, Integer> counts = ingredients(recipe);
      if (!CraftingDeconstruction.reversible(recipe) || counts.containsKey(source.type()) || takes(recipe, plain)) {
        continue;
      }
      Map.Entry<Id, Integer> main = null;
      for (Map.Entry<Id, Integer> ingredient : counts.entrySet()) {
        if (main == null || ingredient.getValue() > main.getValue()) {
          main = ingredient;
        }
      }
      int full = main == null ? 0 : (main.getValue() * source.amount()) / Math.max(1, recipe.result().amount());
      if (full > 0 && full < bestFull) {
        best = main.getKey();
        bestFull = full;
      }
    }
    int amount = best == null ? 0 : (int) Math.floor(bestFull * Math.max(0D, Math.min(1D, share)));
    return amount <= 0 ? List.of() : stacks(best, amount);
  }

  /**
   * The materials a worn piece of gear breaks into: those of an undamaged copy at {@code share}, scaled by the
   * durability it has left, and at least 1 while the undamaged copy breaks down and any durability remains. Worn
   * gear always gives back less than whole gear, so this never pays more than repairing the piece would be worth.
   */
  static List<ItemRef> wornMaterials(ItemRef piece, double share) {
    int max = piece.maxDamage();
    if (max <= 0 || piece.damage() >= max) {
      return List.of();
    }
    List<ItemRef> whole = materials(AdaptApi.platform().host().items().create(piece.type(), 1), share);
    if (whole.isEmpty()) {
      return List.of();
    }
    int total = 0;
    for (ItemRef stack : whole) {
      total += stack.amount();
    }
    double left = (max - piece.damage()) / (double) max;
    return stacks(whole.getFirst().type(), Math.max(1, (int) Math.floor(total * left)));
  }

  private static ItemRef lookup(ItemRef source) {
    return Armor.is(source) ? AdaptApi.platform().host().items().create(source.type(), source.amount()) : source;
  }

  /** Whether any slot of {@code recipe} accepts {@code item}, such as a repair slot that takes any armor piece. */
  private static boolean takes(RecipeView recipe, ItemRef item) {
    Collection<RecipeChoice> choices = recipe.kind() == RecipeView.Kind.SHAPED ? recipe.shapedChoices().values()
        : recipe.choices();
    for (RecipeChoice choice : choices) {
      if (choice != null && choice.test(item)) {
        return true;
      }
    }
    return false;
  }

  /** Each ingredient type of a crafting recipe with how many cells it fills. */
  private static Map<Id, Integer> ingredients(RecipeView recipe) {
    Map<Id, Integer> counts = new HashMap<>();
    if (recipe.kind() == RecipeView.Kind.SHAPED) {
      for (String row : recipe.shape()) {
        for (char cell : row.toCharArray()) {
          RecipeChoice choice = recipe.shapedChoices().get(cell);
          if (choice != null && choice.representativeType() != null) {
            counts.merge(choice.representativeType(), 1, Integer::sum);
          }
        }
      }
    } else {
      for (RecipeChoice choice : recipe.choices()) {
        if (choice.representativeType() != null) {
          counts.merge(choice.representativeType(), 1, Integer::sum);
        }
      }
    }
    return counts;
  }

  /** {@code amount} of {@code type} split into full stacks. */
  static List<ItemRef> stacks(Id type, int amount) {
    int max = Math.max(1, AdaptApi.platform().host().items().maxStackSize(type));
    List<ItemRef> stacks = new ArrayList<>();
    int left = amount;
    while (left > 0) {
      int size = Math.min(max, left);
      stacks.add(AdaptApi.platform().host().items().create(type, size));
      left -= size;
    }
    return stacks;
  }

  /** Replaces the dropped stack with {@code materials}, the first in place and the rest dropped beside it. */
  static void replace(ItemEntityRef entity, List<ItemRef> materials) {
    if (materials.isEmpty()) {
      return;
    }
    Loc at = entity.location();
    entity.setItem(materials.getFirst());
    for (int index = 1; index < materials.size(); index++) {
      at.world().dropItem(at.position(), materials.get(index));
    }
  }

  /** Wears the held tool by {@code uses}, breaking it when it runs out. */
  static void wear(PlayerRef player, ItemRef held, int uses) {
    int max = held.maxDamage() > 0 ? held.maxDamage() : AdaptApi.platform().host().items().maxDurability(held.type());
    if (max <= 0) {
      return;
    }
    int damage = held.damage() + Math.max(0, uses);
    if (damage >= max) {
      player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    } else {
      ItemRef worn = held.copy();
      worn.setDamage(damage);
      player.inventory().setMainHand(worn);
    }
  }
}
