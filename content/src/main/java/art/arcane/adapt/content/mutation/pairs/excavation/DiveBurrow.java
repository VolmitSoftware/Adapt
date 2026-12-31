package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Excavation leading Kinetics, third ability: a dive from 8 or more blocks up into dirt, sand or gravel digs a shaft
 * where you land and takes the fall damage away. Any fall that high counts as the dive, Terminal Toggle's or not.
 */
public final class DiveBurrow extends PairAbility<DiveBurrow.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final double SAFE_FALL = 3D;

  public DiveBurrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gravel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || Math.max(player.fallDistance(), e.damage() + SAFE_FALL) < getConfig().minFallBlocks) {
      return;
    }
    BlockRef ground = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    if (ExcavationBlocks.isShovelable(ground.type())) {
      fire(player, null, ground.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef block = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    int depth = byLevel(getConfig().depthByLevel, use.level());
    int dug = 0;
    for (int i = 0; i < depth; i++) {
      BlockRef below = block.relative(BlockFace.DOWN);
      if (!ExcavationBlocks.isShovelable(block.type()) || Mutations.farmed(block) || below.type().equals(LAVA)
          || !canBlockBreak(player, block.location()) || !block.breakNaturally(player.inventory().mainHand())) {
        break;
      }
      dug++;
      block = below;
    }
    if (dug <= 0) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    player.setFallDistance(0F);
    if (!ExcavationFidelity.shock(player.location(), 2.5D, 0.4D, 6, player)) {
      TradeLooks.heave(this, player.location(), 0.4D, 1.6D, 0.3D, TradeLooks.ground(player.location()), 12,
          FxKind.AESTHETIC, player);
      fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.6F);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A long fall onto soft ground digs a shaft where you land and takes the fall damage away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the landing digs down at levels 1, 2 and 3.", impact = "Higher values sink you deeper.")
    int[] depthByLevel = {2, 3, 4};
    @ConfigDoc(value = "Least fall height in blocks that counts as a dive.", impact = "Lower values let shorter falls dig in.")
    double minFallBlocks = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{18_000L, 13_000L, 8000L};
    }
  }
}
