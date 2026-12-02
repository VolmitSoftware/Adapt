package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectFlyIns;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/**
 * Architect leading Herbalism, third ability: with an empty hand or a non-tool, breaking leaves, grass, ferns, vines
 * and other plants drops them whole, as Silk-Touch Glass keeps glass.
 */
public final class HandPick extends PairAbility<HandPick.Config> {
  private static final Set<String> FIRST = Set.of("short_grass", "tall_grass", "grass", "dead_bush", "seagrass");
  private static final Set<String> SECOND = Set.of("fern", "large_fern", "vine", "glow_lichen", "hanging_roots",
      "twisting_vines", "weeping_vines", "cave_vines");
  private static final Set<String> THIRD = Set.of("moss_carpet", "pale_moss_carpet", "azalea", "flowering_azalea",
      "big_dripleaf", "small_dripleaf", "spore_blossom");

  public HandPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_leaves"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= 3 ? 3 : level, 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (!e.dropItems()) {
      return;
    }
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (player.gameMode() == GameMode.CREATIVE || (hand != null && Mutations.isTool(hand)) || getActiveLevel(player) <= 0
        || !picks(e.block().type(), getActiveLevel(player))) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent e = context(BlockBreakEvent.class);
    Id type = e == null ? null : e.block().type();
    if (type == null || !AdaptApi.platform().host().items().isItem(type)) {
      return Outcome.MISSED;
    }
    e.setDropItems(false);
    ItemRef plant = AdaptApi.platform().host().items().create(type, 1);
    if (ArchitectFlyIns.toPlayer(plant, e.block().center(), use.player())) {
      for (ItemRef overflow : use.player().inventory().addItem(plant)) {
        e.block().world().dropItemNaturally(e.block().center().position(), overflow);
      }
      return Outcome.INSTANT;
    }
    e.block().world().dropItemNaturally(e.block().center().position(), plant);
    return Outcome.INSTANT;
  }

  /** True when the plant is one the level picks whole: leaves and grass, then vines and ferns, then moss and azalea. */
  static boolean picks(Id type, int level) {
    String path = type.path();
    if (path.endsWith("_leaves") || FIRST.contains(path)) {
      return true;
    }
    return (level >= 2 && SECOND.contains(path)) || (level >= 3 && THIRD.contains(path));
  }

  @ConfigDescription("Plants broken by hand drop whole.")
  public static class Config extends PairAbility.Config {
  }
}
