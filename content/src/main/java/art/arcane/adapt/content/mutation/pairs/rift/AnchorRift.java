package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsDive;
import art.arcane.adapt.content.adaptation.rift.RiftDescent;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Kinetics, third ability: when Anti-Levitation drops you out of levitation with a mace in hand, the fall
 * becomes a Meteor Cadence dive, and landing it smashes the ground around you with the height you fell.
 */
public final class AnchorRift extends PairAbility<AnchorRift.Config> {
  private static final int AUTOMATIC_CHECK_TICKS = 2;
  private static final long DIVE_TIMEOUT_MILLIS = 15_000L;
  private final Map<UUID, Boolean> levitating = playerState();
  private final Map<UUID, Dive> dives = playerState();
  private final KineticsDive dive = new KineticsDive(this, playerState(), playerState());

  public AnchorRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    needs(PlatformNeed.item("mace"), PlatformNeed.nativeAttribute(Attributes.GRAVITY));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().fallCapByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && player.effect(RiftDescent.LEVITATION) != null && getActiveLevel(player) > 0) {
      levitating.put(player.uuid(), Boolean.TRUE);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (levitating.remove(player.uuid()) != null) {
      released(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.entity() instanceof PlayerRef player && e.newEffect() != null && e.action() == EntityPotionEffectEvent.Action.ADDED
        && RiftDescent.LEVITATION.equals(e.newEffect().type()) && getActiveLevel(player) > 0) {
      AdaptApi.scheduler().runEntity(player, () -> released(player), AUTOMATIC_CHECK_TICKS);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Dive current = dives.get(player.uuid());
    Loc to = e.to();
    if (current == null || to == null) {
      return;
    }
    if (System.currentTimeMillis() - current.startedAt() > DIVE_TIMEOUT_MILLIS || !to.sameWorld(e.from())) {
      end(player);
      return;
    }
    if (player.isOnGround()) {
      end(player);
      smash(player, current, to);
      return;
    }
    if (to.y() < e.from().y()) {
      dive.refresh(player, pull());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    end(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.isOnGround()) {
      return Outcome.MISSED;
    }
    dives.put(player.uuid(), new Dive(player.location().y(), byLevel(getConfig().fallCapByLevel, use.level()),
        System.currentTimeMillis()));
    dive.refresh(player, pull());
    fx(player, FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.REVERSE_PORTAL, 12, 0, 0.5D, 0, 0.3D, 0.05D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 0.6F);
    return Outcome.INSTANT;
  }

  /** Starts the dive once the levitation is gone, the player is in the air and a mace is in hand. */
  private void released(PlayerRef player) {
    if (player.isOnline() && player.effect(RiftDescent.LEVITATION) == null && !player.isOnGround()
        && ItemKinds.isMace(player.inventory().mainHand()) && !dives.containsKey(player.uuid())
        && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  private void smash(PlayerRef player, Dive landed, Loc at) {
    double fallen = Math.min(landed.cap(), landed.startY() - at.y());
    if (fallen < getConfig().minimumFall) {
      return;
    }
    double damage = fallen * getConfig().damagePerBlock;
    double radius = getConfig().radius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(player.uuid()) && living.isValid()
          && !living.isDead() && living.location().distanceSquared(at) <= radius * radius
          && canDamageTarget(player, living)) {
        living.damage(damage, player);
      }
    }
    fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .ring(Particles.REVERSE_PORTAL, radius, 24, 0.1D)
        .particle(Particles.EXPLOSION, 2, 0, 0.2D, 0, 0.4D, 0D)
        .sound(Sounds.BLOCK_ANVIL_LAND, 0.7F, 0.6F);
  }

  private void end(PlayerRef player) {
    if (dives.remove(player.uuid()) != null) {
      dive.end(player);
    }
  }

  private KineticsDive.Pull pull() {
    return new KineticsDive.Pull(getConfig().gravityBoost, getConfig().dragCut, getConfig().acceleration,
        getConfig().terminalFallSpeed);
  }

  private record Dive(double startY, double cap, long startedAt) {
  }

  @ConfigDescription("Anti-Levitation with a mace in hand turns the fall into a dive that smashes the ground on landing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks of fall the landing smash counts, at levels 1, 2 and 3.", impact = "Higher values let longer falls hit harder.")
    double[] fallCapByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Damage the landing smash deals for each block fallen.", impact = "Higher values make every counted block hit harder.")
    double damagePerBlock = 0.75D;
    @ConfigDoc(value = "Reach of the landing smash around you, in blocks.", impact = "Higher values hit more creatures around the landing.")
    double radius = 3D;
    @ConfigDoc(value = "Shortest fall that smashes on landing, in blocks.", impact = "Higher values ignore short drops.")
    double minimumFall = 2D;
    @ConfigDoc(value = "Gravity multiplier bonus while diving.", impact = "Higher values pull the dive down harder.")
    double gravityBoost = 0.6D;
    @ConfigDoc(value = "Air drag reduction while diving.", impact = "Higher values keep more fall speed.")
    double dragCut = 0.4D;
    @ConfigDoc(value = "Downward velocity added each tick while diving, in blocks per tick.", impact = "Higher values reach full fall speed sooner.")
    double acceleration = 0.35D;
    @ConfigDoc(value = "Fastest fall speed the dive itself produces, in blocks per tick.", impact = "Higher values let the dive fall faster.")
    double terminalFallSpeed = 3.5D;
  }
}
