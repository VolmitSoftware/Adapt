package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.ProjectileReturn;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Blocking, second ability: a planted Living Wall is a rift. Projectiles that strike its front come back
 * out at their shooters, and hostile mobs that touch it are sent straight back from it to a safe spot and slowed.
 */
public final class RiftWall extends PairAbility<RiftWall.Config> {
  private static final Id CUE = Id.adapt("rift/rift_wall");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double TRAIL_LENGTH = 6D;
  private static final int SPOT_CANDIDATES = 8;
  /** Entity lookups may match a creature's feet only, so the box is widened by a creature's reach before the exact test. */
  private static final double MOB_MARGIN = 1D;

  private final Map<UUID, Wall> walls = playerState();
  private final Map<UUID, Double> reversed = new ConcurrentHashMap<>();
  private final Subscription listener;

  public RiftWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("purple_stained_glass"));
    requires(LivingWall.ID);
    listener = LivingWall.onWall(new LivingWall.WallListener() {
      @Override
      public void planted(PlayerRef owner, List<BlockRef> glass) {
        plant(owner, glass);
      }

      @Override
      public void lifted(PlayerRef owner, boolean pickedUp) {
        walls.remove(owner.uuid());
      }
    });
  }

  @Override
  public void unregister() {
    listener.cancel();
    walls.clear();
    reversed.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().returnShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().throwByLevel, level), 0), 2);
  }

  private void plant(PlayerRef owner, List<BlockRef> glass) {
    int level = getActiveLevel(owner);
    LivingWall livingWall = owned(LivingWall.ID, LivingWall.class);
    LivingWall.Span span = livingWall == null ? null : livingWall.span(owner.uuid());
    if (level <= 0 || glass.isEmpty() || span == null) {
      walls.remove(owner.uuid());
      return;
    }
    Wall wall = new Wall(owner, List.copyOf(glass), span, level, getConfig().contactReach);
    walls.put(owner.uuid(), wall);
    AdaptApi.scheduler().runAt(wall.center, () -> scan(wall, 0L), 1L);
  }

  /** Every scan interval while the wall stands: throw back what touches it, and draw the shimmer once a second. */
  private void scan(Wall wall, long elapsed) {
    if (walls.get(wall.owner.uuid()) != wall || !wall.owner.isOnline()) {
      return;
    }
    if (elapsed % getConfig().shimmerTicks == 0L) {
      shimmer(wall);
    }
    long now = AdaptApi.clock().tick();
    for (EntityRef entity : wall.center.world().entitiesIn(wall.reach.expand(MOB_MARGIN), (EntityRef candidate) -> candidate instanceof LivingRef
        && !(candidate instanceof PlayerRef) && !candidate.isDead() && candidate.isValid())) {
      LivingRef mob = (LivingRef) entity;
      if (hostile(mob) && wall.reach.overlaps(mob.boundingBox()) && wall.ready(mob.uuid(), now, getConfig().perMobSpacingTicks)
          && !isProtectedFriendly(wall.owner, mob) && TargetRules.harmable(this, wall.owner, mob)) {
        wall.stamp(mob.uuid(), now);
        fire(wall.owner, mob, mob.location(), Mutations.farmed(wall.owner, mob), new Throw(wall, mob));
      }
    }
    long step = getConfig().scanTicks;
    AdaptApi.scheduler().runAt(wall.center, () -> scan(wall, elapsed + step), step);
  }

  private static boolean hostile(LivingRef living) {
    return (living.has(EntityTrait.ENEMY) || living.has(EntityTrait.MONSTER)) && living.tameOwner() == null;
  }

  /** A projectile striking the wall's front goes back out at its shooter; from behind or the side it is left alone. */
  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    BlockRef block = e.hitBlock();
    ProjectileRef shot = e.projectile();
    if (block == null || e.isCancelled() || walls.isEmpty() || reversed.containsKey(shot.uuid())
        || BlockingMirror.reflected(shot)) {
      return;
    }
    Wall wall = wallOf(block);
    if (wall == null || wall.owner.uuid().equals(shot.shooterId()) || shot.velocity().withY(0D).dot(wall.facing) >= 0D
        || !(shot.shooter() instanceof LivingRef shooter) || TargetRules.isAlly(wall.owner, shooter)) {
      return;
    }
    fire(wall.owner, shooter, shot.location(), Mutations.farmed(wall.owner, shooter), new Return(wall, e, block, shooter));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (reversed.isEmpty() || !(e.damager() instanceof ProjectileRef projectile)) {
      return;
    }
    Double share = reversed.get(projectile.uuid());
    if (share != null && projectile.shooter() instanceof PlayerRef shooter && canDamageTarget(shooter, e.entity())) {
      e.setDamage(e.damage() * share);
    }
  }

  private @Nullable Wall wallOf(BlockRef block) {
    for (Wall wall : walls.values()) {
      if (wall.contains(block)) {
        return wall;
      }
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    Return back = context(Return.class);
    if (back != null) {
      return sendBack(use, back);
    }
    Throw away = context(Throw.class);
    return away == null ? Outcome.MISSED : throwBack(use, away);
  }

  private Outcome sendBack(BlockUse use, Return back) {
    ProjectileRef shot = back.hit().projectile();
    double share = byLevel(getConfig().returnShareByLevel, use.level());
    Vec3 out = back.wall().facing;
    Loc exit = Loc.of(shot.location().world(), back.block().center().position()
        .add(out.multiply(getConfig().exitOffset)).withY(shot.location().y()));
    if (!reverse(use.player(), shot, back.shooter(), share, exit)) {
      return Outcome.MISSED;
    }
    back.hit().setCancelled(true);
    Vec3 path = back.shooter().location().position().subtract(exit.position()).normalize().multiply(TRAIL_LENGTH);
    cue(exit, new FxCue(CUE, FxArgs.builder().flag("return", true).number("dx", path.x())
            .number("dy", path.y()).number("dz", path.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> {
          fx.burst(Particles.PORTAL, 6, 0.3D).line(Particles.REVERSE_PORTAL, path.x(), path.y(), path.z(), 6)
              .sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 1.2F);
        });
    return Outcome.QUIET;
  }

  /**
   * Where bolts exist the projectile itself turns around and keeps its owner's flag; elsewhere it is aimed at the
   * shooter.
   */
  private boolean reverse(PlayerRef owner, ProjectileRef shot, LivingRef shooter, double share, Loc exit) {
    if (BoltPort.current().available()) {
      shot.teleport(exit, TeleportCause.PLUGIN);
      if (BoltPort.current().reverse(shot, owner, getConfig().returnSpeedFactor)) {
        UUID id = shot.uuid();
        reversed.put(id, share);
        AdaptApi.scheduler().runAt(owner.location(), () -> reversed.remove(id), getConfig().returnTrackTicks);
        return true;
      }
    }
    return ProjectileReturn.reverse(this, shot, owner, shooter, share, exit, (ProjectileRef copy) -> {
    });
  }

  private Outcome throwBack(BlockUse use, Throw away) {
    Wall wall = away.wall();
    LivingRef mob = away.mob();
    PlayerRef owner = use.player();
    Loc from = mob.location();
    double side = from.position().subtract(wall.center.position()).withY(0D).dot(wall.facing) >= 0D ? 1D : -1D;
    Vec3 back = wall.facing.multiply(side);
    double distance = byLevel(getConfig().throwByLevel, use.level());
    Loc aim = Loc.of(from.world(), from.position().add(back.multiply(distance)));
    for (Loc spot : RiftArrivals.safeSpots(aim, SPOT_CANDIDATES)) {
      if (SafeTeleport.moveEntity(this, owner, mob, spot)) {
        mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
        Vec3 path = spot.position().subtract(from.position());
        cue(from.add(0D, 1D, 0D), new FxCue(CUE, FxArgs.builder().flag("throw", true).number("dx", path.x())
                .number("dy", path.y()).number("dz", path.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
            (FxEmitter fx) -> {
              fx.burst(Particles.PORTAL, 10, 0.4D).line(Particles.REVERSE_PORTAL, path.x(), path.y(), path.z(), 8)
                  .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.1F);
              RiftCues.tearRig(this, from.add(0D, 1D, 0D), back, owner, 2D, 0.8D, 10);
              RiftCues.tearRig(this, spot.add(0D, 1D, 0D), back, owner, 2D, 0.8D, 10);
            });
        return Outcome.QUIET;
      }
    }
    return Outcome.MISSED;
  }

  private void shimmer(Wall wall) {
    cue(wall.center.add(0D, 1D, 0D), new FxCue(CUE, FxArgs.builder().vector("along", wall.along)
            .vector("facing", wall.facing).number("width", wall.width).build()), FxPriority.TRAIL, FxKind.AESTHETIC,
        wall.owner, (FxEmitter fx) -> {
          fx.particle(Particles.PORTAL, 4, 0D, 0D, 0D, wall.width * 0.4D, 0.02D);
        });
  }

  private record Return(Wall wall, ProjectileHitEvent hit, BlockRef block, LivingRef shooter) {
  }

  private record Throw(Wall wall, LivingRef mob) {
  }

  /** One planted wall: its cells, the way it faces and the box a mob must touch to be thrown. */
  private static final class Wall {
    final PlayerRef owner;
    final List<BlockRef> cells;
    final Loc center;
    final Vec3 facing;
    final Vec3 along;
    final double width;
    final Box reach;
    final int level;
    private final Map<UUID, Long> thrown = new ConcurrentHashMap<>();

    Wall(PlayerRef owner, List<BlockRef> cells, LivingWall.Span span, int level, double contactReach) {
      this.owner = owner;
      this.cells = cells;
      this.facing = span.facing();
      this.center = span.center();
      this.along = new Vec3(-facing.z(), 0D, facing.x());
      this.width = span.width();
      this.level = level;
      int minX = Integer.MAX_VALUE;
      int minY = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxY = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;
      for (BlockRef cell : cells) {
        minX = Math.min(minX, cell.x());
        minY = Math.min(minY, cell.y());
        minZ = Math.min(minZ, cell.z());
        maxX = Math.max(maxX, cell.x());
        maxY = Math.max(maxY, cell.y());
        maxZ = Math.max(maxZ, cell.z());
      }
      this.reach = new Box(minX, minY, minZ, maxX + 1D, maxY + 1D, maxZ + 1D).expand(contactReach);
    }

    boolean contains(BlockRef block) {
      for (BlockRef cell : cells) {
        if (cell.x() == block.x() && cell.y() == block.y() && cell.z() == block.z() && cell.world().equals(block.world())) {
          return true;
        }
      }
      return false;
    }

    boolean ready(UUID mob, long now, long spacing) {
      Long last = thrown.get(mob);
      return last == null || now - last >= spacing;
    }

    void stamp(UUID mob, long now) {
      thrown.put(mob, now);
    }
  }

  @ConfigDescription("A planted Living Wall is a rift: projectiles that hit its front go back at their shooters and hostile mobs that touch it are thrown back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a projectile's damage it deals when it hits its shooter, at levels 1, 2 and 3.", impact = "Higher values make returned projectiles hurt more.")
    double[] returnShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "How far a hostile mob that touches the wall is thrown back from it, at levels 1, 2 and 3, in blocks.", impact = "Higher values throw mobs further from the wall.")
    double[] throwByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Ticks before the same mob can be thrown again.", impact = "Lower values let a mob that walks straight back be thrown more often.")
    long perMobSpacingTicks = 40L;
    @ConfigDoc(value = "Speed of a returned projectile as a share of its incoming speed.", impact = "Higher values return projectiles faster.")
    double returnSpeedFactor = 0.9D;
    @ConfigDoc(value = "How far in front of the glass a returned projectile restarts, in blocks.", impact = "Higher values start the return further from the wall.")
    double exitOffset = 0.9D;
    @ConfigDoc(value = "How long a returned projectile keeps its damage share, in ticks.", impact = "Higher values keep the share on shots that fly a long way.")
    long returnTrackTicks = 60L;
    @ConfigDoc(value = "How far from the glass a mob still counts as touching the wall, in blocks.", impact = "Higher values throw mobs standing further off.")
    double contactReach = 0.3D;
    @ConfigDoc(value = "Ticks between checks for mobs touching the wall.", impact = "Lower values react faster and cost more server time.")
    long scanTicks = 5L;
    @ConfigDoc(value = "Ticks between redraws of the wall's shimmer, a multiple of the scan interval.", impact = "Lower values keep the shimmer fuller and send more cues.")
    long shimmerTicks = 20L;
    @ConfigDoc(value = "How long a thrown mob is slowed, in ticks.", impact = "Higher values keep thrown mobs slow for longer.")
    int slowTicks = 40;
    @ConfigDoc(value = "Slowness amplifier on a thrown mob, where 1 is Slowness II.", impact = "Higher values slow thrown mobs harder.")
    int slowAmplifier = 1;
  }
}
