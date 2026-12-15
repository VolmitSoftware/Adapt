package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Stealth leading Blocking, second ability: a Smoke Pellet cloud you throw works as a Shield Wall for anyone behind it:
 * projectiles that pass through the smoke lose most of their damage.
 */
public final class SmokeWall extends SmokeAbility<SmokeWall.Config> {
  private static final double DRAG = 0.55D;
  private static final double WOBBLE = 0.08D;
  private static final int DRAG_PERIOD_TICKS = 2;
  private final List<Wall> walls = new CopyOnWriteArrayList<>();

  public SmokeWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gray_stained_glass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || walls.isEmpty() || !(e.damager() instanceof ProjectileRef projectile)) {
      return;
    }
    long now = System.currentTimeMillis();
    walls.removeIf((Wall wall) -> now > wall.until());
    EntityRef shooter = projectile.shooter();
    Loc to = e.entity().location().add(0, e.entity().height() * 0.5D, 0);
    Loc from = shooter != null && shooter.location().sameWorld(to) ? shooter.location().add(0, shooter.height() * 0.8D, 0)
        : projectile.location();
    for (Wall wall : walls) {
      if (wall.center().sameWorld(to) && crosses(from.position(), to.position(), wall.center().position(), wall.radius())) {
        e.setDamage(e.damage() * (1D - wall.cut()));
        cue(to, FxCue.of(StealthDeclarations.cue("pellet_burst")), FxPriority.COMBAT, FxKind.AESTHETIC, null,
            (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, 0.08D));
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    SmokeThrow.Cloud cloud = context(SmokeThrow.Cloud.class);
    if (cloud == null) {
      return Outcome.MISSED;
    }
    long millis = (long) cloud.pulses() * StealthSmoke.PULSE_INTERVAL_TICKS * 50L;
    if (walls.size() >= getConfig().maxWalls) {
      walls.remove(0);
    }
    Wall wall = new Wall(cloud.center(), cloud.radius(), byLevel(getConfig().cutByLevel, use.level()),
        System.currentTimeMillis() + millis);
    walls.add(wall);
    if (cloud.volume() != null) {
      drag(cloud.volume(), wall, ConcurrentHashMap.newKeySet());
    }
    return Outcome.INSTANT;
  }

  /** Slows and wobbles each projectile that enters the smoke volume, once, while the wall stands. */
  private void drag(Field volume, Wall wall, Set<UUID> slowed) {
    if (!volume.active() || System.currentTimeMillis() > wall.until() || !walls.contains(wall)) {
      return;
    }
    for (EntityRef entity : volume.inside()) {
      if (entity instanceof ProjectileRef projectile && slowed.add(projectile.uuid())) {
        Vec3 velocity = projectile.velocity();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double wobble = velocity.length() * WOBBLE;
        projectile.setVelocity(velocity.multiply(DRAG).add(new Vec3((random.nextDouble() - 0.5D) * wobble,
            (random.nextDouble() - 0.5D) * wobble, (random.nextDouble() - 0.5D) * wobble)));
        cue(projectile.location(), FxCue.of(StealthDeclarations.cue("pellet_burst")), FxPriority.COMBAT,
            FxKind.AESTHETIC, null, (FxEmitter fx) -> {
            });
      }
    }
    AdaptApi.scheduler().runAt(wall.center(), () -> drag(volume, wall, slowed), DRAG_PERIOD_TICKS);
  }

  /** Whether the segment from {@code from} to {@code to} passes within {@code radius} of {@code center}. */
  static boolean crosses(Vec3 from, Vec3 to, Vec3 center, double radius) {
    Vec3 path = to.subtract(from);
    double length = path.lengthSquared();
    double along = length < 1.0E-9D ? 0D : Math.max(0D, Math.min(1D, center.subtract(from).dot(path) / length));
    Vec3 nearest = from.add(path.multiply(along));
    return nearest.subtract(center).lengthSquared() <= radius * radius;
  }

  @Override
  public void unregister() {
    walls.clear();
    super.unregister();
  }

  private record Wall(Loc center, double radius, double cut, long until) {
  }

  @ConfigDescription("Projectiles passing through your Smoke Pellet cloud lose most of their damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of projectile damage the smoke takes away at levels 1, 2 and 3.", impact = "Higher values make the cloud a better wall.")
    double[] cutByLevel = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = "Most smoke walls standing at once across the server.", impact = "Bounds the work per projectile hit.")
    int maxWalls = 64;
  }
}
