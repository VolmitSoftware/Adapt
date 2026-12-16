package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.architect.ArchitectFlyIns;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Architect leading Excavation, first ability: placing your last dirt, sand, gravel, clay or mud refills your hand
 * from matching ground nearby, dug with the shovel on your hotbar, so a wall rises while a pit opens beside it.
 */
public final class GroundSourced extends PairAbility<GroundSourced.Config> {
  private static final Set<String> SOFT = Set.of("dirt", "coarse_dirt", "sand", "red_sand", "gravel", "clay", "mud");
  private static final int HOTBAR = 9;
  private final MinuteBudget budget = new MinuteBudget();

  public GroundSourced(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().blocksPerMinuteByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    ItemRef hand = e.itemInHand();
    PlayerRef player = e.player();
    if (hand == null || hand.amount() > 1 || !SOFT.contains(hand.type().path()) || getActiveLevel(player) <= 0) {
      return;
    }
    Id type = hand.type();
    Hand slot = e.hand();
    BlockRef placed = e.block();
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef now = player.inventory().hand(slot);
      if (now == null || now.isEmpty()) {
        fire(player, null, placed.center(), false, new Refill(type, slot, placed));
      }
    }, 1);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    budget.forget(e.player().uuid());
  }

  /** One refill: the soft block type to dig for, the hand it goes to, and the block just placed. */
  record Refill(Id type, Hand hand, BlockRef placed) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Refill refill = context(Refill.class);
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    int shovel = shovelSlot(inventory);
    if (refill == null || shovel < 0 || budget.left(player.uuid(), byLevel(getConfig().blocksPerMinuteByLevel, use.level())) <= 0) {
      return Outcome.MISSED;
    }
    BlockRef ground = nearestGround(player, refill, (int) byLevel(getConfig().reachByLevel, use.level()));
    if (ground == null || !ProtectionProbes.attemptBlockBreakProbe(player, ground) || !refill.type().equals(ground.type())) {
      return Outcome.MISSED;
    }
    ItemRef tool = inventory.item(shovel);
    if (tool.maxDamage() > 0) {
      if (tool.damage() + 1 >= tool.maxDamage()) {
        return Outcome.MISSED;
      }
      if (!tool.isUnbreakable()) {
        tool.setDamage(tool.damage() + 1);
        inventory.setItem(shovel, tool);
      }
    }
    ground.setType(Id.minecraft("air"), true);
    if (refill.type().equals(ground.type())) {
      return Outcome.MISSED;
    }
    ItemRef refilled = AdaptApi.platform().host().items().create(refill.type(), 1);
    ArchitectFlyIns.toPlayer(refilled, ground.center(), player);
    inventory.setHand(refill.hand(), refilled);
    budget.spend(player.uuid(), 1);
    cue(ground.center(), FxCue.of(ArchitectDeclarations.Cues.GROUND_PLUCK), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .burst(Particles.blockCrack(AdaptApi.platform().host().items().blockState(refill.type())), 8, 0.4D)
        .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.6F, 1.1F));
    return Outcome.INSTANT;
  }

  /** The nearest block of the type at or below your feet within reach that you may dig, or null. */
  private @Nullable BlockRef nearestGround(PlayerRef player, Refill refill, int reach) {
    WorldRef world = player.world();
    BlockRef feet = world.blockAt(player.location());
    BlockRef best = null;
    int bestDistance = Integer.MAX_VALUE;
    for (int dy = -reach; dy <= 0; dy++) {
      for (int dx = -reach; dx <= reach; dx++) {
        for (int dz = -reach; dz <= reach; dz++) {
          int distance = (dx * dx) + (dy * dy) + (dz * dz);
          if (distance >= bestDistance || distance > reach * reach) {
            continue;
          }
          BlockRef block = feet.relative(dx, dy, dz);
          if (refill.type().equals(block.type()) && !block.equals(refill.placed()) && !Mutations.farmed(block)
              && canBlockBreak(player, block.location())) {
            best = block;
            bestDistance = distance;
          }
        }
      }
    }
    return best;
  }

  private static int shovelSlot(PlayerInventoryRef inventory) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (ItemKinds.isShovel(inventory.item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Your last soft block is refilled from matching ground nearby, dug with your hotbar shovel.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you the ground is searched at levels 1, 2 and 3, in blocks.", impact = "Higher values dig farther away.")
    double[] reachByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Most blocks dug a minute at levels 1, 2 and 3.", impact = "Higher values build faster from the ground.")
    int[] blocksPerMinuteByLevel = {16, 32, 64};
  }
}
