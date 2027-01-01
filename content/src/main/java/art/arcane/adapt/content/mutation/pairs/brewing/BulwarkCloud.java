package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Blocking, second ability: raising a shield inside a lingering cloud you brewed hardens it into a dome
 * that holds its size, stops every projectile shot from outside at its edge and doses the allies inside with the
 * cloud's helpful effects each second. The dome stays where it rose; the player may walk away from it.
 */
public final class BulwarkCloud extends PairAbility<BulwarkCloud.Config> {
  private static final Id RISE = Id.minecraft("item.bottle.fill");
  private static final Id SHIELD_BLOCK = Id.minecraft("item.shield.block");
  private final Map<UUID, Planted> planted = new ConcurrentHashMap<>();
  private final Map<UUID, Dome> domes = new ConcurrentHashMap<>();

  public BulwarkCloud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeMillisByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    for (Dome dome : List.copyOf(domes.values())) {
      end(dome);
    }
    planted.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0) {
      return;
    }
    long now = AdaptApi.clock().tick();
    planted.values().removeIf((Planted old) -> old.until() < now || !old.cloud().isValid());
    planted.put(e.cloud().uuid(), new Planted(thrower.uuid(), e.cloud(), Brews.effects(e.item()), BrewFx.color(e.item()),
        now + getConfig().cloudMemoryTicks));
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || planted.isEmpty() || !BlockingShields.isShield(e.item()) || getActiveLevel(player) <= 0
        || domes.containsKey(player.uuid())) {
      return;
    }
    Planted cloud = standingIn(player);
    if (cloud != null) {
      fire(player, null, cloud.cloud().location(), false, cloud);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    if (domes.isEmpty() || e.isCancelled()) {
      return;
    }
    ProjectileRef projectile = e.projectile();
    for (Dome dome : domes.values()) {
      if (stops(dome, projectile)) {
        e.setCancelled(true);
        stop(dome, projectile);
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Planted source = context(Planted.class);
    if (source == null || !source.cloud().isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config c = getConfig();
    double radius = byLevel(c.radiusByLevel, use.level());
    int life = (int) (byLevel(c.lifeMillisByLevel, use.level()) / 50L);
    List<EffectInstance> helpful = new ArrayList<>();
    for (EffectInstance effect : source.effects()) {
      if (!Brews.harmful(effect.type()) && !Brews.instant(effect.type())) {
        helpful.add(Brews.stretched(effect, c.lingeringShare));
      }
    }
    EntityRef cloud = source.cloud();
    CloudPort clouds = CloudPort.current();
    clouds.setRadius(cloud, radius);
    clouds.setRadiusPerTick(cloud, 0D);
    clouds.setDurationTicks(cloud, clouds.durationTicks(cloud) + life);
    Dome dome = new Dome(player, cloud, cloud.location(), radius, life, List.copyOf(helpful), source.color());
    domes.put(player.uuid(), dome);
    dome.task = AdaptApi.scheduler().repeatAt(dome.center, () -> tick(dome), c.sweepTicks, c.sweepTicks);
    pulse(dome);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(dome.center, new FxCue(BrewingDeclarations.Cues.BULWARK_CLOUD, FxArgs.builder().color("color", dome.color)
            .number("radius", radius).number("alpha", CloudFields.SHELL_ALPHA).integer("ticks", life).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .dome(BrewFx.swirl(dome.color), radius, 48)
            .ring(BrewFx.swirl(dome.color), radius, 32, 0.1D)
            .sound(RISE, 0.8F, 0.8F));
    return Outcome.QUIET;
  }

  /** One sweep: stops projectiles from outside, holds the cloud's size and doses allies on each pulse, ends with its life. */
  void tick(Dome dome) {
    Config c = getConfig();
    dome.age += c.sweepTicks;
    if (dome.age >= dome.life || domes.get(dome.owner.uuid()) != dome) {
      end(dome);
      return;
    }
    double reach = dome.radius + c.sweepMargin;
    for (EntityRef entity : dome.center.world().nearbyEntities(dome.center.position(), reach, reach, reach)) {
      if (entity instanceof ProjectileRef projectile && stops(dome, projectile)) {
        stop(dome, projectile);
      }
    }
    if (dome.age % c.pulseTicks < c.sweepTicks) {
      if (dome.cloud.isValid()) {
        CloudPort.current().setRadius(dome.cloud, dome.radius);
      }
      pulse(dome);
    }
  }

  /** The cloud's helpful effects for every ally of the owner inside, the owner included. */
  private void pulse(Dome dome) {
    if (dome.helpful.isEmpty() || !dome.owner.isValid()) {
      return;
    }
    double r = dome.radius;
    for (EntityRef entity : dome.center.world().nearbyEntities(dome.center.position(), r, r, r)) {
      if (!(entity instanceof LivingRef living) || !living.isValid() || !inside(dome.center, r, living.location())
          || !TargetRules.isAlly(dome.owner, living)) {
        continue;
      }
      if (living.uuid().equals(dome.owner.uuid())) {
        Brews.apply(living, dome.helpful, null);
      } else {
        Brews.dose(this, dome.owner, living, dome.helpful);
      }
    }
  }

  /** Whether the dome stops this projectile: in flight, inside the dome, and shot from outside it or by nobody. */
  static boolean stops(Dome dome, ProjectileRef projectile) {
    if (!projectile.isValid() || projectile.isInBlock() || !inside(dome.center, dome.radius, projectile.location())) {
      return false;
    }
    EntityRef shooter = projectile.shooter();
    return shooter == null || !inside(dome.center, dome.radius, shooter.location());
  }

  private void stop(Dome dome, ProjectileRef projectile) {
    Vec3 out = projectile.location().position().subtract(dome.center.position());
    Vec3 normal = out.lengthSquared() < 1.0E-6D ? new Vec3(0D, 1D, 0D) : out.normalize();
    Loc edge = dome.center.add(normal.multiply(dome.radius));
    projectile.remove();
    cue(edge, new FxCue(BrewingDeclarations.Cues.BULWARK_CLOUD, FxArgs.builder().color("color", dome.color)
            .flag("stop", true).vector("normal", normal).integer("ticks", getConfig().stopTicks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, dome.owner, (FxEmitter fallback) -> fallback
            .particle(BrewFx.swirl(dome.color), 4, 0D, 0D, 0D, 0.15D, 0.02D)
            .sound(SHIELD_BLOCK, 0.6F, 1.1F));
  }

  /** Whether {@code at} is inside a dome of {@code radius} standing on {@code center}. */
  static boolean inside(Loc center, double radius, Loc at) {
    return at.sameWorld(center) && at.y() >= center.y() - 1D && at.distance(center) <= radius;
  }

  /** The player's planted cloud they stand in now, or null. */
  private @Nullable Planted standingIn(PlayerRef player) {
    Loc at = player.location();
    CloudPort clouds = CloudPort.current();
    for (Planted cloud : planted.values()) {
      if (!cloud.owner().equals(player.uuid()) || !cloud.cloud().isValid() || !at.sameWorld(cloud.cloud().location())) {
        continue;
      }
      Loc center = cloud.cloud().location();
      double radius = clouds.available() ? clouds.radius(cloud.cloud()) : getConfig().vanillaRadius;
      double dx = at.x() - center.x();
      double dz = at.z() - center.z();
      double dy = at.y() - center.y();
      if (Math.sqrt(dx * dx + dz * dz) <= radius && dy >= -1D && dy <= getConfig().standHeight) {
        return cloud;
      }
    }
    return null;
  }

  private void end(Dome dome) {
    domes.remove(dome.owner.uuid(), dome);
    if (dome.task != null) {
      dome.task.cancel();
    }
    if (dome.cloud.isValid()) {
      CloudPort.current().setRadiusPerTick(dome.cloud, -getConfig().shrinkPerTick);
    }
  }

  /** A lingering cloud a player brewed and threw, its effects and colour, kept until {@code until}. */
  record Planted(UUID owner, EntityRef cloud, List<EffectInstance> effects, Rgb color, long until) {
  }

  /** A standing dome: its cloud, where it stands, its size, life and the helpful effects it gives. */
  static final class Dome {
    final PlayerRef owner;
    final EntityRef cloud;
    final Loc center;
    final double radius;
    final int life;
    final List<EffectInstance> helpful;
    final Rgb color;
    @Nullable TaskHandle task;
    int age;

    Dome(PlayerRef owner, EntityRef cloud, Loc center, double radius, int life, List<EffectInstance> helpful, Rgb color) {
      this.owner = owner;
      this.cloud = cloud;
      this.center = center;
      this.radius = radius;
      this.life = life;
      this.helpful = helpful;
      this.color = color;
    }
  }

  @ConfigDescription("Raise your shield inside a lingering cloud you brewed: it becomes a dome that stops projectiles from outside and doses your allies inside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the dome at levels 1, 2 and 3, in blocks.", impact = "Higher values shelter more allies.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long the dome stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the cover up longer.")
    long[] lifeMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Ticks between projectile sweeps of the dome.", impact = "Lower values catch fast projectiles nearer the edge.")
    int sweepTicks = 2;
    @ConfigDoc(value = "Blocks beyond the dome's edge a sweep looks for projectiles.", impact = "Higher values find more projectiles per sweep.")
    double sweepMargin = 2D;
    @ConfigDoc(value = "Ticks between doses of the cloud's helpful effects to allies inside.", impact = "Lower values refresh effects more often.")
    int pulseTicks = 20;
    @ConfigDoc(value = "Share of a helpful effect's brewed length each dose gives, as a lingering cloud does.", impact = "Higher values give longer effects per dose.")
    double lingeringShare = 0.25D;
    @ConfigDoc(value = "Radius a planted cloud is read at where the platform cannot report it, in blocks.", impact = "Match vanilla's lingering cloud radius.")
    double vanillaRadius = 3D;
    @ConfigDoc(value = "Highest a player may stand above a cloud's centre and still count as inside it, in blocks.", impact = "Higher values accept raising the shield from a step above the cloud.")
    double standHeight = 2D;
    @ConfigDoc(value = "Radius a cloud loses per tick once its dome ends, as vanilla's lingering clouds shrink.", impact = "Higher values clear the cloud sooner after the dome.")
    double shrinkPerTick = 0.005D;
    @ConfigDoc(value = "Ticks a thrown cloud is remembered for a raise, as long as a vanilla lingering cloud lives.", impact = "Match the server's lingering cloud life.")
    long cloudMemoryTicks = 600L;
    @ConfigDoc(value = "Ticks the spark of a stopped projectile shows.", impact = "Higher values leave the spark longer.")
    int stopTicks = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
