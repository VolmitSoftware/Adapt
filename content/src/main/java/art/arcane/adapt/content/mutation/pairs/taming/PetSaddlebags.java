package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A small store of stacks kept on a pet in its entity data, for the abilities that let a pet carry things: the
 * platform exposes no pet chest, so the bag lives in the pet's own data and travels with it. Where layers are drawn the
 * bag is strapped on the pet and bulges with its fill.
 */
final class PetSaddlebags {
  private static final DataKey<byte[]> BAG = DataKey.adapt("taming_saddlebag", DataCodecs.BYTE_ARRAY);
  private static final DataKey<Integer> SLOTS = DataKey.adapt("taming_saddlebag_slots", DataCodecs.INT);

  private PetSaddlebags() {
  }

  /** The slots of the bag strapped to the pet, 0 when none is. */
  static int slots(EntityRef pet) {
    Integer slots = pet.data().get(SLOTS);
    return slots == null ? 0 : slots;
  }

  /** Straps a bag of {@code slots} to the pet, keeping what it already holds. */
  static void strap(EntityRef pet, int slots) {
    pet.data().set(SLOTS, slots);
    show(pet, contents(pet).size(), slots);
  }

  /** The bag layer, its value the fill in percent. */
  static void show(EntityRef pet, int used, int slots) {
    int fill = slots <= 0 ? 0 : Math.min(100, (used * 100) / slots);
    GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_SADDLEBAG).value(fill));
  }

  /** What the pet carries. */
  static List<ItemRef> contents(EntityRef pet) {
    byte[] bytes = pet.data().get(BAG);
    List<ItemRef> stacks = new ArrayList<>();
    if (bytes == null || bytes.length == 0) {
      return stacks;
    }
    for (ItemRef stack : AdaptApi.platform().host().items().deserializeItems(bytes)) {
      if (stack != null && !stack.isEmpty()) {
        stacks.add(stack);
      }
    }
    return stacks;
  }

  /** Puts {@code stack} into a bag of {@code slots}; returns what did not fit, or null when all of it did. */
  static @Nullable ItemRef add(EntityRef pet, ItemRef stack, int slots) {
    List<ItemRef> stacks = contents(pet);
    int left = stack.amount();
    for (ItemRef held : stacks) {
      if (left <= 0) {
        break;
      }
      if (held.isSimilar(stack) && held.amount() < held.maxStackSize()) {
        int moved = Math.min(left, held.maxStackSize() - held.amount());
        held.setAmount(held.amount() + moved);
        left -= moved;
      }
    }
    while (left > 0 && stacks.size() < slots) {
      int moved = Math.min(left, Math.max(1, stack.maxStackSize()));
      stacks.add(stack.copyWithAmount(moved));
      left -= moved;
    }
    write(pet, stacks);
    show(pet, stacks.size(), slots);
    return left <= 0 ? null : stack.copyWithAmount(left);
  }

  /** Takes everything out of the pet's bag. */
  static List<ItemRef> empty(EntityRef pet) {
    List<ItemRef> stacks = contents(pet);
    pet.data().remove(BAG);
    show(pet, 0, slots(pet));
    return stacks;
  }

  /**
   * Adds what a dying pet carries to its drops, with the backpack strapped on as its bag, and clears both so a second
   * handler finds nothing left.
   */
  static void spill(EntityDeathEvent e) {
    EntityRef pet = e.entity();
    if (e.platformCancelled()) {
      return;
    }
    int slots = slots(pet);
    e.drops().addAll(contents(pet));
    pet.data().remove(BAG);
    if (slots > 0) {
      pet.data().remove(SLOTS);
      e.drops().add(backpack(slots));
    }
  }

  /** An empty backpack for a bag of {@code slots}, what a pet hands back for the bag it wore. */
  static ItemRef backpack(int slots) {
    return BackpackItem.create(BackpackItem.Data.of(null, BackpackItem.Mode.SLOTS, BackpackItem.snapCapacity(slots), 0));
  }

  private static void write(EntityRef pet, List<ItemRef> stacks) {
    if (stacks.isEmpty()) {
      pet.data().remove(BAG);
    } else {
      pet.data().set(BAG, AdaptApi.platform().host().items().serializeItems(stacks));
    }
  }
}
