package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Blocking leading Discovery, third ability: press swap-hands with the shield raised to spend experience levels on a
 * ring of cover on the ground. For several seconds every shot that crosses into it from outside stops at its edge;
 * shots from inside leave freely. The ring stays where it rose.
 */
public final class SpentLore extends PairAbility<SpentLore.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id SPECTRAL_ARROW = Id.minecraft("spectral_arrow");
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final Id CLACK = Id.minecraft("block.amethyst_block.hit");
  private static final Id RISE = Id.minecraft("block.enchantment_table.use");
  private static final int PULSE_TICKS = 20;

  private final Map<UUID, Ring> rings = playerState();

  public SpentLore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void unregister() {
    for (Ring ring : rings.values()) {
      ring.stop();
    }
    rings.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.f(byLevel(c.levelCostByLevel, level)), 1);
    statLore(v, Format.f(byLevel(c.radiusByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(c.durationTicksByLevel, level) * 50L, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /** The swap key with the shield raised raises the ring; the swap itself never happens. */
  @Handle(priority = EventPriority.HIGH)
  public void swap(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || getActiveLevel(p) <= 0 || !usable() || !p.isBlocking() || !BlockingShields.held(this, p)) {
      return;
    }
    e.setCancelled(true);
    if (readyToFire(p) && p.level() >= byLevel(getConfig().levelCostByLevel, getActiveLevel(p))) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    int level = use.level();
    int cost = byLevel(c.levelCostByLevel, level);
    if (p.level() < cost) {
      return Outcome.MISSED;
    }
    p.setLevel(p.level() - cost);
    Ring previous = rings.remove(p.uuid());
    if (previous != null) {
      previous.stop();
    }
    int ticks = byLevel(c.durationTicksByLevel, level);
    double radius = byLevel(c.radiusByLevel, level);
    Loc center = p.location();
    Ring ring = new Ring(p, center, radius, ticks);
    rings.put(p.uuid(), ring);
    ring.task = AdaptApi.scheduler().repeatAt(center, () -> guard(ring), 1L, 1L);
    GuardFx.cue(this, center, BlockingDeclarations.CUE_SPENT_LORE, FxArgs.builder().number("radius", radius)
            .integer("ticks", ticks).build(), FxPriority.COMBAT, FxKind.FUNCTIONAL, p,
        (FxEmitter fallback) -> fallback.ring(Particles.ENCHANT, radius, ringPoints(radius), 0.1D).sound(RISE, 0.9F, 1F));
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** One tick of a live ring: stop each shot crossing in from outside, pulse the rim each second, end on time. */
  private void guard(Ring ring) {
    Config c = getConfig();
    ring.age++;
    if (ring.age > ring.ticks) {
      ring.stop();
      rings.remove(ring.owner.uuid(), ring);
      return;
    }
    if (ring.age % PULSE_TICKS == 0) {
      GuardFx.cue(this, ring.center, BlockingDeclarations.CUE_SPENT_LORE, FxArgs.builder().number("radius", ring.radius)
              .flag("pulse", true).build(), FxPriority.AMBIENT, FxKind.FUNCTIONAL, ring.owner,
          (FxEmitter fallback) -> fallback.ring(Particles.ENCHANT, ring.radius, ringPoints(ring.radius), 0.1D)
              .ring(Particles.END_ROD, ring.radius, c.motes, 0.3D));
    }
    double reach = ring.radius + c.scanMargin;
    Vec3 middle = ring.center.position().add(0D, (c.ringHeight - c.ringDepth) * 0.5D, 0D);
    List<EntityRef> near = ring.center.world().entitiesIn(Box.around(middle, reach, (c.ringHeight + c.ringDepth) * 0.5D + c.scanMargin, reach),
        (EntityRef candidate) -> candidate instanceof ProjectileRef);
    int scanned = 0;
    for (EntityRef entity : near) {
      if (scanned++ >= c.maxScanned) {
        return;
      }
      if (entity instanceof ProjectileRef shot && shot.isValid() && !shot.isInBlock() && !ring.stopped.contains(shot.uuid())
          && !c.passingTypes.contains(shot.type().toString()) && crossing(ring, shot)) {
        stop(ring, shot);
      }
    }
  }

  /** A shot whose next position is inside the ring while its shooter stands outside it; your own shots pass. */
  private boolean crossing(Ring ring, ProjectileRef shot) {
    EntityRef shooter = shot.shooter();
    if (ring.owner.uuid().equals(shot.shooterId())) {
      return false;
    }
    if (shooter instanceof PlayerRef other && !canDamageTarget(ring.owner, other)) {
      return false;
    }
    Vec3 from = shooter != null && shooter.location().sameWorld(ring.center)
        ? shooter.location().position() : shot.location().position();
    return !inside(ring, from) && inside(ring, shot.location().position().add(shot.velocity()));
  }

  private boolean inside(Ring ring, Vec3 at) {
    Config c = getConfig();
    Vec3 center = ring.center.position();
    double dx = at.x() - center.x();
    double dz = at.z() - center.z();
    return (dx * dx) + (dz * dz) <= ring.radius * ring.radius && at.y() >= center.y() - c.ringDepth
        && at.y() <= center.y() + c.ringHeight;
  }

  /** Arrows and tridents drop where they are, arrows for no one to pick up; anything else is gone in a puff. */
  private void stop(Ring ring, ProjectileRef shot) {
    ring.stopped.add(shot.uuid());
    Loc at = shot.location();
    boolean drops = ARROW.equals(shot.type()) || SPECTRAL_ARROW.equals(shot.type()) || TRIDENT.equals(shot.type());
    if (drops) {
      if (!TRIDENT.equals(shot.type())) {
        shot.setPickupRule(ArrowPickup.DISALLOWED);
      }
      shot.setVelocity(new Vec3(0D, -getConfig().dropSpeed, 0D));
    } else {
      shot.remove();
    }
    GuardFx.cue(this, at, BlockingDeclarations.CUE_SPENT_LORE, FxArgs.builder().flag("stopped", true).flag("drops", drops)
            .build(), FxPriority.COMBAT, FxKind.AESTHETIC, ring.owner,
        (FxEmitter fallback) -> {
          if (drops) {
            fallback.sound(CLACK, 0.8F, 1.2F);
          } else {
            fallback.particle(Particles.POOF, 6, 0D, 0D, 0D, 0.2D, 0.02D);
          }
        });
  }

  private int ringPoints(double radius) {
    return Math.max(12, (int) Math.round(radius * getConfig().pointsPerBlock));
  }

  private static final class Ring {
    private final PlayerRef owner;
    private final Loc center;
    private final double radius;
    private final int ticks;
    private final Set<UUID> stopped = new HashSet<>();
    private int age;
    private TaskHandle task;

    private Ring(PlayerRef owner, Loc center, double radius, int ticks) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.ticks = ticks;
    }

    private void stop() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Swap hands with the shield raised to spend experience levels on a ring that stops shots from outside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience levels spent on each ring at levels 1, 2 and 3.", impact = "Higher values make each ring dearer.")
    int[] levelCostByLevel = {3, 3, 2};
    @ConfigDoc(value = "Ring radius at levels 1, 2 and 3, in blocks.", impact = "Higher values cover more people.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How long the ring stands at levels 1, 2 and 3, in ticks.", impact = "Higher values give longer cover.")
    int[] durationTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Blocks above the ground the ring reaches.", impact = "Higher values also stop shots from high up.")
    double ringHeight = 8D;
    @ConfigDoc(value = "Blocks below the ground the ring reaches.", impact = "Higher values cover a dip in the ground.")
    double ringDepth = 2D;
    @ConfigDoc(value = "Blocks beyond the ring searched for incoming shots.", impact = "Higher values catch faster shots.")
    double scanMargin = 3D;
    @ConfigDoc(value = "Most shots looked at around one ring each tick.", impact = "Lower values bound the work under heavy fire.")
    int maxScanned = 64;
    @ConfigDoc(value = "Downward speed a stopped arrow or trident drops with, in blocks a tick.", impact = "Higher values drop them faster.")
    double dropSpeed = 0.1D;
    @ConfigDoc(value = "Projectile types the ring lets through, such as thrown pearls.", impact = "Add types the ring should not stop.")
    List<String> passingTypes = List.of("minecraft:ender_pearl", "minecraft:eye_of_ender", "minecraft:fishing_bobber");
    @ConfigDoc(value = "Glyph points drawn per block of ring radius in the plain look.", impact = "Higher values draw a denser ring.")
    double pointsPerBlock = 6D;
    @ConfigDoc(value = "Motes that rise from the ring each second in the plain look.", impact = "Higher values draw more motes.")
    int motes = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{40_000L, 35_000L, 30_000L};
    }
  }
}
