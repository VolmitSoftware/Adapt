package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationShaft;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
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

import java.util.ArrayList;
import java.util.List;

/** Rift leading Excavation, second ability: a Rift Blink aimed down into soft ground digs a shaft and drops you in it. */
public final class BlinkBurrow extends PairAbility<BlinkBurrow.Config> {
  private static final Id CUE = Id.adapt("rift/blink_burrow");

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
    if (BreakWavePort.current().available() && wave(player, plan, hand)) {
      if (!RiftMoves.predicted(e)) {
        // The shaft is one block wide, so a body off its middle would stay standing on the edge.
        land(e, new Loc(e.to().world(), ground.x() + 0.5D, e.to().y(), ground.z() + 0.5D), player);
      }
      RiftFidelity.tear(this, ground.location().add(0.5D, 1D, 0.5D), player);
      return Outcome.INSTANT;
    }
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
    land(e, new Loc(e.to().world(), bottom.x() + 0.5D, bottom.y(), bottom.z() + 0.5D), player);
    cue(ground.location().add(0.5D, 1D, 0.5D), FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.chord(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.8F, 0.6F, Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 1.2F);
          RiftCues.dirtRig(this, ground.location().add(0.5D, 1D, 0.5D), player, 0.3D, 1.2D);
        });
    return Outcome.INSTANT;
  }

  private void land(PlayerTeleportEvent e, Loc feet, PlayerRef player) {
    if (RiftBlinkPath.isSafeDestination(feet, player.height())) {
      RiftBlinkShifts.redirect(this, e, feet);
    }
  }

  /**
   * Where breaking can be staged: the shaft opens top down one block a tick from under the landing, so the player
   * drops through it as it clears instead of being moved to its bottom.
   */
  private boolean wave(PlayerRef player, List<BlockRef> plan, ItemRef hand) {
    List<BlockRef> allowed = new ArrayList<>(plan.size());
    for (BlockRef block : plan) {
      if (!ProtectionProbes.attemptBlockBreakProbe(player, block)) {
        break;
      }
      allowed.add(block);
    }
    if (allowed.isEmpty()) {
      return false;
    }
    Runnable settle = () -> AdaptApi.scheduler().runEntity(player, () -> player.setFallDistance(0F));
    BreakWaveSpec spec = new BreakWaveSpec(1, 0, (BlockRef block) -> {
      block.breakNaturally(hand);
      player.setFallDistance(0F);
    }, () -> {
      settle.run();
      AdaptApi.scheduler().runEntity(player, () -> player.setFallDistance(0F), 10L);
    });
    return BreakWavePort.current().start(player, allowed, spec);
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
      cooldownMillisByLevel = new long[]{15_000L, 10_000L, 6000L};
    }
  }
}
