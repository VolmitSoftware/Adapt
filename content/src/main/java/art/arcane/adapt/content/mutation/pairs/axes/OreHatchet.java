package art.arcane.adapt.content.mutation.pairs.axes;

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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * Axes leading Pickaxe, second ability: a thrown axe that strikes ore splits it out of the wall into your inventory,
 * smelted as Autosmelt does, and from level 2 follows the vein a short way as Veinminer does.
 */
public final class OreHatchet extends PairAbility<OreHatchet.Config> {
  public OreHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    PlayerRef player = AxesKit.thrower(ball);
    BlockRef block = e.hitBlock();
    if (player == null || block == null || !ItemKinds.isOre(block.state()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, block.location(), Mutations.farmed(block), ball);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef ball = context(ProjectileRef.class);
    PlayerRef player = use.player();
    if (ball == null || use.at() == null) {
      return Outcome.MISSED;
    }
    BlockRef origin = use.at().world().blockAt(use.at());
    Id ore = origin.type();
    Id axe = ball.item().type();
    int left = byLevel(getConfig().blocksByLevel, use.level());
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(origin);
    seen.add(origin);
    int split = 0;
    while (!open.isEmpty() && split < left) {
      BlockRef block = open.poll();
      if (!block.type().equals(ore) || !canBlockBreak(player, block.location()) || !Quarrying.quarry(player, block, axe)) {
        continue;
      }
      split++;
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            BlockRef next = block.relative(x, y, z);
            if (next.type().equals(ore) && seen.add(next)) {
              open.add(next);
            }
          }
        }
      }
    }
    if (split == 0) {
      return Outcome.MISSED;
    }
    fx(origin.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .burst(Particles.CRIT, 8, 0.4D)
        .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 1.1F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A thrown axe that strikes ore splits it into your inventory, smelted, and follows the vein from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ore blocks split per throw at levels 1, 2 and 3.", impact = "Higher values follow veins further.")
    int[] blocksByLevel = {1, 3, 6};
  }
}
