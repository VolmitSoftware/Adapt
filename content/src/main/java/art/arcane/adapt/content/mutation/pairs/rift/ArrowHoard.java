package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;
import java.util.UUID;

/**
 * Rift leading Blocking, third ability: arrows and, from the top level, tridents your raised shield stops are pulled
 * into your ender chest when they come to rest within reach, sneaking or not. Only projectiles a player could pick up
 * are taken, so mob arrows and infinite arrows are never turned into items.
 */
public final class ArrowHoard extends PairAbility<ArrowHoard.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));
  private static final Id TRIDENT = Id.minecraft("trident");

  public ArrowHoard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, getConfig().tridentLevel, 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef projectile)) {
      return;
    }
    PlayerRef player = BlockingShields.blocker(this, e);
    if (player == null || projectile.pickupRule() != ArrowPickup.ALLOWED) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !takes(projectile.type(), level) || !ownedBy(projectile, player)) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false, projectile),
        Math.max(1L, getConfig().settleTicks));
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef projectile = context(ProjectileRef.class);
    PlayerRef player = use.player();
    if (projectile == null || !projectile.isValid() || projectile.isDead()
        || projectile.pickupRule() != ArrowPickup.ALLOWED
        || !AdaptApi.scheduler().owns(projectile) || !takes(projectile.type(), use.level()) || !ownedBy(projectile, player)) {
      return Outcome.MISSED;
    }
    Loc at = projectile.location();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    if (!at.sameWorld(player.location()) || at.distanceSquared(player.location()) > radius * radius) {
      return Outcome.MISSED;
    }
    ItemRef item = projectile.item();
    ItemRef stack = item == null || item.isEmpty() || item.type().isAir()
        ? AdaptApi.platform().host().items().create(projectile.type())
        : item.copyWithAmount(1);
    if (stack.isEmpty() || !RiftEnderStash.store(player, stack)) {
      return Outcome.MISSED;
    }
    projectile.remove();
    if (!RiftFidelity.intoTear(this, stack, at, RiftFidelity.hand(player), player)) {
      RiftVoidMagnet.pullFx(this, player, 1);
    }
    return Outcome.INSTANT;
  }

  /** A trident someone else threw is theirs to pick up or call back with Loyalty; arrows are taken from anyone. */
  private static boolean ownedBy(ProjectileRef projectile, PlayerRef blocker) {
    if (!TRIDENT.equals(projectile.type())) {
      return true;
    }
    UUID shooter = projectile.shooterId();
    return shooter == null || shooter.equals(blocker.uuid());
  }

  private boolean takes(Id type, int level) {
    return ARROWS.contains(type) || (TRIDENT.equals(type) && level >= getConfig().tridentLevel);
  }

  @ConfigDescription("Arrows and tridents your shield stops are pulled into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you a stopped projectile may rest and still be pulled, at levels 1, 2 and 3.", impact = "Higher values catch projectiles that bounce further away.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Level from which stopped tridents are pulled too.", impact = "Lower values take tridents sooner; above 3 never takes them.")
    int tridentLevel = 3;
    @ConfigDoc(value = "Ticks a stopped projectile gets to bounce and settle before it is pulled.", impact = "Higher values let the radius matter more; lower values pull sooner.")
    long settleTicks = 10L;
  }
}
