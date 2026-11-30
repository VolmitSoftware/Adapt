package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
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
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Architect leading Axes, first ability: a Builder's Wand fill of planks or stripped logs that is short of blocks cuts
 * the matching logs you carry, four planks each, or strips them from level 2, as the fill is laid.
 */
public final class SawyersFill extends PairAbility<SawyersFill.Config> {
  public SawyersFill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_planks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().logsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || e.against() == null || getActiveLevel(player) <= 0 || !WandFace.armed(player)
        || !e.against().type().equals(e.block().type()) || log(e.block().type(), getActiveLevel(player)) == null) {
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockPlaceEvent e = context(BlockPlaceEvent.class);
    Id wood = e == null ? null : e.block().type();
    Id log = wood == null ? null : log(wood, use.level());
    if (log == null) {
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
    List<BlockRef> face = WandFace.around(e.against(), side, reach, (reach * 2 + 1) * (reach * 2 + 1), WandFace.sameType(wood));
    ItemRef hand = e.itemInHand();
    int missing = Math.min(face.size(), hand.maxStackSize()) - hand.amount();
    if (missing <= 0) {
      return Outcome.MISSED;
    }
    int yield = wood.path().endsWith("_planks") ? 4 : 1;
    int logs = Math.min(byLevel(getConfig().logsByLevel, use.level()), (missing + yield - 1) / yield);
    int cut = 0;
    while (cut < logs && player.inventory().contains(log, 1)) {
      player.inventory().removeItem(log, 1);
      cut++;
    }
    if (cut == 0) {
      return Outcome.MISSED;
    }
    int made = cut * yield;
    int fits = Math.min(made, hand.maxStackSize() - hand.amount());
    hand.setAmount(hand.amount() + fits);
    ItemRef held = player.inventory().mainHand();
    if (held != hand && held != null && held.isSimilar(hand)) {
      held.setAmount(held.amount() + fits);
      player.inventory().setMainHand(held);
    }
    if (made > fits) {
      Erasing.give(player, AdaptApi.platform().host().items().create(wood, made - fits), e.block());
    }
    fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ITEM_AXE_STRIP, 0.6F, 1.1F);
    return Outcome.INSTANT;
  }

  /** The log that makes {@code wood}: planks at every level, stripped logs from level 2; null for anything else. */
  static @Nullable Id log(Id wood, int level) {
    if (!wood.isMinecraft()) {
      return null;
    }
    String path = wood.path();
    String log = null;
    if (path.endsWith("_planks")) {
      String stem = path.substring(0, path.length() - "_planks".length());
      log = stem.equals("crimson") || stem.equals("warped") ? stem + "_stem" : stem + "_log";
    } else if (level >= 2 && path.startsWith("stripped_") && (path.endsWith("_log") || path.endsWith("_stem"))) {
      log = path.substring("stripped_".length());
    }
    return log == null || !AdaptApi.platform().host().items().isItem(Id.minecraft(log)) ? null : Id.minecraft(log);
  }

  @ConfigDescription("A short Builder's Wand fill of planks or stripped logs cuts the logs you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most logs cut per fill at levels 1, 2 and 3.", impact = "Higher values fill bigger wooden faces.")
    int[] logsByLevel = {16, 32, 64};
  }
}
