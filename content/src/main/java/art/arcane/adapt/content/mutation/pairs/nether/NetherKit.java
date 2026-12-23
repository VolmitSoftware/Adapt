package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.adaptation.nether.NetherLavaStride;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaSkin;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.Environment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

/** What the abilities Nether leads share: burn and Nether checks, item handouts and the thrown skull lookup. */
public final class NetherKit {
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

  /** Nether heat and a fire ward power offensive skills without requiring the player to take fire damage. */
  static boolean kindled(PlayerRef player) {
    return burning(player) || player.world().environment() == Environment.NETHER
        || player.hasEffect(Id.minecraft("fire_resistance"));
  }

  /** Magma Skin's bonus melee damage at the player's level of it, or at its first level when not learned. */
  static double magmaBonus(PlayerRef player) {
    NetherMagmaSkin magma = magmaSkin();
    return magma == null ? 0D : magma.getBonusDamage(Math.max(1, heldLevel(magma, player)));
  }

  /** How long Magma Skin sets a struck target burning at the player's level of it, at least its first level's. */
  static int magmaFireTicks(PlayerRef player) {
    NetherMagmaSkin magma = magmaSkin();
    return magma == null ? 60 : magma.getBonusFireTicks(Math.max(1, heldLevel(magma, player)));
  }

  /** The player's level of {@code original}, or the level an upgrade that replaced it lends it. */
  static int heldLevel(Adaptation<?> original, PlayerRef player) {
    return Mutations.level(original, (Adaptation<?> held) -> held.getActiveLevel(player));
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
    return ward == null ? 0D : ward.getExplosionReduction(Math.max(1, heldLevel(ward, player)));
  }

  /** Ghast Ward's cut of ghast fireball damage at the player's level of it, at least its first level's. */
  static double wardFireball(PlayerRef player) {
    NetherGhastWard ward = ghastWard();
    return ward == null ? 0D : ward.getGhastProjectileReduction(Math.max(1, heldLevel(ward, player)));
  }

  private static @Nullable NetherGhastWard ghastWard() {
    NetherGhastWard ward = PairAbility.owned(NetherGhastWard.ID, NetherGhastWard.class);
    return ward == null || !ward.isEnabled() ? null : ward;
  }

  /**
   * Whether the player strides over lava right now: on foot on a lava surface with Hellwalker, which
   * carries Lava Walker for a player who mutated Nether.
   */
  static boolean striding(PlayerRef player) {
    if (!NetherLavaStride.canStride(player) || !NetherLavaStride.onLava(player)) {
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

  /** The face a thing moving along {@code velocity} strikes: the side facing back along its strongest axis. */
  static BlockFace struckFace(Vec3 velocity) {
    double ax = Math.abs(velocity.x());
    double ay = Math.abs(velocity.y());
    double az = Math.abs(velocity.z());
    if (ay >= ax && ay >= az) {
      return velocity.y() > 0D ? BlockFace.DOWN : BlockFace.UP;
    }
    if (ax >= az) {
      return velocity.x() > 0D ? BlockFace.WEST : BlockFace.EAST;
    }
    return velocity.z() > 0D ? BlockFace.NORTH : BlockFace.SOUTH;
  }

  /** {@link #give}, with the item flying from {@code from} into the player first where the client draws it. */
  static void giveFlying(PlayerRef player, ItemRef item, Loc from) {
    if (FlyInPort.current().available()) {
      FlyInPort.current().fly(item, from, player, FlyInSpec.SINGLE);
    }
    give(player, item);
  }

  /** Shows a static layer on {@code entity} for {@code ticks}, 0 until hidden; nothing where layers are not drawn. */
  static void layer(EntityRef entity, Id layer, int value, int ticks) {
    if (LayerPort.current().available()) {
      LayerPort.current().show(entity, LayerSpec.of(layer).value(value).forTicks(ticks));
    }
  }

  static void hideLayer(EntityRef entity, Id layer) {
    if (LayerPort.current().available()) {
      LayerPort.current().hide(entity, layer);
    }
  }

  /** A shockwave ring with client knockback preview; false where the platform draws none. */
  static boolean shock(Loc at, double radius, double strength, PlayerRef cause) {
    return ShockPort.current().available() && ShockPort.current().shock(at, new ShockSpec(radius, strength, 8, cause));
  }

  /**
   * Opens a sight-blocking smoke volume of {@code radius} for {@code ticks} drawn as smoke tinted {@code tint}, with
   * {@code accent} playing over it; empty where fields do not exist, and the caller keeps its particles.
   */
  static Optional<Field> smoke(PairAbility<?> ability, Loc at, Id accent, Rgb tint, double radius, int ticks,
                               PlayerRef owner) {
    Optional<Field> field = StealthFx.openSmoke(ability, at, FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, radius)
        .shape(FieldSpec.Shape.SPHERE, radius).lifetimeTicks(ticks).owner(owner).blocksSight(), radius, ticks,
        StealthFx.smokeTint(tint), owner);
    if (field.isPresent()) {
      Fx.cue(ability, at, new FxCue(accent, FxArgs.builder().integer("ticks", ticks).number("radius", radius).build()),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> {
          });
    }
    return field;
  }

  /** How hard a conjured skull hits: the struck creature's damage and Wither, the blast's reach and who it may hurt. */
  public record SkullShot(double directDamage, double blastRadius, int witherAmplifier, int witherTicks,
                          Predicate<LivingRef> blastFilter) {
  }

  /**
   * Launches Wither King's skull from {@code spawn} along {@code dir} with no item spent or dropped, credited to
   * {@code credited} for kills. Its blast breaks no blocks and hurts only creatures {@code shot}'s filter accepts, never
   * the credited player or those protected from them. {@code onImpact} runs on its hit where skulls fly as real thrown
   * entities. Null when nothing could be launched.
   */
  public static @Nullable EntityRef conjureSkull(PairAbility<?> ability, PlayerRef credited, Loc spawn, Vec3 dir,
                                                 SkullShot shot, @Nullable Consumer<NetherSkullToss.Impact> onImpact) {
    return NetherSkullToss.free(ability).launchFree(credited, spawn, dir, shot.directDamage(), shot.blastRadius(),
        shot.witherAmplifier(), shot.witherTicks(), shot.blastFilter(), onImpact);
  }

  /** Where a sear field burns. */
  public sealed interface Zone permits Disc, Line, Chain {
    /** The point the field's pulses run at. */
    Loc anchor();

    /** A box holding every point of the zone. */
    Box bounds();

    boolean contains(Vec3 point);

    /** Points spread over the zone for its look. */
    List<Vec3> marks();
  }

  /** A flat disc of {@code radius} around {@code centre}, reaching from a block below it to two above. */
  public record Disc(Loc centre, double radius) implements Zone {
    @Override
    public Loc anchor() {
      return centre;
    }

    @Override
    public Box bounds() {
      return new Box(centre.x() - radius, centre.y() - 1D, centre.z() - radius, centre.x() + radius, centre.y() + 2D,
          centre.z() + radius);
    }

    @Override
    public boolean contains(Vec3 point) {
      double dx = point.x() - centre.x();
      double dz = point.z() - centre.z();
      return point.y() >= centre.y() - 1D && point.y() <= centre.y() + 2D && (dx * dx) + (dz * dz) <= radius * radius;
    }

    @Override
    public List<Vec3> marks() {
      List<Vec3> marks = new ArrayList<>();
      int count = Math.max(4, (int) Math.ceil(radius * 4D));
      for (int i = 0; i < count; i++) {
        double angle = (Math.PI * 2D * i) / count;
        marks.add(new Vec3(centre.x() + (Math.cos(angle) * radius), centre.y() + 0.1D, centre.z() + (Math.sin(angle) * radius)));
      }
      return marks;
    }
  }

  /** Everything within {@code width} of the segment from {@code from} to {@code to}. */
  public record Line(Loc from, Loc to, double width) implements Zone {
    @Override
    public Loc anchor() {
      return from;
    }

    @Override
    public Box bounds() {
      return new Box(from.x(), from.y(), from.z(), to.x(), to.y(), to.z()).expand(width);
    }

    @Override
    public boolean contains(Vec3 point) {
      return point.distanceToSegment(from.position(), to.position()) <= width;
    }

    @Override
    public List<Vec3> marks() {
      List<Vec3> marks = new ArrayList<>();
      Vec3 start = from.position();
      Vec3 span = to.position().subtract(start);
      int count = Math.max(2, (int) Math.ceil(span.length() * 2D));
      for (int i = 0; i <= count; i++) {
        marks.add(start.add(span.multiply((double) i / count)));
      }
      return marks;
    }
  }

  /** Everything within {@code radius} of any of {@code points}, which share one world. */
  public record Chain(List<Loc> points, double radius) implements Zone {
    public Chain {
      if (points.isEmpty()) {
        throw new IllegalArgumentException("a chain needs at least one point");
      }
      points = List.copyOf(points);
    }

    @Override
    public Loc anchor() {
      return points.get(0);
    }

    @Override
    public Box bounds() {
      Loc first = points.get(0);
      Box box = new Box(first.x(), first.y(), first.z(), first.x(), first.y(), first.z());
      for (Loc point : points) {
        box = new Box(Math.min(box.minX(), point.x()), Math.min(box.minY(), point.y()), Math.min(box.minZ(), point.z()),
            Math.max(box.maxX(), point.x()), Math.max(box.maxY(), point.y()), Math.max(box.maxZ(), point.z()));
      }
      return box.expand(radius);
    }

    @Override
    public boolean contains(Vec3 point) {
      for (Loc at : points) {
        if (at.position().distanceSquared(point) <= radius * radius) {
          return true;
        }
      }
      return false;
    }

    @Override
    public List<Vec3> marks() {
      List<Vec3> marks = new ArrayList<>();
      for (Loc point : points) {
        marks.add(point.position());
      }
      return marks;
    }
  }

  /** A live sear field; {@link #end()} puts it out early. */
  public static final class SearField {
    private final long id;
    private final String key;
    private final Zone zone;
    private volatile @Nullable TaskHandle task;
    private volatile boolean live = true;

    private SearField(long id, String key, Zone zone) {
      this.id = id;
      this.key = key;
      this.zone = zone;
    }

    public Zone zone() {
      return zone;
    }

    public boolean live() {
      return live;
    }

    public void end() {
      live = false;
      SEAR_FIELDS.remove(key, this);
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  private record SearHit(long field, double dps, long atMillis) {
  }

  private static final Map<String, SearField> SEAR_FIELDS = new ConcurrentHashMap<>();
  private static final Map<UUID, SearHit> SEAR_HITS = new ConcurrentHashMap<>();
  private static final AtomicLong SEAR_IDS = new AtomicLong();

  /**
   * Opens a sear field over {@code zone} for {@code ticks}: every {@code periodTicks} each creature in it that
   * {@code filter} accepts and the owner may hurt takes {@code dps} per second as ability damage from the owner. Drawn
   * with particles only; no fire block is ever placed. A new field under the same owner and {@code slot} replaces the
   * old one, and a creature standing in several fields takes only the strongest.
   */
  public static SearField searField(PairAbility<?> ability, PlayerRef owner, String slot, Zone zone, double dps, int ticks,
                                    int periodTicks, Predicate<LivingRef> filter) {
    String key = owner.uuid() + "/" + slot;
    SearField field = new SearField(SEAR_IDS.incrementAndGet(), key, zone);
    SearField replaced = SEAR_FIELDS.put(key, field);
    if (replaced != null) {
      replaced.end();
    }
    int period = Math.max(1, periodTicks);
    AtomicInteger left = new AtomicInteger(Math.max(0, ticks));
    TaskHandle task = AdaptApi.scheduler().repeatAt(zone.anchor(), () -> {
      if (!field.live() || !owner.isOnline() || left.getAndAdd(-period) < period) {
        field.end();
        return;
      }
      sear(ability, owner, field, dps, period, filter);
    }, period, period);
    field.task = task;
    if (!field.live()) {
      task.cancel();
    }
    return field;
  }

  private static void sear(PairAbility<?> ability, PlayerRef owner, SearField field, double dps, int period,
                           Predicate<LivingRef> filter) {
    Zone zone = field.zone();
    long now = System.currentTimeMillis();
    long window = period * 50L;
    for (EntityRef entity : zone.anchor().world().entitiesIn(zone.bounds(),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef living = (LivingRef) entity;
      if (living.uuid().equals(owner.uuid()) || !zone.contains(living.location().position()) || !filter.test(living)
          || ability.isProtectedFriendly(owner, living) || !ability.canDamageTarget(owner, living)) {
        continue;
      }
      SearHit last = SEAR_HITS.get(living.uuid());
      if (last != null && last.field() != field.id && now - last.atMillis() < window && last.dps() >= dps) {
        continue;
      }
      SEAR_HITS.put(living.uuid(), new SearHit(field.id, dps, now));
      AbilityDamage.deal(living, dps * period / 20D, owner);
    }
    for (Vec3 mark : zone.marks()) {
      Fx.now(ability, new Loc(zone.anchor().world(), mark.x(), mark.y(), mark.z()), FxPriority.TRAIL, FxKind.AESTHETIC, owner)
          .particle(Particles.SOUL_FIRE_FLAME, 1, 0.1D, 0.05D, 0.1D, 0.01D, 0D);
    }
  }

  /**
   * Hurts every creature within {@code radius} of {@code at} that {@code filter} accepts and {@code source} may hurt,
   * as ability damage from {@code source}: {@code centreDamage} at the centre falling to {@code edgeShare} of it at the
   * edge, a push of {@code knockback} away from {@code at}, and a sear of {@code searTicks} when above 0. Nothing
   * explodes and no block changes. A player victim takes {@code playerShare} of the damage, no push and no sear.
   * Returns the creatures hurt.
   */
  public static List<LivingRef> blast(PairAbility<?> ability, PlayerRef source, Loc at, double radius, double centreDamage,
                                      double edgeShare, int searTicks, double knockback, double playerShare,
                                      Predicate<LivingRef> filter) {
    List<LivingRef> hit = new ArrayList<>();
    if (radius <= 0D || centreDamage <= 0D) {
      return hit;
    }
    double edge = Math.max(0D, Math.min(1D, edgeShare));
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef living = (LivingRef) entity;
      double distance = living.location().position().distance(at.position());
      if (living.uuid().equals(source.uuid()) || distance > radius || !filter.test(living)
          || ability.isProtectedFriendly(source, living) || !ability.canDamageTarget(source, living)) {
        continue;
      }
      double damage = centreDamage * (1D - ((1D - edge) * (distance / radius)));
      if (living instanceof PlayerRef) {
        damage *= Math.max(0D, playerShare);
        if (damage > 0D) {
          AbilityDamage.deal(living, damage, source);
          hit.add(living);
        }
        continue;
      }
      AbilityDamage.deal(living, damage, source);
      if (knockback > 0D) {
        Vec3 away = living.location().position().subtract(at.position()).withY(0D).normalize().multiply(knockback);
        living.setVelocity(living.velocity().add(away.x(), Math.min(BLAST_LIFT, knockback * BLAST_LIFT), away.z()));
      }
      if (searTicks > 0) {
        NetherBurn.sear(ability, living, BLAST_SEAR_DPS, searTicks, source);
      }
      hit.add(living);
    }
    return hit;
  }

  private static final double BLAST_LIFT = 0.4D;
  private static final double BLAST_SEAR_DPS = 1D;
  private static final int BORE_BLOCKS_PER_TICK = 8;
  private static final Id AIR = Id.minecraft("air");
  private static final Id ANCIENT_DEBRIS = Id.minecraft("ancient_debris");
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};

  /** A running bore; {@link #cancel()} stops it where it is. */
  public static final class BoreJob {
    private final List<BlockRef> cleared = new ArrayList<>();
    private volatile @Nullable TaskHandle task;
    private volatile boolean live = true;

    private BoreJob() {
    }

    /** The blocks cleared so far, in order. */
    public synchronized List<BlockRef> cleared() {
      return List.copyOf(cleared);
    }

    public boolean live() {
      return live;
    }

    public void cancel() {
      live = false;
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }

    private synchronized void add(BlockRef block) {
      cleared.add(block);
    }

    private synchronized int count() {
      return cleared.size();
    }
  }

  /**
   * Clears {@code cells} in order to air with no drops, looking at {@value #BORE_BLOCKS_PER_TICK} blocks a tick,
   * each one the player may break. Ores, ancient debris, containers, placed blocks, blocks {@code eligible} refuses,
   * fluids and blocks touching a fluid stay and go to {@code skipped}, as do cells in unloaded chunks or another
   * region. Each {@code blocksPerDurability} cleared blocks cost {@code tool} 1 durability, written back to the main
   * hand when the main hand holds it; the bore stops before the tool would break. A null tool or a cost of 0 or less
   * costs nothing.
   */
  public static BoreJob bore(PairAbility<?> ability, PlayerRef player, List<BlockRef> cells, Predicate<BlockRef> eligible,
                             @Nullable ItemRef tool, int blocksPerDurability, Consumer<BlockRef> skipped) {
    BoreJob job = new BoreJob();
    if (cells.isEmpty()) {
      job.live = false;
      return job;
    }
    List<BlockRef> queue = List.copyOf(cells);
    AtomicInteger next = new AtomicInteger();
    TaskHandle task = AdaptApi.scheduler().repeatAt(queue.get(0).location(), () -> {
      if (!job.live() || !player.isOnline()) {
        job.cancel();
        return;
      }
      int done = 0;
      while (done < BORE_BLOCKS_PER_TICK && next.get() < queue.size()) {
        BlockRef cell = queue.get(next.getAndIncrement());
        if (cell.isAir()) {
          continue;
        }
        done++;
        if (!boreable(ability, player, cell, eligible)) {
          skipped.accept(cell);
          continue;
        }
        boolean charge = tool != null && blocksPerDurability > 0 && (job.count() + 1) % blocksPerDurability == 0;
        if (charge && !BonusBreaks.canCharge(tool, 1)) {
          job.cancel();
          return;
        }
        cell.setType(AIR, true);
        job.add(cell);
        if (charge) {
          wear(player, tool);
        }
      }
      if (next.get() >= queue.size()) {
        job.cancel();
      }
    }, 1L, 1L);
    job.task = task;
    if (!job.live()) {
      task.cancel();
    }
    return job;
  }

  private static boolean boreable(PairAbility<?> ability, PlayerRef player, BlockRef cell, Predicate<BlockRef> eligible) {
    Loc at = cell.location();
    if (!at.world().isChunkLoaded(at.chunkX(), at.chunkZ())
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(at))
        || cell.isLiquid() || ANCIENT_DEBRIS.equals(cell.type()) || ItemKinds.isOre(cell.state())
        || ItemKinds.isStorage(cell.state()) || !eligible.test(cell)) {
      return false;
    }
    for (BlockFace side : SIDES) {
      if (cell.relative(side).isLiquid()) {
        return false;
      }
    }
    return OwnedPlacements.at(cell) == null && !Mutations.farmed(cell) && ability.canBlockBreak(player, at)
        && ProtectionProbes.attemptBlockBreakProbe(player, cell);
  }

  private static void wear(PlayerRef player, ItemRef tool) {
    if (tool.isUnbreakable() || tool.maxDamage() <= 0) {
      return;
    }
    boolean held = player.inventory().mainHand().isSimilar(tool);
    tool.setDamage(tool.damage() + 1);
    if (held) {
      player.inventory().setMainHand(tool);
    }
  }

  private static final double LAVA_RISE = 0.1D;

  /**
   * Brings the owner's following pet or golem to them when it cannot path there or is out of reach of an owner in lava: it is moved
   * to standing ground, or failing that the lava surface, within {@code withinBlocks} of the owner through
   * {@link SafeTeleport}. A follower in lava afterwards gets its fall turned into a slow rise. Sitting pets and golems
   * that guard, stay home or work are never moved. True when the follower was moved.
   */
  public static boolean lavaFollow(PairAbility<?> ability, PlayerRef owner, MobRef follower, double withinBlocks) {
    if (follower.isDead() || !follower.isValid() || !follower.location().sameWorld(owner.location())
        || !following(owner, follower)) {
      return false;
    }
    boolean moved = false;
    boolean stranded = owner.isInLava() ? !within(owner, follower, withinBlocks) : !follower.pathTo(owner.location(), 1D);
    if (stranded) {
      Loc spot = followSpot(owner, follower, withinBlocks);
      moved = spot != null && SafeTeleport.moveEntity(ability, owner, follower, spot);
    }
    if (follower.isInLava()) {
      Vec3 velocity = follower.velocity();
      follower.setVelocity(velocity.withY(Math.max(velocity.y(), LAVA_RISE)));
    }
    return moved;
  }

  private static boolean following(PlayerRef owner, MobRef follower) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    Optional<GolemHandle> golem = registry.isPresent() ? registry.get().handle(follower) : Optional.empty();
    if (golem.isPresent()) {
      return golem.get().owner().equals(owner.uuid()) && golem.get().mode() == GolemMode.FOLLOW;
    }
    return TamePets.isOwnedPet(follower, owner.uuid()) && !AdaptApi.platform().host().animals().isSitting(follower);
  }

  /** The nearest standing spot beside the owner within {@code radius}, never inside them, else the nearest lava surface, or null. */
  private static @Nullable Loc followSpot(PlayerRef owner, MobRef follower, double radius) {
    Loc centre = owner.location();
    int reach = (int) Math.ceil(Math.max(0D, radius));
    Loc ground = null;
    Loc surface = null;
    double clear = (owner.width() + follower.width()) * 0.5D + 0.2D;
    double groundDistance = Double.MAX_VALUE;
    double surfaceDistance = Double.MAX_VALUE;
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        for (int dy = -reach; dy <= reach; dy++) {
          BlockRef below = centre.world().blockAt(centre.blockX() + dx, centre.blockY() + dy - 1, centre.blockZ() + dz);
          Loc feet = new Loc(centre.world(), below.x() + 0.5D, below.y() + 1D, below.z() + 0.5D);
          double distance = feet.distanceSquared(centre);
          double height = feet.y() - centre.y();
          if (distance > radius * radius || distance - height * height < clear * clear || !RiftBlinkPath.isSafeDestination(feet, follower.height())) {
            continue;
          }
          if (below.isSolid() && distance < groundDistance) {
            ground = feet;
            groundDistance = distance;
          } else if (RiftBlink.LAVA.equals(below.type()) && distance < surfaceDistance) {
            surface = feet;
            surfaceDistance = distance;
          }
        }
      }
    }
    return ground != null ? ground : surface;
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
