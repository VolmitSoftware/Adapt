package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.declare.AdaptIds;

/**
 * Swords leading Blocking, first ability: a sword swing at a projectile reaching you sends it back at the shooter, as
 * Mirror Block does, with no shield. Arrows at level 1, tridents from level 2 and fireballs at level 3.
 */
public final class DeflectingEdge extends PairAbility<DeflectingEdge.Config> {
  private static final DataKey<Byte> DEFLECTED = DataKey.adapt("swords-deflected", DataCodecs.BYTE);
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final Set<Id> FIREBALLS = Set.of(Id.minecraft("fireball"), Id.minecraft("small_fireball"));

  private final Map<UUID, Long> swungAt = new ConcurrentHashMap<>();

  public DeflectingEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= getConfig().fireballLevel ? 3 : level >= getConfig().tridentLevel ? 2 : 1, 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    PlayerRef player = e.player();
    if ((action != InteractAction.LEFT_CLICK_AIR && action != InteractAction.LEFT_CLICK_BLOCK) || e.hand() != Hand.MAIN_HAND
        || !SwordsKit.isSword(e.item()) || getActiveLevel(player) <= 0) {
      return;
    }
    swungAt.put(player.uuid(), System.currentTimeMillis());
    ProjectileRef incoming = incoming(player, getActiveLevel(player));
    if (incoming != null) {
      fire(player, null, incoming.location(), false, incoming);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef projectile)
        || getActiveLevel(player) <= 0 || !SwordsKit.isSword(player.inventory().mainHand())
        || System.currentTimeMillis() - swungAt.getOrDefault(player.uuid(), 0L) > getConfig().swingWindowMillis
        || !deflectable(player, projectile, getActiveLevel(player))) {
      return;
    }
    if (fire(player, null, projectile.location(), false, projectile)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    swungAt.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef projectile = context(ProjectileRef.class);
    PlayerRef player = use.player();
    if (projectile == null || !projectile.isValid() || !(projectile.shooter() instanceof LivingRef shooter)) {
      return Outcome.MISSED;
    }
    swungAt.remove(player.uuid());
    Vec3 from = projectile.location().position();
    Vec3 aim = shooter.location().position().add(0D, shooter.height() * 0.6D, 0D).subtract(from);
    if (aim.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    double speed = Math.max(getConfig().minimumSpeed, projectile.velocity().length() * getConfig().speedFactor);
    RangedProjectiles.redirect(projectile, player);
    projectile.setVelocity(aim.normalize().multiply(speed));
    projectile.data().set(DEFLECTED, (byte) 1);
    FidelityKit.bolt(projectile, AdaptIds.EntityStyles.BOLT, Id.adapt("steel_spark"));
    cue(projectile.location(), new FxCue(SwordsPairCues.DEFLECTING_EDGE, FxArgs.builder().vector("direction", aim).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D)
        .particle(Particles.CRIT, 8, 0.2D, 0.2D, 0.2D, 0.2D, 0D));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.INSTANT;
  }

  /** The nearest projectile flying at the player within reach that the level can send back, or null. */
  private @Nullable ProjectileRef incoming(PlayerRef player, int level) {
    Vec3 eye = player.eyeLocation().position();
    double reach = getConfig().reach;
    ProjectileRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef entity : player.world().entitiesIn(Box.around(eye, reach, reach, reach),
        (EntityRef candidate) -> candidate instanceof ProjectileRef)) {
      ProjectileRef projectile = (ProjectileRef) entity;
      Vec3 toward = eye.subtract(projectile.location().position());
      double distance = toward.lengthSquared();
      if (distance < bestDistance && distance <= reach * reach && projectile.velocity().dot(toward) > 0D
          && deflectable(player, projectile, level)) {
        best = projectile;
        bestDistance = distance;
      }
    }
    return best;
  }

  private boolean deflectable(PlayerRef player, ProjectileRef projectile, int level) {
    Id type = projectile.type();
    boolean allowed = ARROWS.contains(type) || (level >= getConfig().tridentLevel && TRIDENT.equals(type))
        || (level >= getConfig().fireballLevel && FIREBALLS.contains(type));
    return allowed && !projectile.isInBlock() && !projectile.data().has(DEFLECTED)
        && projectile.shooter() instanceof LivingRef shooter && !shooter.uuid().equals(player.uuid());
  }

  @ConfigDescription("A sword swing at a projectile reaching you sends it back at the shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from your eyes a projectile can be cut at.", impact = "Higher values make the swing easier to time.")
    double reach = 4D;
    @ConfigDoc(value = "Milliseconds after a swing in which a projectile that hits you is still sent back.", impact = "Higher values forgive late swings.")
    long swingWindowMillis = 250L;
    @ConfigDoc(value = "Level from which tridents can be sent back.", impact = "Lower values open tridents sooner.")
    int tridentLevel = 2;
    @ConfigDoc(value = "Level from which fireballs can be sent back.", impact = "Lower values open fireballs sooner.")
    int fireballLevel = 3;
    @ConfigDoc(value = "Share of the incoming speed the projectile keeps on the way back.", impact = "Higher values send it back faster.")
    double speedFactor = 0.8D;
    @ConfigDoc(value = "Slowest speed a sent back projectile flies at, in blocks per tick.", impact = "Higher values keep slow shots dangerous.")
    double minimumSpeed = 1.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
