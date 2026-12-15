package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.viewer.ViewerHost;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Hides worn and held items for the lifetime of Adapt's veil. The owner keeps their real inventory and hitbox. */
public final class VeiledEquipment {
  private static final EquipmentSlot[] BODY_SLOTS = {
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND
  };

  private final Supplier<StealthShadowDecoy> decoys;
  private final Map<UUID, Mask> masks = new ConcurrentHashMap<>();

  public VeiledEquipment(Supplier<StealthShadowDecoy> decoys) {
    this.decoys = decoys;
  }

  void conceal(PlayerRef owner, int ticks) {
    Mask active = masks.get(owner.uuid());
    if (active != null) {
      active.left = Math.max(active.left, ticks);
      return;
    }
    Mask mask = new Mask(owner, ticks);
    masks.put(owner.uuid(), mask);
    refresh(mask);
  }

  public void changed(PlayerRef owner) {
    Mask mask = masks.get(owner.uuid());
    if (mask != null) {
      // The equipment event fires before vanilla sends its changes. Refresh on the next tick.
      mask.nextSend = 0L;
    }
  }

  public void forget(PlayerRef owner) {
    masks.remove(owner.uuid());
  }

  private void refresh(Mask mask) {
    PlayerRef owner = mask.owner;
    if (masks.get(owner.uuid()) != mask) {
      return;
    }
    if (!owner.isOnline() || owner.isDead() || mask.left-- <= 0 || !owner.hasEffect(StealthFx.hide())) {
      restore(mask);
      return;
    }
    long now = System.currentTimeMillis();
    if (now >= mask.nextSend) {
      StealthShadowDecoy decoy = decoys.get();
      long interval = decoy == null ? 250L : decoy.getConfig().ownerEquipmentHideResendMillis;
      mask.maxViewers = decoy == null ? 64 : decoy.getConfig().maxPacketViewers;
      sendOwnerEquipment(owner, true, mask.maxViewers);
      mask.nextSend = now + Math.max(100L, interval);
    }
    if (!AdaptApi.scheduler().runEntity(owner, () -> refresh(mask), 1L, () -> masks.remove(owner.uuid(), mask))) {
      restore(mask);
    }
  }

  void restoreIfVisible(PlayerRef player) {
    Mask mask = masks.get(player.uuid());
    if (mask != null && !player.hasEffect(StealthFx.hide())) {
      restore(mask);
    }
  }

  private void restore(Mask mask) {
    if (masks.remove(mask.owner.uuid(), mask)) {
      sendOwnerEquipment(mask.owner, false, mask.maxViewers);
    }
  }

  public void close() {
    for (Mask mask : masks.values()) {
      AdaptApi.scheduler().runEntity(mask.owner, () -> restore(mask), () -> masks.remove(mask.owner.uuid(), mask));
    }
  }

  private static final class Mask {
    private final PlayerRef owner;
    private int left;
    private int maxViewers;
    private long nextSend;

    private Mask(PlayerRef owner, int ticks) {
      this.owner = owner;
      left = ticks;
    }
  }

  private void sendOwnerEquipment(PlayerRef owner, boolean hidden, int maxViewers) {
    if (!owner.isOnline()) {
      return;
    }
    Map<EquipmentSlot, ItemRef> items = ownerEquipment(owner, hidden);
    ViewerHost viewers = AdaptApi.platform().viewers();
    int remaining = Math.max(1, maxViewers);
    for (PlayerRef viewer : viewers.trackingPlayers(owner)) {
      if (viewer.uuid().equals(owner.uuid())) {
        continue;
      }
      AdaptApi.scheduler().runEntity(viewer, () -> {
        if (viewer.isOnline()) {
          viewers.sendEquipment(viewer, owner, items);
        }
      });
      if (--remaining == 0) {
        return;
      }
    }
  }

  private static Map<EquipmentSlot, ItemRef> ownerEquipment(PlayerRef owner, boolean hidden) {
    Map<EquipmentSlot, ItemRef> items = new EnumMap<>(EquipmentSlot.class);
    PlayerInventoryRef inventory = owner.inventory();
    for (EquipmentSlot slot : BODY_SLOTS) {
      if (hidden) {
        items.put(slot, AdaptApi.platform().host().items().empty());
      } else if (slot == EquipmentSlot.MAIN_HAND) {
        items.put(slot, inventory.mainHand().copy());
      } else if (slot == EquipmentSlot.OFF_HAND) {
        items.put(slot, inventory.offHand().copy());
      } else {
        items.put(slot, inventory.armor(slot).copy());
      }
    }
    return items;
  }
}
