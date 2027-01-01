package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftItemMoves;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Set;

/**
 * Rift leading Ranged, first ability: while your Void Magnet is armed, a pulse pulls your stuck arrows and dropped arrows near you
 * into your inventory, and drawing a bow or crossbow with no arrows on you takes some from your ender chest.
 */
public final class QuiverRift extends PairAbility<QuiverRift.Config> {
  private static final Set<Id> ARROW_ITEMS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"),
      Id.minecraft("tipped_arrow"));
  private static final Set<Id> ARROW_ENTITIES = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));
  private static final Set<Id> LAUNCHERS = Set.of(Id.minecraft("bow"), Id.minecraft("crossbow"));

  public QuiverRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    setInterval(RiftMagnetPulls.PULSE_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, getConfig().arrowsFromEnderChest, 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    RiftMagnetPulls.armed(this, (PlayerRef player, RiftEnderStash.Magnet magnet) -> {
      if (getActiveLevel(player) > 0) {
        fire(player, null, player.location(), false);
      }
    });
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.startsItemUse() || e.item() == null || !LAUNCHERS.contains(e.item().type()) || player.gameMode() == GameMode.CREATIVE
        || getActiveLevel(player) <= 0 || carriesArrows(player)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (context(PlayerInteractEvent.class) != null) {
      return draw(player);
    }
    double radius = RiftVoidMagnet.boundedRadius(byLevel(getConfig().radiusByLevel, use.level()));
    int limit = getConfig().maxArrowsPerPulse;
    int moved = 0;
    for (ProjectileRef arrow : RiftMagnetPulls.near(player.location(), radius, ProjectileRef.class,
        (ProjectileRef candidate) -> stuckArrowOf(player, candidate), limit)) {
      ItemRef item = arrow.item();
      if (item == null || item.isEmpty()) {
        continue;
      }
      ItemRef recovered = item.copyWithAmount(1);
      if (player.inventory().remainingAfterAdd(recovered) > 0) {
        break;
      }
      if (arrow.isDead() || !RangedArrowRecovery.claim(arrow)) {
        continue;
      }
      Loc at = arrow.location();
      arrow.remove();
      safeGiveItem(player, recovered.copy());
      RiftFidelity.toPlayer(this, player, recovered, at);
      moved++;
    }
    moved += RiftMagnetPulls.pullDrops(this, player, radius, Math.max(0, limit - moved),
        RiftVoidMagnet.Destination.INVENTORY_FIRST, (ItemEntityRef drop) -> ARROW_ITEMS.contains(drop.item().type())
            && (drop.thrower() == null || drop.thrower().equals(player.uuid())));
    if (moved <= 0) {
      return Outcome.MISSED;
    }
    RiftVoidMagnet.pullFx(this, player, moved);
    return Outcome.INSTANT;
  }

  private Outcome draw(PlayerRef player) {
    List<ItemRef> taken = RiftItemMoves.take(player.enderChest(), getConfig().arrowsFromEnderChest, ARROW_ITEMS::contains);
    if (taken.isEmpty()) {
      return Outcome.MISSED;
    }
    List<ItemRef> back = RiftItemMoves.put(player.enderChest(), RiftItemMoves.put(player.inventory(), taken));
    for (ItemRef spill : back) {
      player.world().dropItem(player.location().position(), spill);
    }
    RiftVoidMagnet.pullFx(this, player, RiftItemMoves.total(taken));
    RiftFidelity.outOfTear(this, player, taken.getFirst().copyWithAmount(1));
    return Outcome.INSTANT;
  }

  private static boolean stuckArrowOf(PlayerRef player, ProjectileRef arrow) {
    return ARROW_ENTITIES.contains(arrow.type()) && arrow.isInBlock() && arrow.pickupRule() == ArrowPickup.ALLOWED
        && player.uuid().equals(arrow.shooterId());
  }

  private static boolean carriesArrows(PlayerRef player) {
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && ARROW_ITEMS.contains(item.type())) {
        return true;
      }
    }
    ItemRef off = player.inventory().offHand();
    return off != null && !off.isEmpty() && ARROW_ITEMS.contains(off.type());
  }

  @ConfigDescription("Sneaking pulls your stuck and dropped arrows to you; a bow with no arrows draws from your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrow pull radius in blocks at levels 1, 2 and 3.", impact = "Higher values gather arrows from farther away; 16 is the most a pulse reaches.")
    double[] radiusByLevel = {8D, 12D, 20D};
    @ConfigDoc(value = "Most arrows one pulse pulls.", impact = "Higher values clear a volley faster.")
    int maxArrowsPerPulse = 16;
    @ConfigDoc(value = "Arrows taken from the ender chest when you draw with none on you.", impact = "Higher values refill more at once.")
    int arrowsFromEnderChest = 16;
  }
}
