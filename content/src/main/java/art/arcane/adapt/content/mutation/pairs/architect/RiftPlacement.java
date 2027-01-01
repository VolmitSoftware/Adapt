package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectReach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Rift, third ability: with an ender pearl in the off hand, placing a block while you look at a face
 * beyond your reach puts it there through a small rift; each pearl lasts a number of blocks.
 */
public final class RiftPlacement extends PairAbility<RiftPlacement.Config> {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final Id PORTAL_FILL = Id.minecraft("block.end_portal_frame.fill");
  private final Map<UUID, Integer> charge = playerState();

  public RiftPlacement(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().reachByLevel, level), 1);
    statLore(v, byLevel(getConfig().blocksPerPearlByLevel, level), 2);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.startsAirItemUse() || (e.hand() != null && e.hand() != Hand.MAIN_HAND)
        || getActiveLevel(player) <= 0 || !PEARL.equals(player.inventory().offHand().type())
        || ArchitectBuilds.placedState(player.inventory().mainHand()) == null) {
      return;
    }
    fire(player, null, player.eyeLocation(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockHit hit = ArchitectReach.aimedHit(player, byLevel(getConfig().reachByLevel, use.level()));
    BlockRef spot = hit == null ? null : hit.block();
    if (spot == null || spot.center().distanceSquared(player.eyeLocation()) <= ArchitectReach.VANILLA_REACH * ArchitectReach.VANILLA_REACH
        || !ArchitectReach.placeHeld(this, player, spot)) {
      return Outcome.MISSED;
    }
    int used = charge.getOrDefault(player.uuid(), 0) + 1;
    if (used >= byLevel(getConfig().blocksPerPearlByLevel, use.level())) {
      used = 0;
      if (player.gameMode() != GameMode.CREATIVE) {
        ItemRef pearls = player.inventory().offHand();
        pearls.setAmount(pearls.amount() - 1);
        player.inventory().setOffHand(pearls);
      }
    }
    charge.put(player.uuid(), used);
    Vec3 face = face(hit, player.eyeLocation().direction());
    Vec3 plane = face.multiply(-0.49D);
    cue(spot.center(), new FxCue(ArchitectDeclarations.Cues.RIFT_PLACE, FxArgs.builder().vector("face", face).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> ArchitectPlain.square(fallback, Particles.PORTAL,
            plane, face, 0.57D)
        .sound(PORTAL_FILL, 0.4F, 1.3F));
    Vec3 beside = face.cross(Math.abs(face.y()) > 0.5D ? new Vec3(1D, 0D, 0D) : Vec3.UP).normalize().multiply(0.8D);
    ArchitectPlain.packCard(this, spot.center().add(plane.add(beside)).add(face.multiply(0.01D)), player, PackLook.RIFT_TEAR,
        SkillMaterial.RIFT_VIOLET, 0.5D, ArchitectPlain.cardFacing(face), 8);
    return Outcome.INSTANT;
  }

  /**
   * The face the new block was set against as a unit vector from the struck block toward the spot: the struck face, or
   * against the look's dominant axis when the trace gave none.
   */
  static Vec3 face(BlockHit hit, Vec3 look) {
    if (hit.face() != null && hit.face() != BlockFace.SELF) {
      return ArchitectPlain.unit(hit.face());
    }
    return ArchitectPlain.dominant(look, true);
  }

  @ConfigDescription("With a pearl in the off hand, blocks are placed far beyond your reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a rift placement reaches at levels 1, 2 and 3, in blocks.", impact = "Higher values build farther away.")
    int[] reachByLevel = {12, 16, 20};
    @ConfigDoc(value = "Blocks placed per ender pearl at levels 1, 2 and 3.", impact = "Higher values use fewer pearls.")
    int[] blocksPerPearlByLevel = {16, 32, 64};
  }
}
