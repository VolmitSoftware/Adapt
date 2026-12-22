package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftMagnet;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;

/**
 * Rift leading Nether, second ability: an item that lava or fire is about to burn near you goes into your ender
 * chest instead.
 */
public final class LavaCatch extends PairAbility<LavaCatch.Config> {
  private static final Set<DamageCause> BURNS = Set.of(DamageCause.LAVA, DamageCause.FIRE, DamageCause.FIRE_TICK,
      DamageCause.CAMPFIRE);
  private static final double HARD_MAX_REACH = 16D;

  public LavaCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bucket"));
    requires(RiftVoidMagnet.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !BURNS.contains(e.cause()) || !(e.entity() instanceof ItemEntityRef item)
        || !item.isValid() || item.isDead()) {
      return;
    }
    PlayerRef catcher = catcher(item);
    if (catcher != null) {
      fire(catcher, null, item.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || !(e.entity() instanceof ItemEntityRef item)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef original = item.item().copy();
    Loc from = item.location();
    if (original == null || original.isEmpty() || !canSnatchItem(player, item)) {
      return Outcome.MISSED;
    }
    int moved = RiftMagnet.collect(player, item, original, RiftVoidMagnet.Destination.CHEST_ONLY);
    if (moved <= 0) {
      return Outcome.MISSED;
    }
    if (!item.isValid() || item.isDead()) {
      e.setCancelled(true);
    }
    if (RiftFidelity.flies()) {
      RiftFidelity.tear(this, from.add(0D, 0.8D, 0D), player);
      fx(from, FxPriority.TRAIL, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.4F, 1.6F);
    } else {
      RiftVoidMagnet.pullFx(this, player, moved);
    }
    return Outcome.INSTANT;
  }

  /** The nearest player in reach of {@code item} with this ability and a Void Magnet, the item's thrower first. */
  private PlayerRef catcher(ItemEntityRef item) {
    PlayerRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (PlayerRef player : RiftMagnetPulls.near(item.location(), HARD_MAX_REACH, PlayerRef.class,
        (PlayerRef candidate) -> true, RiftMagnetPulls.MAX_CANDIDATES)) {
      int level = getActiveLevel(player);
      if (level <= 0 || RiftEnderStash.magnet(player) == null) {
        continue;
      }
      double reach = Math.min(HARD_MAX_REACH, byLevel(getConfig().reachByLevel, level));
      double distance = player.location().distanceSquared(item.location());
      if (distance > reach * reach) {
        continue;
      }
      if (player.uuid().equals(item.thrower())) {
        return player;
      }
      if (distance < bestDistance) {
        best = player;
        bestDistance = distance;
      }
    }
    return best;
  }

  @ConfigDescription("Items about to burn in lava or fire near you go into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near the burning item must be, in blocks, at levels 1, 2 and 3.", impact = "Higher values catch items farther from you; 16 is the most.")
    double[] reachByLevel = {6D, 9D, 12D};
  }
}
