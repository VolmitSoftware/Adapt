package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.crafting.CraftingIngredients;
import art.arcane.adapt.content.adaptation.rift.RiftConduit;
import art.arcane.adapt.content.adaptation.rift.RiftItemMoves;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.CrafterCraftEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Rift leading Crafting, second ability: crafters touching the far end of a Rift Conduit craft what the conduit
 * sends. A crafter learns its recipe the first time it crafts on its own; after you close the near container, the
 * crafters work through the delivered ingredients each second and the results come back to the near container.
 */
public final class ConduitCrafter extends PairAbility<ConduitCrafter.Config> {
  private static final DataKey<String> RECIPE = DataKey.adapt("rift_conduit_crafter_recipe", DataCodecs.STRING);
  private static final Id CRAFTER = Id.minecraft("crafter");
  private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private static final int AFTER_FLOW_TICKS = 5;
  private static final int ROUND_TICKS = 20;

  public ConduitCrafter(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("crafter"), Id.minecraft("dropper")));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().craftsPerSecondByLevel, level), 1);
    statLore(v, byLevel(getConfig().craftersByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CrafterCraftEvent e) {
    if (e.isCancelled()) {
      return;
    }
    RiftConduit conduit = conduit();
    DataHolder data = e.block().blockEntityData();
    if (conduit == null || data == null || !touchesLinkedContainer(conduit, e.block())) {
      return;
    }
    data.set(RECIPE, e.recipeKey().toString());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    RiftConduit conduit = conduit();
    BlockRef source = level <= 0 || conduit == null ? null : player.openContainerBlock().orElse(null);
    RiftConduit.LinkRef link = source == null ? null : conduit.readLink(source);
    if (link == null) {
      return;
    }
    Loc near = source.location();
    Loc far = link.location();
    AdaptApi.scheduler().runAt(far, () -> {
      List<Loc> crafters = crafters(far, byLevel(getConfig().craftersByLevel, level));
      if (!crafters.isEmpty()) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, far, false, new Job(near, far, crafters)));
      }
    }, AFTER_FLOW_TICKS);
  }

  @Override
  public Outcome run(BlockUse use) {
    Job job = context(Job.class);
    if (job == null) {
      return Outcome.MISSED;
    }
    int rate = Math.max(1, byLevel(getConfig().craftsPerSecondByLevel, use.level()));
    int rounds = Math.max(1, getConfig().maxRounds);
    AdaptApi.scheduler().runAt(job.far(), () -> round(use.player(), job, rate, rounds));
    return Outcome.INSTANT;
  }

  private void round(PlayerRef player, Job job, int rate, int roundsLeft) {
    InventoryRef storage = job.far().world().blockAt(job.far()).container();
    if (storage == null) {
      return;
    }
    List<ItemRef> made = new ArrayList<>();
    for (Loc crafter : job.crafters()) {
      RecipeView recipe = recipe(crafter.world().blockAt(crafter));
      if (recipe != null) {
        craft(storage, recipe, rate, made);
      }
    }
    if (made.isEmpty()) {
      return;
    }
    fx(job.far().add(0.5D, 1D, 0.5D), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
        .particle(Particles.REVERSE_PORTAL, 6, 0D, 0.3D, 0D, 0.2D, 0.03D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.2F);
    AdaptApi.scheduler().runAt(job.near(), () -> {
      InventoryRef home = job.near().world().blockAt(job.near()).container();
      List<ItemRef> leftovers = home == null ? made : RiftItemMoves.put(home, made);
      if (!leftovers.isEmpty()) {
        AdaptApi.scheduler().runAt(job.far(), () -> RiftItemMoves.drop(job.far().add(0.5D, 1D, 0.5D), RiftItemMoves.put(storage, leftovers)));
      }
    });
    if (roundsLeft > 1) {
      AdaptApi.scheduler().runAt(job.far(), () -> round(player, job, rate, roundsLeft - 1), ROUND_TICKS);
    }
  }

  private static void craft(InventoryRef storage, RecipeView recipe, int rate, List<ItemRef> made) {
    List<RecipeChoice> choices = CraftingIngredients.perCraftChoices(recipe);
    ItemRef[] slots = new ItemRef[storage.size()];
    for (int slot = 0; slot < slots.length; slot++) {
      slots[slot] = storage.item(slot);
    }
    CraftingIngredients.BatchPlan plan = CraftingIngredients.plan(choices, slots, rate, 0);
    if (plan.crafts() <= 0) {
      return;
    }
    for (int slot = 0; slot < slots.length; slot++) {
      int cost = plan.costs()[slot];
      if (cost <= 0) {
        continue;
      }
      ItemRef stack = storage.item(slot);
      ItemRef remainder = CraftingIngredients.remainder(stack.type(), cost);
      if (cost >= stack.amount()) {
        storage.clear(slot);
      } else {
        stack.setAmount(stack.amount() - cost);
        storage.setItem(slot, stack);
      }
      if (remainder != null) {
        made.add(remainder);
      }
    }
    ItemRef result = recipe.result();
    int total = result.amount() * plan.crafts();
    int stackSize = Math.max(1, result.maxStackSize());
    while (total > 0) {
      int part = Math.min(total, stackSize);
      made.add(result.copyWithAmount(part));
      total -= part;
    }
  }

  private static List<Loc> crafters(Loc container, int limit) {
    BlockRef block = container.world().blockAt(container);
    List<Loc> found = new ArrayList<>();
    for (BlockFace face : FACES) {
      BlockRef next = block.relative(face);
      if (found.size() < limit && CRAFTER.equals(next.type()) && recipe(next) != null) {
        found.add(next.location());
      }
    }
    return found;
  }

  private static @Nullable RecipeView recipe(BlockRef crafter) {
    DataHolder data = crafter.blockEntityData();
    Id key = data == null ? null : Id.tryParse(data.get(RECIPE));
    return key == null ? null : AdaptApi.platform().recipes().recipe(key).orElse(null);
  }

  private static boolean touchesLinkedContainer(RiftConduit conduit, BlockRef crafter) {
    for (BlockFace face : FACES) {
      BlockRef next = crafter.relative(face);
      if (next.container() != null && conduit.readLink(next) != null) {
        return true;
      }
    }
    return false;
  }

  private static @Nullable RiftConduit conduit() {
    RiftConduit conduit = PairAbility.owned(RiftConduit.ID, RiftConduit.class);
    return conduit != null && conduit.isEnabled() ? conduit : null;
  }

  private record Job(Loc near, Loc far, List<Loc> crafters) {
  }

  @ConfigDescription("Crafters at the far end of a Rift Conduit craft what it sends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crafts each linked crafter makes per second at levels 1, 2 and 3.", impact = "Higher values work through deliveries faster.")
    int[] craftsPerSecondByLevel = {1, 2, 3};
    @ConfigDoc(value = "Crafters touching the far container that work at levels 1, 2 and 3.", impact = "Higher values let more recipes run at once.")
    int[] craftersByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most one-second rounds of crafting after one delivery.", impact = "Higher values let a large delivery be crafted in full.")
    int maxRounds = 64;
  }
}
