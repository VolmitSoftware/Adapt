package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Architect leading Blocking, first ability: glass you placed recently can send a projectile that hits it back at its
 * shooter, as Mirror Block does, and the glass holds.
 */
public final class MirroredMasonry extends PairAbility<MirroredMasonry.Config> {
  private static final DataKey<Byte> MIRRORED = DataKey.adapt("mirrored-masonry", DataCodecs.BYTE);
  private static final double CLEARANCE = 0.3D;
  private final PlacedBlocks glass = new PlacedBlocks(512);

  public MirroredMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (isGlass(e.block().type()) && getActiveLevel(e.player()) > 0) {
      glass.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    BlockRef block = e.hitBlock();
    ProjectileRef projectile = e.projectile();
    if (glass.isEmpty() || block == null || projectile == null || projectile.data() == null || projectile.data().has(MIRRORED)) {
      return;
    }
    PlacedBlocks.Placement placement = glass.at(block);
    if (placement == null) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(placement.owner());
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level <= 0 || !placement.placedWithin(System.currentTimeMillis(), byLevel(getConfig().windowMillisByLevel, level))
        || !(projectile.shooter() instanceof EntityRef shooter) || shooter.uuid().equals(owner.uuid())) {
      return;
    }
    fire(owner, null, block.center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())
        || !(e.projectile().shooter() instanceof EntityRef shooter)) {
      return Outcome.MISSED;
    }
    ProjectileRef projectile = e.projectile();
    ProjectileSnapshot snapshot = projectile.snapshot();
    Vec3 back = shooter.location().add(0D, shooter.height() * 0.6D, 0D).position().subtract(projectile.location().position());
    if (snapshot == null || back.lengthSquared() < 1.0E-4D) {
      return Outcome.MISSED;
    }
    double speed = Math.max(getConfig().minSpeed, Math.sqrt(projectile.velocity().lengthSquared()));
    Vec3 out = e.hitFace() == null ? back.normalize()
        : new Vec3(e.hitFace().dx(), e.hitFace().dy(), e.hitFace().dz());
    // A cancelled block hit still sticks the arrow and zeroes its motion, so a copy flies back in its place.
    ProjectileRef sent = snapshot.spawn(projectile.location().add(out.multiply(CLEARANCE)), back.normalize().multiply(speed),
        null, (ProjectileRef copy) -> {
          copy.setShooter(shooter);
          copy.data().set(MIRRORED, (byte) 1);
          RangedProjectiles.markCopy(copy);
        });
    if (sent == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    projectile.remove();
    if (BoltPort.current().available() && BoltPort.current().adopt(sent, BoltSpec.builder(AdaptIds.EntityStyles.RICOCHET_BOLT)
        .trail(Id.minecraft("end_rod")).build()).isPresent()) {
      fx(e.hitBlock().center(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
          .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.8F, 1.6F);
      return Outcome.INSTANT;
    }
    BlockingMirrorBlock.reflectTrail(this, sent, use.player());
    fx(e.hitBlock().center(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .burst(Particles.END_ROD, 6, 0.3D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.8F, 1.6F);
    return Outcome.INSTANT;
  }

  static boolean isGlass(Id type) {
    return type.path().contains("glass");
  }

  @ConfigDescription("Glass you placed recently may send projectiles back at their shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long placed glass mirrors shots at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep older glass mirrored.")
    long[] windowMillisByLevel = {120_000L, 300_000L, 600_000L};
    @ConfigDoc(value = "Chance per shot to send it back at levels 1, 2 and 3.", impact = "Higher values send more shots back.")
    double[] chanceByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Least speed a sent back shot flies at, in blocks per tick.", impact = "Higher values send slow shots back harder.")
    double minSpeed = 1.2D;
  }
}
