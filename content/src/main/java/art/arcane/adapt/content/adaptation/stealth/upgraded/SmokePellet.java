package art.arcane.adapt.content.adaptation.stealth.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.content.item.ToolItems;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

/**
 * Phantom Decoy's Smoke Pellet: right-click while unseen to Shadow Step behind the creature you look at. Each step and
 * each decoy spends one pellet.
 */
public final class SmokePellet extends MutationTool<CustomItem.Plain> {
  private static final int MAX_STACK = 64;
  public static final CustomItem.Definition<CustomItem.Plain> ITEM =
      ToolItems.plain(Id.adapt("stealth/tool/smoke_pellet"), Id.minecraft("firework_star")).maxStackSize(MAX_STACK).build();
  static final int CRAFTED = 4;
  private static final Map<Id, CustomItem.Definition<?>> VARIANTS = new ConcurrentHashMap<>();

  private final PhantomDecoy owner;

  SmokePellet(PhantomDecoy owner) {
    super(ITEM, owner, 1);
    this.owner = owner;
  }

  @Override
  public List<RecipeSpec> recipes() {
    ItemRef result = create(CustomItem.Plain.INSTANCE);
    result.setAmount(CRAFTED);
    return List.of(RecipeSpec.shapeless(Id.adapt("stealth/tool/smoke_pellet"), List.of(Ingredient.of(Id.minecraft("gunpowder")), Ingredient.of(Id.minecraft("ink_sac"))), result).withRequiredLevel(1));
  }

  @Override
  public void use(ToolUse use) {
    if (use.rightClick() || use.entity() != null) {
      owner.shadowStep(use);
    }
  }


  /** Lets {@code item} stand in for a pellet: it is spent as one, reported as {@code kind}, and its right click Shadow Steps. */
  public static Subscription registerVariant(CustomItem.Definition<?> item, Id kind) {
    VARIANTS.put(kind, item);
    return () -> VARIANTS.remove(kind, item);
  }

  /** The variant kind of {@code stack}, or null when it is no registered variant. */
  static @Nullable Id variantOf(ItemRef stack) {
    for (Map.Entry<Id, CustomItem.Definition<?>> variant : VARIANTS.entrySet()) {
      if (variant.getValue().is(stack)) {
        return variant.getKey();
      }
    }
    return null;
  }

  /**
   * Takes one pellet or registered variant from the hands first, then the inventory; null when the player carries
   * none.
   */
  @Nullable Spent take(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    Spent spent = takeFrom(inventory.mainHand(), inventory::setMainHand);
    if (spent == null) {
      spent = takeFrom(inventory.offHand(), inventory::setOffHand);
    }
    for (int slot = 0; spent == null && slot < inventory.size(); slot++) {
      int index = slot;
      spent = takeFrom(inventory.item(slot), (ItemRef rest) -> inventory.setItem(index, rest));
    }
    return spent;
  }

  /** Gives back the pellet or variant {@link #take} spent on an action that did not happen. */
  void refund(PlayerRef player, Spent spent) {
    CustomItem.Definition<?> variant = spent.kind() == null ? null : VARIANTS.get(spent.kind());
    ItemRef stack = variant == null ? create(CustomItem.Plain.INSTANCE) : variant.create(1);
    List<ItemRef> left = player.inventory().addItem(stack);
    for (ItemRef rest : left) {
      player.world().dropItem(player.location().position(), rest);
    }
  }

  private @Nullable Spent takeFrom(ItemRef stack, Consumer<ItemRef> put) {
    if (stack == null || stack.amount() <= 0) {
      return null;
    }
    Spent spent = is(stack) ? new Spent(null) : null;
    if (spent == null) {
      Id kind = variantOf(stack);
      spent = kind == null ? null : new Spent(kind);
    }
    if (spent == null) {
      return null;
    }
    if (stack.amount() == 1) {
      put.accept(AdaptApi.platform().host().items().empty());
    } else {
      stack.setAmount(stack.amount() - 1);
      put.accept(stack);
    }
    return spent;
  }

  /** One spent pellet; {@code kind} is the variant, null for a plain pellet. */
  record Spent(@Nullable Id kind) {
  }

}
