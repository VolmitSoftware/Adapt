package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationShaft;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/** Rift leading Excavation, second ability: a Rift Blink aimed down into soft ground digs a shaft and drops you in it. */
public final class BlinkBurrow extends PairAbility<BlinkBurrow.Config> {
  private final ExcavationShaft shaft = new ExcavationShaft(this, (PlayerRef player, BlockRef dug) -> { });

  public BlinkBurrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!RiftBlinkShifts.blinked(e) || player.eyeLocation().direction().y() > -getConfig().minDownwardAim
        || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef ground = e.to().world().blockAt(e.to()).relative(BlockFace.DOWN);
    if (!ExcavationBlocks.isShovelable(ground.type())) {
      return;
    }
    fire(player, null, ground.location(), Mutations.farmed(ground), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef ground = e.to().world().blockAt(e.to()).relative(BlockFace.DOWN);
    List<BlockRef> plan = shaft.plan(player, ground, Math.max(1, byLevel(getConfig().depthByLevel, use.level())),
        Math.max(0, getConfig().safeFloorMargin));
    ItemRef hand = player.inventory().mainHand();
    BlockRef bottom = null;
    for (BlockRef block : plan) {
      if (!ProtectionProbes.attemptBlockBreakProbe(player, block) || !block.breakNaturally(hand)) {
        break;
      }
      bottom = block;
    }
    if (bottom == null) {
      return Outcome.MISSED;
    }
    Loc floor = new Loc(e.to().world(), bottom.x() + 0.5D, bottom.y(), bottom.z() + 0.5D, e.to().yaw(), e.to().pitch());
    if (RiftBlinkPath.isSafeDestination(floor, player.height())) {
      RiftBlinkShifts.redirect(e, floor);
    }
    fx(ground.location().add(0.5D, 1D, 0.5D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .ring(Particles.CLOUD, 1.0D, 10, 0.1D)
        .chord(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.8F, 0.6F, Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 1.2F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Rift Blink aimed down into soft ground digs a Burrow shaft and drops you to its bottom.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the shaft digs down at levels 1, 2 and 3.", impact = "Higher values drop you deeper.")
    int[] depthByLevel = {3, 5, 7};
    @ConfigDoc(value = "How steeply down you must look for the blink to dig, as the downward part of your aim from 0 to 1.", impact = "Higher values need a steeper look down.")
    double minDownwardAim = 0.5D;
    @ConfigDoc(value = "Blocks above the bottom of the world the shaft always stops at.", impact = "Higher values keep shafts further from the world floor.")
    int safeFloorMargin = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
