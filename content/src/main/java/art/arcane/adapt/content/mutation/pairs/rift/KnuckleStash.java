package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.ListIterator;

/**
 * Rift leading Unarmed, third ability: with a Void Magnet learned, drops from mobs you kill with bare hands go straight
 * into your ender chest.
 */
public final class KnuckleStash extends PairAbility<KnuckleStash.Config> {
  private static final int MAX_SPRITES = 6;

  public KnuckleStash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"));
    requires(RiftVoidMagnet.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.killer();
    if (player == null || e.platformCancelled() || e.entity() instanceof PlayerRef || e.drops().isEmpty()
        || e.directDamager() == null || !player.uuid().equals(e.directDamager().uuid())
        || ItemKinds.isItem(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || RiftEnderStash.magnet(player) == null) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int budget = byLevel(getConfig().itemsByLevel, use.level());
    int moved = 0;
    int flown = 0;
    Loc corpse = e.entity().location().add(0D, e.entity().height() * 0.5D, 0D);
    Loc fist = RiftFidelity.hand(player);
    List<ItemRef> drops = e.drops();
    for (ListIterator<ItemRef> it = drops.listIterator(); it.hasNext() && moved < budget; ) {
      ItemRef drop = it.next();
      if (drop == null || drop.isEmpty() || drop.amount() <= 0) {
        continue;
      }
      int take = Math.min(drop.amount(), budget - moved);
      int left = 0;
      for (ItemRef rest : player.enderChest().addItem(drop.copyWithAmount(take))) {
        left += rest == null || rest.isEmpty() ? 0 : rest.amount();
      }
      int stored = take - left;
      if (stored <= 0) {
        break;
      }
      if (flown < MAX_SPRITES) {
        if (RiftFidelity.intoTear(this, drop.copyWithAmount(stored), corpse, fist, player)) {
          flown++;
        }
      }
      moved += stored;
      if (stored >= drop.amount()) {
        it.remove();
      } else {
        it.set(drop.copyWithAmount(drop.amount() - stored));
      }
    }
    if (moved <= 0) {
      return Outcome.MISSED;
    }
    if (flown == 0) {
      RiftVoidMagnet.pullFx(this, player, moved);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Bare hand kills send their drops into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most items one kill sends to the ender chest at levels 1, 2 and 3.", impact = "Higher values stash more of each kill; the rest drops as usual.")
    int[] itemsByLevel = {12, 24, 48};
  }
}
