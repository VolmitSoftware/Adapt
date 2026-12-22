package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Architect leading Rift, second ability: when Builder's Wand is short of the block you fill with, it tops up your hand
 * from the same stack in your ender chest, as Inflated Pocket Dimension does.
 */
public final class PocketWand extends PairAbility<PocketWand.Config> {
  public PocketWand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
    requires(ArchitectPlacement.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || e.against() == null || getActiveLevel(player) <= 0 || !WandFace.armed(player)
        || !e.against().type().equals(e.block().type())) {
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockPlaceEvent e = context(BlockPlaceEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockFace side = null;
    for (BlockFace face : BlockFace.values()) {
      if (e.against().relative(face).equals(e.block())) {
        side = face;
      }
    }
    if (side == null) {
      return Outcome.MISSED;
    }
    int reach = WandFace.reach(player);
    List<BlockRef> face = WandFace.around(e.against(), side, reach, (reach * 2 + 1) * (reach * 2 + 1),
        WandFace.sameType(e.against().type()));
    ItemRef hand = e.itemInHand();
    int missing = Math.min(byLevel(getConfig().blocksByLevel, use.level()), face.size() - hand.amount());
    missing = Math.min(missing, hand.maxStackSize() - hand.amount());
    if (missing <= 0 || !HandTopUp.stored(player.enderChest(), hand)) {
      return Outcome.MISSED;
    }
    ItemRef template = hand.copyWithAmount(1);
    int wanted = missing;
    HandTopUp.later(player, template, (int room) -> HandTopUp.pull(player.enderChest(), template, Math.min(wanted, room)));
    Vec3 point = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(player, new FxCue(ArchitectDeclarations.Cues.POCKET_TOPUP, FxArgs.builder().id("block", template.type()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.REVERSE_PORTAL, 4, point.x(), point.y(), point.z(), 0.08D, 0D)
        .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.35F, 1.4F));
    ArchitectPlain.packCard(this, player.location().add(point), player, PackLook.RIFT_TEAR, SkillMaterial.RIFT_VIOLET, 0.3D,
        ArchitectPlain.cardFacing(Vec3.fromRotation(player.location().yaw(), 0F).multiply(-1D)), 8);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Builder's Wand tops up a short stack from your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks pulled from the ender chest per fill at levels 1, 2 and 3.", impact = "Higher values fill bigger faces from storage.")
    int[] blocksByLevel = {32, 48, 64};
  }
}
