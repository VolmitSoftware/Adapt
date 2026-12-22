package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Ranged, second ability: a hit you take puts your next arrow on edge; shot soon after, it flies faster
 * and pins whatever it strikes.
 */
public final class SpookedDraw extends PairAbility<SpookedDraw.Config> {
  private static final int SHOT_TICKS = 40;
  /** How far out from the pinned target's feet, toward the shooter, the pinning shaft stands. */
  private static final double SHAFT_BACK = 0.35D;
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id DIRT = Id.minecraft("dirt");
  private final Map<UUID, Long> spooked = playerState();
  private final Set<UUID> edged = ConcurrentHashMap.newKeySet();

  public SpookedDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null) {
      spooked.put(player.uuid(), System.currentTimeMillis() + byLevel(getConfig().windowMillisByLevel, getActiveLevel(player)));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef arrow = e.projectile();
    if (e.isCancelled() || !(arrow.shooter() instanceof PlayerRef player) || !arrow.type().path().contains("arrow")) {
      return;
    }
    Long until = spooked.get(player.uuid());
    if (until != null && until >= System.currentTimeMillis() && getActiveLevel(player) > 0) {
      fire(player, null, null, false, arrow);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = context(ProjectileRef.class);
    if (arrow == null || spooked.remove(use.player().uuid()) == null || edged.size() >= getConfig().maxArrows) {
      return Outcome.MISSED;
    }
    arrow.setVelocity(arrow.velocity().multiply(getConfig().speedFactor));
    edged.add(arrow.uuid());
    AdaptApi.scheduler().runEntity(arrow, () -> edged.remove(arrow.uuid()), getConfig().flightTicks);
    cue(arrow, new FxCue(HunterPairCues.SPOOKED_SHOT, FxArgs.builder().integer("ticks", SHOT_TICKS).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter
            .particle(Particles.CRIT, 2, 0D, 0D, 0D, 0.05D, 0D)
            .sound(Sounds.ENTITY_ARROW_SHOOT, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !edged.remove(e.damager().uuid())) {
      return;
    }
    Adaptation.ProjectileContext shot = resolveProjectileContext(e);
    if (shot == null) {
      return;
    }
    LivingRef target = shot.target();
    int pinTicks = getConfig().pinTicks;
    AdaptApi.scheduler().runEntity(target, () -> AdaptAttributeService.get().applyTimed(target, getId().toString(), "pin",
        Attributes.MOVEMENT_SPEED, -1D, AttributeOperation.ADD_MULTIPLIED_TOTAL, pinTicks));
    Vec3 flight = new Vec3(e.damager().velocity().x(), 0D, e.damager().velocity().z());
    if (flight.lengthSquared() < 1.0E-6D) {
      Vec3 toward = target.location().position().subtract(shot.attacker().location().position());
      flight = new Vec3(toward.x(), 0D, toward.z());
    }
    Vec3 direction = flight.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flight.normalize();
    Loc ground = GearRigs.floor(target.location());
    FxArgs.Builder args = FxArgs.builder().integer("ticks", pinTicks).vector("direction", direction);
    if (ground != null) {
      args.vector("ground", ground.position());
    }
    PlayerRef shooter = shot.attacker();
    cue(target, new FxCue(HunterPairCues.SPOOKED_PIN, args.build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, shooter,
        (FxEmitter emitter) -> {
          emitter.sound(Sounds.ENTITY_ARROW_HIT, 0.6F, 0.8F).sound(Sounds.BLOCK_TRIPWIRE_ATTACH, 0.4F, 1.0F);
          if (ground == null || emitter.viewerCount() == 0) {
            return;
          }
          Loc base = ground.add(direction.multiply(-SHAFT_BACK));
          BlockStateRef soil = AdaptApi.platform().host().items().blockState(GearRigs.ground(target.location(), DIRT));
          if (soil != null) {
            emitter.particle(Particles.blockCrack(soil), 3, base.x() - target.location().x(), base.y() - target.location().y() + 0.05D,
                base.z() - target.location().z(), 0.1D, 0D);
          }
          GearRigs.pop(this, base, direction, ARROW, 0.6D, pinTicks, FxKind.FUNCTIONAL, shooter, GearRigs.FALLBACK);
        });
  }

  @ConfigDescription("After a hit, your next arrow shot soon flies faster and pins whatever it strikes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after the hit the arrow is on edge at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give you longer to shoot back.")
    long[] windowMillisByLevel = {6000L, 9000L, 12_000L};
    @ConfigDoc(value = "How many times as fast the edged arrow flies.", impact = "Higher values shoot faster and farther.")
    double speedFactor = 1.5D;
    @ConfigDoc(value = "How long a struck target is pinned, in ticks.", impact = "Higher values hold targets in place longer.")
    int pinTicks = 40;
    @ConfigDoc(value = "How long an edged arrow keeps its pin, in ticks.", impact = "Higher values let slow arrows still pin.")
    int flightTicks = 200;
    @ConfigDoc(value = "Edged arrows in flight at once on the server.", impact = "Lower values bound memory.")
    int maxArrows = 256;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9000L, 6000L};
    }
  }
}
