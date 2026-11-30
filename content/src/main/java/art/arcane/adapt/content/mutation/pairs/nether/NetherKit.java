package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.adaptation.nether.NetherLavaStride;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaSkin;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What the abilities Nether leads share: burn and Nether checks, item handouts and the thrown skull lookup. */
final class NetherKit {
  static final Id STRIDER = Id.minecraft("strider");
  static final double BROKER_RANGE = 18D;
  static final Set<Id> NETHER_STONE = Set.of(Id.minecraft("netherrack"), Id.minecraft("basalt"),
      Id.minecraft("polished_basalt"), Id.minecraft("smooth_basalt"), Id.minecraft("blackstone"),
      Id.minecraft("polished_blackstone"), Id.minecraft("gilded_blackstone"), Id.minecraft("chiseled_polished_blackstone"),
      Id.minecraft("polished_blackstone_bricks"), Id.minecraft("cracked_polished_blackstone_bricks"));

  private NetherKit() {
  }

  static boolean burning(EntityRef entity) {
    return entity.fireTicks() > 0;
  }

  static boolean inNether(EntityRef entity) {
    return entity.world().environment() == Environment.NETHER;
  }

  /** Magma Skin's bonus melee damage at the player's level of it, or at its first level when not learned. */
  static double magmaBonus(PlayerRef player) {
    NetherMagmaSkin magma = magmaSkin();
    return magma == null ? 0D : magma.getBonusDamage(Math.max(1, magma.getActiveLevel(player)));
  }

  /** How long Magma Skin sets a struck target burning at the player's level of it, at least its first level's. */
  static int magmaFireTicks(PlayerRef player) {
    NetherMagmaSkin magma = magmaSkin();
    return magma == null ? 60 : magma.getBonusFireTicks(Math.max(1, magma.getActiveLevel(player)));
  }

  private static @Nullable NetherMagmaSkin magmaSkin() {
    NetherMagmaSkin magma = PairAbility.owned(NetherMagmaSkin.ID, NetherMagmaSkin.class);
    return magma == null || !magma.isEnabled() ? null : magma;
  }

  static boolean ghastFireball(@Nullable EntityRef entity) {
    return entity != null && NetherBlastWard.isGhastFireball(entity);
  }

  /** Ghast Ward's cut of explosion damage at the player's level of it, or at its first level when not learned. */
  static double wardExplosion(PlayerRef player) {
    NetherGhastWard ward = ghastWard();
    return ward == null ? 0D : ward.getExplosionReduction(Math.max(1, ward.getActiveLevel(player)));
  }

  /** Ghast Ward's cut of ghast fireball damage at the player's level of it, at least its first level's. */
  static double wardFireball(PlayerRef player) {
    NetherGhastWard ward = ghastWard();
    return ward == null ? 0D : ward.getGhastProjectileReduction(Math.max(1, ward.getActiveLevel(player)));
  }

  private static @Nullable NetherGhastWard ghastWard() {
    NetherGhastWard ward = PairAbility.owned(NetherGhastWard.ID, NetherGhastWard.class);
    return ward == null || !ward.isEnabled() ? null : ward;
  }

  /**
   * Whether the player strides over lava right now: on foot on a lava surface in the Nether with Hellwalker, which
   * carries Lava Walker for a player who mutated Nether.
   */
  static boolean striding(PlayerRef player) {
    if (!inNether(player) || !NetherLavaStride.canStride(player) || !NetherLavaStride.onLava(player)) {
      return false;
    }
    Hellwalker hellwalker = PairAbility.owned(Hellwalker.ID, Hellwalker.class);
    return hellwalker != null && hellwalker.isEnabled() && hellwalker.getActiveLevel(player) > 0;
  }

  /** The strider the player rides, or null. */
  static @Nullable LivingRef strider(PlayerRef player) {
    EntityRef vehicle = player.vehicle();
    return vehicle instanceof LivingRef mount && STRIDER.equals(mount.type()) ? mount : null;
  }

  static ItemRef item(Id type, int amount) {
    return AdaptApi.platform().host().items().create(type, amount);
  }

  /** Puts {@code item} in the player's inventory and drops what does not fit at their feet. */
  static void give(PlayerRef player, ItemRef item) {
    List<ItemRef> overflow = player.inventory().addItem(item);
    Loc feet = player.location();
    for (ItemRef left : overflow) {
      if (left != null && !left.isEmpty()) {
        player.world().dropItemNaturally(feet.position(), left);
      }
    }
  }

  /**
   * The player who threw {@code entity}, a wither skull, or null. Only Wither Skull Throw lets a player shoot one, so a
   * player shooter is the thrower.
   */
  static @Nullable PlayerRef skullThrower(@Nullable EntityRef entity) {
    if (entity == null || !NetherSkullToss.WITHER_SKULL.equals(entity.type())
        || !(entity instanceof ProjectileRef skull) || !(skull.shooter() instanceof PlayerRef thrower)) {
      return null;
    }
    return thrower;
  }

  /** The online owner of a tamed pet, in the pet's world, or null. */
  static @Nullable PlayerRef petOwner(EntityRef pet) {
    UUID owner = pet.tameOwner();
    if (owner == null) {
      return null;
    }
    PlayerRef player = AdaptApi.platform().host().player(owner);
    return player != null && player.isOnline() && player.location().sameWorld(pet.location()) ? player : null;
  }

  /** The online owner of a bound golem, in the golem's world, or null. */
  static @Nullable PlayerRef golemOwner(EntityRef golem) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return null;
    }
    UUID owner = registry.get().ownerOf(golem).orElse(null);
    PlayerRef player = owner == null ? null : AdaptApi.platform().host().player(owner);
    return player != null && player.isOnline() && player.location().sameWorld(golem.location()) ? player : null;
  }

  static boolean within(EntityRef a, EntityRef b, double radius) {
    return a.location().sameWorld(b.location()) && a.location().distanceSquared(b.location()) <= radius * radius;
  }

  /** The living thing a hit came from: the attacker, or the shooter of a projectile. */
  static @Nullable LivingRef source(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter ? shooter : null;
    }
    return damager instanceof LivingRef living ? living : null;
  }
}
