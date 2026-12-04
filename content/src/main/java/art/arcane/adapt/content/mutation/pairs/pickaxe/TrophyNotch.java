package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Pickaxes leading Swords, third ability: a natural head or skull broken with a pickaxe adds a kill to the Heirloom
 * Edge sword on your hotbar; the sword banks it with its next real kill.
 */
public final class TrophyNotch extends PairAbility<TrophyNotch.Config> {
  private static final int HOTBAR = 9;

  public TrophyNotch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
    requires(PickaxeSignals.TROPHY_POLISH);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().killsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.polished(e) || heirloomSlot(player) < 0) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int slot = heirloomSlot(player);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    ItemRef sword = player.inventory().item(slot);
    DataHolder data = sword.data();
    data.set(SwordsHeirloomEdge.KILLS_KEY, data.getOrDefault(SwordsHeirloomEdge.KILLS_KEY, 0)
        + byLevel(getConfig().killsByLevel, use.level()));
    player.inventory().setItem(slot, sword);
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_SLOT_HOP, FxArgs.EMPTY, FxPriority.TRAIL, FxKind.AESTHETIC,
        player, () -> fx(player.location().add(0, 1, 0), FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .particle(Particles.TOTEM, 4, 0, 0.3D, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  /** The hotbar slot of the first Heirloom Edge sword, or -1. */
  static int heirloomSlot(PlayerRef player) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && ItemKinds.isSword(item) && item.data().has(SwordsHeirloomEdge.FLAG_KEY)) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Natural heads and skulls broken with a pickaxe add kills to your Heirloom Edge sword.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Kills added per skull at levels 1, 2 and 3.", impact = "Higher values grow the heirloom faster.")
    int[] killsByLevel = {1, 1, 2};
  }
}
