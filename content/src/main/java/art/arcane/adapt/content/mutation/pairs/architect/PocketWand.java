package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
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
import art.arcane.adapt.platform.entity.InventoryRef;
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
    if (missing <= 0 || !stored(player.enderChest(), hand)) {
      return Outcome.MISSED;
    }
    ItemRef template = hand.copyWithAmount(1);
    int wanted = missing;
    HandTopUp.later(player, template, (int room) -> pull(player.enderChest(), template, Math.min(wanted, room)));
    cue(player.location(), FxCue.of(ArchitectDeclarations.Cues.RIFT_SEAM), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.4F, 1.4F));
    return Outcome.INSTANT;
  }

  private static boolean stored(InventoryRef chest, ItemRef like) {
    for (int slot = 0; slot < chest.size(); slot++) {
      ItemRef stored = chest.item(slot);
      if (stored != null && !stored.isEmpty() && stored.isSimilar(like)) {
        return true;
      }
    }
    return false;
  }

  /** Takes up to {@code most} items like {@code like} out of the chest; how many it took. */
  private static int pull(InventoryRef chest, ItemRef like, int most) {
    int taken = 0;
    for (int slot = 0; slot < chest.size() && taken < most; slot++) {
      ItemRef stored = chest.item(slot);
      if (stored == null || stored.isEmpty() || !stored.isSimilar(like)) {
        continue;
      }
      int take = Math.min(most - taken, stored.amount());
      stored.setAmount(stored.amount() - take);
      chest.setItem(slot, stored.amount() <= 0 ? null : stored);
      taken += take;
    }
    return taken;
  }

  @ConfigDescription("Builder's Wand tops up a short stack from your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks pulled from the ender chest per fill at levels 1, 2 and 3.", impact = "Higher values fill bigger faces from storage.")
    int[] blocksByLevel = {16, 32, 64};
  }
}
