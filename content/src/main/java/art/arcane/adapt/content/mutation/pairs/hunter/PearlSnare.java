package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.rift.RiftSaveReactions;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Hunter leading Rift, third ability: a mob caught in your snare is tagged, and an ender pearl you throw toward it
 * rifts you to the trap: the pearl's teleport lands you just behind the mob, facing it. A pearl thrown any other way
 * lands as usual and leaves the tag. The mob is never moved.
 */
public final class PearlSnare extends PairAbility<PearlSnare.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final long FLIGHT_MILLIS = 10_000L;
  private static final double BEHIND = 1.5D;
  private static final int OUTLINE_TICKS = 40;
  private final Map<UUID, Tag> tags = playerState();
  private final BiConsumer<PlayerRef, LivingRef> listener = this::caught;

  public PearlSnare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    HunterSnares.CATCH_LISTENERS.add(listener);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().tagMillisByLevel, level), 0), 1);
  }

  private void caught(PlayerRef owner, LivingRef caught) {
    int level = getActiveLevel(owner);
    if (level > 0 && !(caught instanceof PlayerRef)) {
      long millis = byLevel(getConfig().tagMillisByLevel, level);
      tags.put(owner.uuid(), new Tag(caught.uuid(), AdaptApi.clock().millis() + millis, 0L));
      HunterFidelity.outline(owner, "pearl-tag", caught, new Rgb(140, 60, 200), (int) Math.max(1L, millis / 50L));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (e.isCancelled() || !ENDER_PEARL.equals(pearl.type()) || !(pearl.shooter() instanceof PlayerRef player)) {
      return;
    }
    int level = getActiveLevel(player);
    Tag tag = tags.get(player.uuid());
    LivingRef mob = level <= 0 ? null : live(tag);
    if (mob == null || !mob.location().sameWorld(player.location())) {
      return;
    }
    double reach = byLevel(getConfig().reachByLevel, level);
    Vec3 bearing = horizontal(mob.location().position().subtract(player.location().position()));
    Vec3 aim = horizontal(pearl.velocity());
    if (aim.lengthSquared() < 1.0E-6D) {
      aim = horizontal(player.eyeLocation().direction());
    }
    if (bearing.lengthSquared() > reach * reach || bearing.lengthSquared() < 1.0E-6D || aim.lengthSquared() < 1.0E-6D) {
      return;
    }
    double cos = aim.normalize().dot(bearing.normalize());
    if (cos >= Math.cos(Math.toRadians(getConfig().aimDegrees))) {
      tags.put(player.uuid(), new Tag(tag.mob(), tag.until(), AdaptApi.clock().millis()));
    }
  }

  /** LOW, so protection plugins at NORMAL and above still judge the changed destination. */
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerTeleportEvent e) {
    if (e.isCancelled() || e.cause() != TeleportCause.ENDER_PEARL) {
      return;
    }
    PlayerRef player = e.player();
    Tag tag = tags.get(player.uuid());
    if (tag == null || tag.thrownAt() <= 0L || AdaptApi.clock().millis() - tag.thrownAt() > FLIGHT_MILLIS) {
      return;
    }
    tags.remove(player.uuid());
    LivingRef mob = live(tag);
    Loc spot = mob == null || !mob.location().sameWorld(e.from()) ? null : behind(player, mob, e.from());
    if (spot != null) {
      fire(player, mob, spot, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    LivingRef mob = use.target();
    Loc spot = use.at();
    if (e == null || mob == null || spot == null) {
      return Outcome.MISSED;
    }
    e.setTo(spot);
    cue(spot, new FxCue(HunterPairCues.SNARE_RIFT, FxArgs.builder().vector("mob", mob.location().position()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter
            .particle(Particles.PORTAL, 12, 0D, 1D, 0D, 0.4D, 0D)
            .chord(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.1F, Sounds.BLOCK_TRIPWIRE_CLICK_ON, 0.5F, 0.9F));
    HunterFidelity.outline(use.player(), "pearl-tag", mob, new Rgb(140, 60, 200), OUTLINE_TICKS);
    return Outcome.INSTANT;
  }

  private static @Nullable LivingRef live(@Nullable Tag tag) {
    if (tag == null || tag.until() < AdaptApi.clock().millis()) {
      return null;
    }
    return AdaptApi.platform().host().entity(tag.mob()) instanceof LivingRef mob && mob.isValid() && !mob.isDead()
        ? mob : null;
  }

  /**
   * A standable spot {@value #BEHIND} blocks past the mob on the side away from {@code from}, or the nearest one in
   * the ring around it, that the player may use; null when there is none.
   */
  private @Nullable Loc behind(PlayerRef player, LivingRef mob, Loc from) {
    Loc at = mob.location();
    Vec3 away = horizontal(at.position().subtract(from.position()));
    if (away.lengthSquared() < 1.0E-6D) {
      return null;
    }
    Loc centre = at.add(away.normalize().multiply(BEHIND));
    BlockRef middle = at.world().blockAt(centre);
    for (int ring = 0; ring <= 1; ring++) {
      for (int dx = -ring; dx <= ring; dx++) {
        for (int dz = -ring; dz <= ring; dz++) {
          if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
            continue;
          }
          for (int dy = 0; dy >= -1; dy--) {
            BlockRef feet = at.world().blockAt(middle.x() + dx, middle.y() + dy, middle.z() + dz);
            Loc spot = new Loc(at.world(), feet.x() + 0.5D, feet.y(), feet.z() + 0.5D);
            if (RiftSaveReactions.standable(feet) && canInteract(player, spot) && checkRegion(player, spot)) {
              Vec3 facing = at.position().subtract(spot.position());
              return spot.withRotation(yaw(facing), 0F);
            }
          }
        }
      }
    }
    return null;
  }

  private static Vec3 horizontal(Vec3 vector) {
    return new Vec3(vector.x(), 0D, vector.z());
  }

  private static float yaw(Vec3 direction) {
    return (float) Math.toDegrees(Math.atan2(-direction.x(), direction.z()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    tags.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    HunterSnares.CATCH_LISTENERS.remove(listener);
    super.unregister();
  }

  /** The snared mob, when the tag runs out, and when a pearl was thrown toward it (0 before one is). */
  private record Tag(UUID mob, long until, long thrownAt) {
  }

  @ConfigDescription("After your snare catches a mob, an ender pearl thrown toward it lands you just behind it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the tag lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give you longer to throw.")
    long[] tagMillisByLevel = {20_000L, 35_000L, 50_000L};
    @ConfigDoc(value = "Farthest the snared mob may be when you throw, at levels 1, 2 and 3, in blocks.", impact = "Higher values rift you to traps farther away.")
    double[] reachByLevel = {32D, 48D, 64D};
    @ConfigDoc(value = "How far off the bearing to the snared mob a pearl may be thrown and still count, in degrees.", impact = "Higher values forgive a rougher throw.")
    double aimDegrees = 30D;
  }
}
