package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Rift leading Blocking, second ability: when a shield breaks, the next shield in the ender chest moves to the off
 * hand. The swap waits one tick, because the game empties the broken shield's hand after the break event.
 */
public final class ShieldLocker extends PairAbility<ShieldLocker.Config> {
  public ShieldLocker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trapped_chest"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, 1, 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    PlayerRef player = e.player();
    if (!BlockingShields.isShield(e.item()) || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false), 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef off = inventory.offHand();
    if (off != null && !off.isEmpty() && !off.type().isAir()) {
      return Outcome.MISSED;
    }
    ItemRef shield = RiftEnderStash.takeOne(player, (ItemRef item) -> BlockingShields.isShield(item));
    if (shield == null) {
      return Outcome.MISSED;
    }
    inventory.setOffHand(shield);
    RiftFidelity.outOfTear(this, player, shield.copyWithAmount(1));
    RiftVoidMagnet.pullFx(this, player, 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A broken shield is replaced from your ender chest.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 40_000L, 20_000L};
    }
  }
}
