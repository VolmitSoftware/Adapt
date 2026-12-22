package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Pickaxes leading Taming, second ability: mining drops that do not fit your inventory are carried to a tamed pet of
 * yours that stays put, a sitting pet or a riderless mount, and kept beside it, safe from despawning, for you alone to
 * pick up. Plain stone and other junk falls as usual, and the stacks held beside each pet are capped.
 */
public final class PackAnimal extends PairAbility<PackAnimal.Config> {
  private static final Set<Id> MOUNTS = Set.of(Id.minecraft("llama"), Id.minecraft("trader_llama"),
      Id.minecraft("horse"), Id.minecraft("donkey"), Id.minecraft("mule"));
  private static final Set<Id> JUNK = Set.of(Id.minecraft("stone"), Id.minecraft("cobblestone"),
      Id.minecraft("deepslate"), Id.minecraft("cobbled_deepslate"), Id.minecraft("tuff"), Id.minecraft("granite"),
      Id.minecraft("diorite"), Id.minecraft("andesite"), Id.minecraft("calcite"), Id.minecraft("netherrack"),
      Id.minecraft("dirt"), Id.minecraft("gravel"));
  private static final double MERGE_REACH = 1.5D;
  private static final double HOLD_REACH = 3D;

  public PackAnimal(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || e.items().isEmpty() || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    EntityRef pet = pet(player, byLevel(getConfig().radiusByLevel, level));
    if (pet != null) {
      fire(player, pet, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    EntityRef pet = use.target();
    if (e == null || pet == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc side = pet.location().add(0, 0.5D, 0);
    List<ItemEntityRef> stacks = held(player, side);
    int carried = 0;
    Iterator<ItemEntityRef> items = e.items().iterator();
    while (items.hasNext()) {
      ItemEntityRef item = items.next();
      ItemRef stack = item.item();
      if (JUNK.contains(stack.type()) || player.inventory().remainingAfterAdd(stack) < stack.amount()) {
        continue;
      }
      int left = topUp(stacks, side, stack);
      if (left > 0 && stacks.size() >= getConfig().maxHeldStacks) {
        if (left < stack.amount()) {
          item.setItem(stack.copyWithAmount(left));
          carried++;
        }
        continue;
      }
      items.remove();
      if (FlyInPort.current().available()) {
        FlyInPort.current().fly(stack.copy(), item.location(), pet, FlyInSpec.SINGLE);
      }
      item.remove();
      carried++;
      if (left <= 0) {
        continue;
      }
      ItemEntityRef moved = side.world().dropItem(side.position(), stack.copyWithAmount(left), (ItemEntityRef prepared) -> {
        prepared.setOwner(player.uuid());
        prepared.setUnlimitedLifetime(true);
        prepared.setCanMobPickup(false);
      });
      if (moved != null) {
        stacks.add(moved);
      }
    }
    if (carried == 0) {
      return Outcome.MISSED;
    }
    cue(side, new FxCue(PickaxesDeclarations.CUE_LLAMA_PACK, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.HAPPY_VILLAGER, 4, 0, 0.3D, 0, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  /**
   * The stacks already held for the player beside this pet, read from the world so a relog or a fresh session cannot
   * reset the cap: owner-locked items mobs cannot take, the marks this ability sets on what it drops.
   */
  private static List<ItemEntityRef> held(PlayerRef player, Loc side) {
    List<ItemEntityRef> stacks = new ArrayList<>();
    for (EntityRef entity : side.world().nearbyEntities(side.position(), HOLD_REACH, HOLD_REACH, HOLD_REACH)) {
      if (entity instanceof ItemEntityRef item && item.isValid() && player.uuid().equals(item.owner()) && !item.canMobPickup()) {
        stacks.add(item);
      }
    }
    return stacks;
  }

  /** Adds {@code stack} to the held stacks of the same item beside the pet that have room; returns what is left. */
  private static int topUp(List<ItemEntityRef> stacks, Loc side, ItemRef stack) {
    int left = stack.amount();
    for (ItemEntityRef kept : stacks) {
      if (left <= 0) {
        break;
      }
      ItemRef keptStack = kept.item();
      int room = keptStack.maxStackSize() - keptStack.amount();
      if (room <= 0 || !keptStack.isSimilar(stack) || !kept.location().world().equals(side.world())
          || kept.location().distance(side) > MERGE_REACH) {
        continue;
      }
      int moved = Math.min(room, left);
      kept.setItem(keptStack.copyWithAmount(keptStack.amount() + moved));
      left -= moved;
    }
    return left;
  }

  /** The nearest pet the player tamed that stays put: sitting, or a mount nobody rides. */
  private static @Nullable EntityRef pet(PlayerRef player, double radius) {
    EntityRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (!entity.isValid() || !player.uuid().equals(entity.tameOwner())) {
        continue;
      }
      boolean parked = AdaptApi.platform().host().animals().isSitting(entity)
          || (MOUNTS.contains(entity.type()) && entity.passengers().isEmpty());
      double distance = entity.location().distance(player.location());
      if (parked && distance < best) {
        nearest = entity;
        best = distance;
      }
    }
    return nearest;
  }

  @ConfigDescription("Mining drops that do not fit your inventory are carried to a pet of yours that stays put nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to your pet at levels 1, 2 and 3.", impact = "Higher values let the pet stay farther off.")
    int[] radiusByLevel = {12, 16, 20};
    @ConfigDoc(value = "Most stacks held beside one pet at once; past this, drops fall as usual.", impact = "Higher values let more drops wait, at the cost of more item entities.")
    int maxHeldStacks = 36;
  }
}
