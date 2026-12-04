package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.crafting.Compaction;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftItemMoves;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Rift leading Crafting, first ability: while Void Magnet is armed, a pass on the cooldown compacts every Compactor
 * material holding at least the threshold in the ender chest into blocks there. Blocks that no longer fit go to the
 * inventory, then to the ground.
 */
public final class VoidCompactor extends PairAbility<VoidCompactor.Config> {
  public VoidCompactor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    requires(RiftVoidMagnet.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().threshold, 1);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pass(player));
      }
    }
  }

  private void pass(PlayerRef player) {
    if (player.isOnline() && getActiveLevel(player) > 0 && RiftEnderStash.armedMagnet(player) != null) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    InventoryRef chest = player.enderChest();
    int threshold = Math.max(1, getConfig().threshold);
    int made = 0;
    for (Compaction.CompactEntry entry : Compaction.ENTRIES) {
      ItemRef unit = items().create(entry.unit(), 1);
      int available = plain(chest, unit);
      if (available < threshold) {
        continue;
      }
      int blocks = available / entry.unitsPerBlock();
      if (blocks <= 0) {
        continue;
      }
      remove(chest, unit, blocks * entry.unitsPerBlock());
      List<ItemRef> rest = RiftItemMoves.put(chest, List.of(items().create(entry.block(), blocks)));
      for (ItemRef spill : RiftItemMoves.put(player.inventory(), rest)) {
        player.world().dropItemNaturally(player.location().position(), spill);
      }
      made += blocks;
    }
    if (made <= 0) {
      return Outcome.MISSED;
    }
    RiftVoidMagnet.pullFx(this, player, made);
    RiftFidelity.tear(this, RiftFidelity.hand(player), player);
    return Outcome.INSTANT;
  }

  private static int plain(InventoryRef chest, ItemRef unit) {
    int total = 0;
    for (int slot = 0; slot < chest.size(); slot++) {
      ItemRef stack = chest.item(slot);
      if (stack != null && !stack.isEmpty() && stack.isSimilar(unit)) {
        total += stack.amount();
      }
    }
    return total;
  }

  private static void remove(InventoryRef chest, ItemRef unit, int amount) {
    int remaining = amount;
    for (int slot = 0; slot < chest.size() && remaining > 0; slot++) {
      ItemRef stack = chest.item(slot);
      if (stack == null || stack.isEmpty() || !stack.isSimilar(unit)) {
        continue;
      }
      int taken = Math.min(remaining, stack.amount());
      remaining -= taken;
      if (taken >= stack.amount()) {
        chest.clear(slot);
      } else {
        chest.setItem(slot, stack.copyWithAmount(stack.amount() - taken));
      }
    }
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  @ConfigDescription("While Void Magnet is armed, full stacks of ingots, gems and raw ores in your ender chest become blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Units of one material the ender chest must hold before a pass compacts it.", impact = "Lower values compact smaller piles; 64 matches the Compactor.")
    int threshold = 64;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 30_000L, 10_000L};
    }
  }
}
