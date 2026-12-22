package art.arcane.adapt.content.adaptation.excavation.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationHasteBoost;
import art.arcane.adapt.content.adaptation.excavation.ExcavationHeave;
import art.arcane.adapt.content.adaptation.excavation.ExcavationPlane;
import art.arcane.adapt.content.adaptation.excavation.ExcavationShaft;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.adaptation.excavation.Slams;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;

/**
 * Tunneler, Burrow and Hasty Excavator fused: every soft block dug with a shovel carves the plane around it, or a
 * shaft straight down while sneaking, and digging keeps haste up. Haste needs the block break speed attribute and
 * stays off where the version lacks it. Sneak-right-clicking the ground slams a line of earth forward that throws
 * mobs up, and Grading Stakes level the ground between two corners.
 */
public class Landshaper extends SkillUpgrade<Landshaper.Config> {
  public static final Id ID = Id.adapt("excavation/upgrade/landshaper");

  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int MAX_SLAM_TARGETS = 12;
  private static final double CARRY_REACH = 1.5D;
  private static final int FACE_SIDE = 3;
  private static final Map<String, BiConsumer<PlayerRef, List<BlockRef>>> FACE_DUG = new ConcurrentHashMap<>();
  private static final Map<String, ShaftListener> SHAFT_LISTENERS = new ConcurrentHashMap<>();
  private static final Map<Object, SlamListener> SLAM_LISTENERS = new ConcurrentHashMap<>();
  private static final Map<String, BiPredicate<PlayerRef, BlockRef>> SLAM_REFUSED = new ConcurrentHashMap<>();
  private static final Map<Id, BiPredicate<PlayerRef, BlockRef>> SOFT_SOURCES = new ConcurrentHashMap<>();
  private static final Map<Object, Predicate<PlayerRef>> SHAFT_OVERRIDES = new ConcurrentHashMap<>();
  private static final Map<String, Shape> SHAPES = new ConcurrentHashMap<>();
  private static final Map<Object, WeaponSlam> WEAPON_SLAMS = new ConcurrentHashMap<>();
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final double PROJECTILE_REACH = 24D;

  private final boolean hasteSupported =
      PlatformNeed.usable(ExcavationHasteBoost.NEEDS);
  private final Map<Integer, ExcavationPlane> planes = new ConcurrentHashMap<>();
  private final ExcavationShaft shaft = new ExcavationShaft(this, Landshaper::isSoft, (PlayerRef player, BlockRef dug) -> {
    addStat(player, "excavation.landshaper.blocks-carved", 1);
    xpOn(player, dug, getConfig().xpPerBlock);
    faceDug(player, List.of(dug));
  });
  private final ExcavationHasteBoost haste = new ExcavationHasteBoost(this, playerState(), playerState());
  private final Cooldowns shaftCooldowns = cooldowns();
  private final Cooldowns slamCooldowns = cooldowns();
  private final Map<UUID, Long> slamWindows = playerState();
  private final Map<UUID, BlockRef> swings = playerState();
  private final GradingStakes stakes;

  /** Hears each slam once its targets are heaved. */
  public interface SlamListener {
    void slammed(PlayerRef owner, List<Loc> line, double damage, List<LivingRef> hit);
  }

  /** Hears each sneak shaft as it opens, with the blocks it plans to dig. */
  public interface ShaftListener {
    void opening(PlayerRef p, BlockRef top, List<BlockRef> plan, int ticksPerBlock);
  }

  private record Shape(ToIntFunction<PlayerRef> faceSide, ToIntFunction<PlayerRef> shaftWidth) {
  }

  private record WeaponSlam(Id ability, Predicate<ItemRef> weapon, boolean projectileImpacts) {
  }

  private record Fired(List<LivingRef> hit, boolean durabilityWaived) {
  }

  public Landshaper() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_shovel"));
    stakes = registerTool(new GradingStakes(this));
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    if (getActiveLevel(player.player()) <= 0) {
      AdaptAttributeService.get().removeAll(player.player(), getId().toString());
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getPlaneBlocks(level), 1);
    statLore(v, getShaftDepth(level), 2);
    statLore(v, Format.pc(ExcavationHasteBoost.hasteAmount(level), 0), 3);
    statLore(v, getGradeSide(level) + "x" + getGradeSide(level), 4);
    statLore(v, getGradeHeight(level), 5);
    statLore(v, Format.f(getSlamDamage(level), 1), 6);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getSlamCooldownMillis(level), 1), 7);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    if (BonusBreaks.isActive(p) || ShovelInHand.resolve(p) == null || !isSoft(p, e.block())) {
      return;
    }

    BlockActionContext context = resolveBlockBreakContext(p, e.block().location());
    if (context == null) {
      return;
    }

    if (p.isSneaking()) {
      if (!shaftClaimed(p)) {
        sinkShaft(p, e.block(), context.level());
      }
      return;
    }
    int side = faceSide(p);
    int bonus = side > FACE_SIDE ? (side * side) - 1 : getPlaneBlocks(context.level());
    swings.put(p.uuid(), e.block());
    planes.computeIfAbsent(side / 2, (Integer reach) -> new ExcavationPlane(this, reach, Landshaper::isSoft, this::carved))
        .carve(p, e.block(), bonus, getConfig().durabilityCostPerBlock, (Id type) -> true);
  }

  private void carved(PlayerRef player, List<BlockRef> carved) {
    addStat(player, "excavation.landshaper.blocks-carved", carved.size());
    xpOnBlocks(player, carved, getConfig().xpPerBlock);
    cue(player, MutationCue.WORK);
    List<BlockRef> dug = new ArrayList<>(carved.size() + 1);
    BlockRef swing = swings.remove(player.uuid());
    if (swing != null) {
      dug.add(swing);
    }
    dug.addAll(carved);
    faceDug(player, dug);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef p = e.player();
    if (!hasteSupported || ShovelInHand.resolve(p) == null
        || !ExcavationBlocks.isShovelable(e.block().type())) {
      return;
    }

    BlockActionContext context = resolveInteractContext(p, e.block().location());
    if (context == null) {
      return;
    }

    if (haste.apply(p, e.block(), context.level(), getHasteDurationTicks())) {
      cue(p, MutationCue.BOON);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    BlockRef ground = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || (e.hand() != null && e.hand() != Hand.MAIN_HAND)
        || e.clickedFace() != BlockFace.UP || !e.player().isSneaking() || ground == null) {
      return;
    }
    PlayerRef p = e.player();
    ItemRef hand = p.inventory().mainHand();
    int durability = Math.max(0, getConfig().slamDurability);
    boolean shovel = ShovelInHand.resolve(p) != null;
    if ((!shovel && !weaponSlams(p, hand, ground)) || !BonusBreaks.canCharge(hand, durability)) {
      return;
    }
    BlockActionContext context = resolveInteractContext(p, ground.location());
    if (context == null) {
      return;
    }
    int level = context.level();
    long cooldown = getSlamCooldownMillis(level);
    if (!slamCooldowns.isReady(p.uuid(), cooldown)) {
      if (shovel && slamRefused(p, ground)) {
        e.setCancelled(true);
      }
      return;
    }
    markSlam(p, cooldown);
    e.setCancelled(true);
    Fired fired = fire(p, p.location(), facing(p), Math.max(1, getConfig().slamLength), level, 1D, hand);
    if (!fired.durabilityWaived()) {
      damageHand(p, durability);
    }
  }

  /**
   * Lets holders of {@code ability} slam with a weapon {@code weapon} accepts: a sneak-right-click on a top face, or
   * with {@code projectileImpacts} a fully drawn arrow or a thrown trident landing on top of a natural block within 24
   * blocks, heading where it flew. Landshaper's level and cooldown apply; a held weapon pays the slam's durability.
   */
  public static Subscription weaponSlam(Id ability, Predicate<ItemRef> weapon, boolean projectileImpacts) {
    WeaponSlam slam = new WeaponSlam(ability, weapon, projectileImpacts);
    Object key = new Object();
    WEAPON_SLAMS.put(key, slam);
    return () -> WEAPON_SLAMS.remove(key, slam);
  }

  /** Whether {@code hand} slams for {@code p} through a weapon slam; vanilla stripping and scraping win. */
  private static boolean weaponSlams(PlayerRef p, ItemRef hand, BlockRef ground) {
    if (hand == null || hand.isEmpty() || (ItemKinds.isAxe(hand) && axeWorks(ground.type()))) {
      return false;
    }
    for (WeaponSlam slam : WEAPON_SLAMS.values()) {
      if (slam.weapon().test(hand) && holds(p, slam.ability())) {
        return true;
      }
    }
    return false;
  }

  /** Blocks an axe strips or scrapes on use. */
  static boolean axeWorks(Id block) {
    String path = block.path();
    return path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_stem") || path.endsWith("_hyphae")
        || path.equals("bamboo_block") || path.contains("copper");
  }

  private static boolean holds(PlayerRef p, Id ability) {
    return AdaptApi.content().adaptation(ability).map((Adaptation<?> held) ->
        held.getActiveLevel(p) > 0).orElse(false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    BlockRef ground = e.hitBlock();
    ProjectileRef projectile = e.projectile();
    if (ground == null || e.hitFace() != BlockFace.UP || !(projectile.shooter() instanceof PlayerRef p)
        || !(projectile.isCritical() || TRIDENT.equals(projectile.type())) || XpProvenance.isPlayerPlaced(ground)
        || !p.isOnline() || !AdaptApi.scheduler().owns(p) || !p.world().uid().equals(ground.world().uid())
        || p.location().position().distanceSquared(ground.center().position()) > PROJECTILE_REACH * PROJECTILE_REACH) {
      return;
    }
    boolean held = false;
    for (WeaponSlam slam : WEAPON_SLAMS.values()) {
      if (slam.projectileImpacts() && holds(p, slam.ability())) {
        held = true;
        break;
      }
    }
    BlockActionContext context = held ? resolveInteractContext(p, ground.location()) : null;
    if (context == null) {
      return;
    }
    long cooldown = getSlamCooldownMillis(context.level());
    Vec3 flat = projectile.velocity().withY(0D);
    if (!slamCooldowns.isReady(p.uuid(), cooldown) || flat.lengthSquared() < 1.0E-6D) {
      return;
    }
    markSlam(p, cooldown);
    fire(p, ground.center().add(0D, 0.5D, 0D), flat.normalize(), Math.max(1, getConfig().slamLength), context.level(), 1D,
        null);
  }

  /**
   * A slam whose origin follows {@code origin} for {@code ticks}: one cooldown and durability charge, each target hit
   * once under a shared {@code maxTargets} cap with Landshaper damage plus {@code bonusDamage}, one slam published
   * per advance. It stops at a wall, a liquid or a drop of more than 3, and, while the player rides along with the
   * origin, where {@link RiftBlink#admitPredicted} refuses their next step. False when the player lacks Landshaper, it
   * is cooling down or the held item cannot pay.
   */
  public boolean rollingSlam(PlayerRef player, Supplier<Loc> origin, Vec3 direction, int ticks, int maxTargets,
                             ToDoubleFunction<LivingRef> bonusDamage) {
    int level = getActiveLevel(player);
    long cooldown = getSlamCooldownMillis(level);
    ItemRef hand = player.inventory().mainHand();
    int durability = Math.max(0, getConfig().slamDurability);
    Vec3 flat = direction.withY(0D);
    if (level <= 0 || ticks <= 0 || !slamCooldowns.isReady(player.uuid(), cooldown)
        || !BonusBreaks.canCharge(hand, durability)) {
      return false;
    }
    Vec3 heading = flat.lengthSquared() < 1.0E-6D ? facing(player) : flat.normalize();
    markSlam(player, cooldown);
    damageHand(player, durability);
    Set<UUID> struck = ConcurrentHashMap.newKeySet();
    int[] left = {ticks};
    TaskHandle[] task = new TaskHandle[1];
    task[0] = AdaptApi.scheduler().repeatEntity(player, () -> {
      Loc at = origin.get();
      if (left[0]-- <= 0 || !player.isOnline() || at == null || blocked(at, heading)
          || carryRefused(player, at, heading)) {
        if (task[0] != null) {
          task[0].cancel();
        }
        return;
      }
      advance(player, at, heading, level, Math.max(0, maxTargets), struck, bonusDamage);
    }, 0L, 1L, () -> {
    });
    return true;
  }

  /** True when the player travels with the slam origin and the next step would take them somewhere they may not go. */
  boolean carryRefused(PlayerRef player, Loc at, Vec3 heading) {
    Loc body = player.location();
    if (!body.sameWorld(at) || body.position().distanceSquared(at.position()) > CARRY_REACH * CARRY_REACH) {
      return false;
    }
    return RiftBlink.admitPredicted(this, player, body, body.add(heading.x(), 0D, heading.z())) == null;
  }

  private void advance(PlayerRef player, Loc at, Vec3 heading, int level, int cap, Set<UUID> struck,
                       ToDoubleFunction<LivingRef> bonusDamage) {
    long id = Slams.nextId();
    double damage = getSlamDamage(level);
    Vec3 push = heading.multiply(getConfig().slamPush).withY(getConfig().slamLift);
    List<LivingRef> heaved = new ArrayList<>();
    for (LivingRef target : targets(player, at, heading, 1D, getConfig().slamWidth, MAX_SLAM_TARGETS)) {
      if (struck.size() >= cap || !struck.add(target.uuid())) {
        continue;
      }
      Slams.Pending pending = Slams.shape(player, id, level, null, damage + bonusDamage.applyAsDouble(target), target);
      if (ExcavationHeave.heave(player, target, pending.damage(), pending.pushes() ? push : Vec3.ZERO, SLOWNESS,
          getConfig().slamSlowTicks, getConfig().slamSlowAmplifier)) {
        heaved.add(target);
      }
    }
    xpOnMobs(player, heaved, getConfig().slamXpPerMob);
    Slams.publish(new Slams.Slam(player, id, at, heading, 1, getConfig().slamWidth, level, damage, List.copyOf(heaved),
        null));
  }

  /** A wall or liquid one step ahead, or a drop of more than 3 under the next step. */
  static boolean blocked(Loc at, Vec3 heading) {
    WorldRef world = at.world();
    Loc next = at.add(heading.x(), 0D, heading.z());
    BlockRef feet = world.blockAt(next.blockX(), next.blockY(), next.blockZ());
    if (feet.isLiquid() || feet.isSolid() || world.blockAt(at.blockX(), at.blockY(), at.blockZ()).isLiquid()) {
      return true;
    }
    for (int drop = 1; drop <= 4; drop++) {
      BlockRef below = world.blockAt(next.blockX(), next.blockY() - drop, next.blockZ());
      if (below.isLiquid()) {
        return true;
      }
      if (!below.isAir() && !below.isReplaceable()) {
        return false;
      }
    }
    return true;
  }

  private boolean slamRefused(PlayerRef p, BlockRef ground) {
    for (BiPredicate<PlayerRef, BlockRef> handler : SLAM_REFUSED.values()) {
      if (handler.test(p, ground)) {
        return true;
      }
    }
    return false;
  }

  private void markSlam(PlayerRef p, long cooldown) {
    slamCooldowns.mark(p.uuid(), cooldown);
    slamWindows.put(p.uuid(), cooldown);
  }

  private static Vec3 facing(PlayerRef p) {
    double yaw = Math.toRadians(p.location().yaw());
    return new Vec3(-Math.sin(yaw), 0D, Math.cos(yaw));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef p = e.player();
    if (!BonusBreaks.isActive(p) || !stakes.collects(p, e.block())) {
      return;
    }
    List<ItemRef> collected = new ArrayList<>(e.items().size());
    for (ItemEntityRef item : e.items()) {
      collected.add(item.item());
      item.remove();
    }
    e.items().clear();
    BuildPayment.give(p, collected);
  }

  /**
   * One slam line: each target is shaped by {@link Slams#modifier}, heaved, and the finished slam goes to the slam
   * listeners and {@link Slams#route}.
   */
  private Fired fire(PlayerRef p, Loc from, Vec3 direction, int length, int level, double damageMultiplier,
                     @Nullable ItemRef weapon) {
    long id = Slams.nextId();
    double damage = getSlamDamage(level) * Math.max(0D, damageMultiplier);
    Vec3 push = direction.multiply(getConfig().slamPush).withY(getConfig().slamLift);
    List<LivingRef> heaved = new ArrayList<>();
    boolean waived = false;
    for (LivingRef target : targets(p, from, direction, length, getConfig().slamWidth, MAX_SLAM_TARGETS)) {
      Slams.Pending pending = Slams.shape(p, id, level, weapon, damage, target);
      waived |= pending.durabilityWaived();
      if (ExcavationHeave.heave(p, target, pending.damage(), pending.pushes() ? push : Vec3.ZERO, SLOWNESS,
          getConfig().slamSlowTicks, getConfig().slamSlowAmplifier)) {
        heaved.add(target);
      }
    }

    slamFx(p, from.world(), from, direction, length);
    cue(p, MutationCue.FIGHT);
    addStat(p, "excavation.landshaper.slams", 1);
    xpOnMobs(p, heaved, getConfig().slamXpPerMob);
    List<LivingRef> hit = List.copyOf(heaved);
    List<Loc> line = new ArrayList<>(length);
    for (int step = 1; step <= length; step++) {
      line.add(from.add(direction.x() * step, 0D, direction.z() * step));
    }
    for (SlamListener listener : SLAM_LISTENERS.values()) {
      listener.slammed(p, List.copyOf(line), damage, hit);
    }
    Slams.publish(new Slams.Slam(p, id, from, direction, length, getConfig().slamWidth, level, damage, hit, weapon));
    return new Fired(hit, waived);
  }

  /** Living targets on a slam line that pass the slam's target rules and belong to this thread, up to {@code cap}. */
  public List<LivingRef> targets(PlayerRef p, Loc from, Vec3 direction, double length, double halfWidth, int cap) {
    Vec3 start = from.position();
    Vec3 middle = start.add(direction.multiply(length / 2D));
    double reach = (length / 2D) + halfWidth;
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : from.world().nearbyEntities(middle, reach, getConfig().slamHeight, reach)) {
      if (found.size() >= cap) {
        break;
      }
      if (entity instanceof LivingRef target && !target.uuid().equals(p.uuid())
          && onLine(start, direction, length, halfWidth, getConfig().slamHeight, target.location().position())
          && slamTarget(p, target) && AdaptApi.scheduler().owns(target)) {
        found.add(target);
      }
    }
    return found;
  }

  static boolean onLine(Vec3 start, Vec3 direction, double length, double halfWidth, double height, Vec3 at) {
    double dx = at.x() - start.x();
    double dz = at.z() - start.z();
    double along = (dx * direction.x()) + (dz * direction.z());
    double across = Math.abs((dx * direction.z()) - (dz * direction.x()));
    return along >= 0D && along <= length + 0.5D && across <= halfWidth && Math.abs(at.y() - start.y()) <= height;
  }

  /**
   * Fires the slam line from {@code origin} at the player's Landshaper level; marks the cooldown unless
   * {@code ignoreCooldown}. False when the player lacks Landshaper or, without {@code ignoreCooldown}, it is cooling.
   */
  public boolean slamFrom(PlayerRef player, Loc origin, Vec3 direction, int length, double damageMultiplier,
                          boolean ignoreCooldown) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    if (!ignoreCooldown) {
      long cooldown = getSlamCooldownMillis(level);
      if (!slamCooldowns.isReady(player.uuid(), cooldown)) {
        return false;
      }
      markSlam(player, cooldown);
    }
    Vec3 flat = direction.withY(0D);
    Vec3 heading = flat.lengthSquared() < 1.0E-6D ? facing(player) : flat.normalize();
    fire(player, origin, heading, Math.max(1, length), level, damageMultiplier, null);
    return true;
  }

  /** Landshaper's slam fired at {@code at} along the player's facing at {@code level}; no cooldown or durability. */
  public void slamAt(PlayerRef player, Loc at, int level) {
    if (level > 0) {
      fire(player, at, facing(player), Math.max(1, getConfig().slamLength), level, 1D, null);
    }
  }

  /** Slam damage at the player's Landshaper level; 0 without Landshaper. */
  public double slamDamage(PlayerRef player) {
    int level = getActiveLevel(player);
    return level > 0 ? getSlamDamage(level) : 0D;
  }

  /** Milliseconds left on the player's slam cooldown, 0 when ready. */
  public long slamRemaining(UUID player) {
    Long window = slamWindows.get(player);
    return window == null ? 0L : slamCooldowns.remaining(player, window);
  }

  /**
   * Takes {@code millis} off the remaining slam cooldown, never leaving it ready sooner than {@code floorMillis} after
   * the slam was cast; nothing when ready.
   */
  public void shortenSlam(UUID player, long millis, long floorMillis) {
    Long window = slamWindows.get(player);
    if (window == null || millis <= 0L) {
      return;
    }
    long cut = slamCut(window, slamCooldowns.remaining(player, window), millis, floorMillis);
    if (cut > 0L) {
      slamCooldowns.shorten(player, window, cut);
    }
  }

  /** How much of {@code millis} may come off a {@code window} cooldown with {@code remaining} left and a floor. */
  static long slamCut(long window, long remaining, long millis, long floorMillis) {
    if (remaining <= 0L) {
      return 0L;
    }
    long elapsed = window - remaining;
    long keep = Math.max(0L, floorMillis - elapsed);
    return Math.max(0L, Math.min(millis, remaining - keep));
  }

  /** Hears every slam until the subscription is cancelled. */
  public static Subscription onSlam(SlamListener listener) {
    Object key = new Object();
    SLAM_LISTENERS.put(key, listener);
    return () -> SLAM_LISTENERS.remove(key, listener);
  }

  /**
   * Offered each top-face shovel slam click refused only by the cooldown; a handler that returns true takes the
   * click, which is cancelled, and fires through {@link #slamFrom} itself.
   */
  public static Subscription onSlamRefused(String key, BiPredicate<PlayerRef, BlockRef> handler) {
    SLAM_REFUSED.put(key, handler);
    return () -> SLAM_REFUSED.remove(key, handler);
  }

  /** Landshaper's natural soft-ground list. */
  public static boolean isSoft(Id blockType) {
    return ExcavationBlocks.isShovelable(blockType);
  }

  /** The natural list, a soft provider in {@link ExcavationBlocks#softFor}, or a source {@link #registerSoft} added. */
  public static boolean isSoft(PlayerRef player, BlockRef block) {
    if (ExcavationBlocks.softFor(player, block.type())) {
      return true;
    }
    for (BiPredicate<PlayerRef, BlockRef> source : SOFT_SOURCES.values()) {
      if (source.test(player, block)) {
        return true;
      }
    }
    return false;
  }

  /** An extra soft-block source Landshaper's plane and shaft read; a second call under {@code key} replaces it. */
  public static void registerSoft(Id key, BiPredicate<PlayerRef, BlockRef> soft) {
    SOFT_SOURCES.put(key, soft);
  }

  /** Hears each face or shaft dig after it breaks: the swing block first, then the bonus blocks. */
  public static Subscription onFaceDug(String key, BiConsumer<PlayerRef, List<BlockRef>> carved) {
    FACE_DUG.put(key, carved);
    return () -> FACE_DUG.remove(key, carved);
  }

  private static void faceDug(PlayerRef player, List<BlockRef> dug) {
    for (BiConsumer<PlayerRef, List<BlockRef>> listener : FACE_DUG.values()) {
      listener.accept(player, dug);
    }
  }

  /** Hears each sneak shaft as it opens. */
  public static Subscription onShaft(String key, ShaftListener listener) {
    SHAFT_LISTENERS.put(key, listener);
    return () -> SHAFT_LISTENERS.remove(key, listener);
  }

  /** Consulted before the sneak shaft digs; a claim that returns true cancels the shaft. */
  public static Subscription shaftOverride(Predicate<PlayerRef> claim) {
    Object key = new Object();
    SHAFT_OVERRIDES.put(key, claim);
    return () -> SHAFT_OVERRIDES.remove(key, claim);
  }

  private static boolean shaftClaimed(PlayerRef player) {
    for (Predicate<PlayerRef> claim : SHAFT_OVERRIDES.values()) {
      if (claim.test(player)) {
        return true;
      }
    }
    return false;
  }

  /** Widens the face side and shaft width for a player while active; the largest override wins. */
  public static Subscription shapeOverride(String key, ToIntFunction<PlayerRef> faceSide,
                                           ToIntFunction<PlayerRef> shaftWidth) {
    Shape shape = new Shape(faceSide, shaftWidth);
    SHAPES.put(key, shape);
    return () -> SHAPES.remove(key, shape);
  }

  /** The face side a player digs, 3 unless a {@link #shapeOverride} widens it; always odd. */
  public static int faceSide(PlayerRef player) {
    int side = FACE_SIDE;
    for (Shape shape : SHAPES.values()) {
      side = Math.max(side, shape.faceSide().applyAsInt(player));
    }
    return side % 2 == 0 ? side + 1 : side;
  }

  /** The shaft width a player digs, 1 unless a {@link #shapeOverride} widens it; always odd. */
  public static int shaftWidth(PlayerRef player) {
    int width = 1;
    for (Shape shape : SHAPES.values()) {
      width = Math.max(width, shape.shaftWidth().applyAsInt(player));
    }
    return width % 2 == 0 ? width + 1 : width;
  }

  private boolean slamTarget(PlayerRef p, LivingRef target) {
    if (isProtectedFriendly(p, target)) {
      return false;
    }
    if (target instanceof PlayerRef victim) {
      return canPVP(p, victim.location());
    }
    return ExcavationEarthMover.isEarthMoverTarget(target) && AdaptationDamageTargets.allows(target, false)
        && canPVE(p, target);
  }

  private void slamFx(PlayerRef p, WorldRef world, Loc from, Vec3 direction, int length) {
    BlockRef under = world.blockAt(from.blockX(), from.blockY() - 1, from.blockZ());
    Id ground = under.isAir() ? Id.minecraft("dirt") : under.type();
    ExcavationFidelity.cue(this, from, "landshaper_slam", FxArgs.builder().vector("direction", direction)
            .integer("length", length).id("block", ground).integer("ticks", slamTicks(length)).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          for (int step = 1; step <= length; step++) {
            Loc at = from.add(direction.x() * step, 0D, direction.z() * step);
            BlockRef below = world.blockAt(at.blockX(), at.blockY() - 1, at.blockZ());
            if (!below.isAir()) {
              fx.particle(Particles.blockCrack(below.state()), 8, direction.x() * step, 0.1D, direction.z() * step, 0.4D,
                  0.05D);
            }
          }
          fx.sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1.0F, 0.6F);
        });
  }

  /** Ticks a slam's cue runs: one per step of its crack, then the last ridge settling. */
  static int slamTicks(int length) {
    return length + 8;
  }

  /** Pays for the natural ground a grade dug and reports how its batch ended. */
  void gradeDone(PlayerRef p, List<BlockRef> dug, BuildResult.Stop stop, int broken, int placed) {
    if (!dug.isEmpty()) {
      xpOnBlocks(p, dug, getConfig().xpPerBlock);
      addStat(p, "excavation.landshaper.blocks-graded", dug.size());
      cue(p, MutationCue.WORK);
    }
    String message = switch (stop) {
      case NO_ITEMS -> TextFormat.RED + Text.key("adapt.tool.excavation.grading_stakes.no_fill").resolve();
      case TOOL_WORN -> TextFormat.RED + Text.key("adapt.tool.excavation.grading_stakes.worn").resolve();
      case PROTECTED, OUT_OF_REACH -> TextFormat.RED + Text.key("adapt.tool.excavation.grading_stakes.protected").resolve();
      default -> TextFormat.GRAY + Text.key("adapt.tool.excavation.grading_stakes.done").withMarkup("dug", String.valueOf(broken)).withMarkup("filled", String.valueOf(placed)).resolve();
    };
    HudStatus.show(p, message);
  }

  void gradeFx(PlayerRef p, WorldRef world, int minX, int maxX, int minZ, int maxZ, int height, Id block) {
    Loc center = new Loc(world, (minX + maxX + 1) * 0.5D, height + 1.05D, (minZ + maxZ + 1) * 0.5D);
    BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
    ExcavationFidelity.cue(this, center, "grade_settle", FxArgs.builder().number("hx", (maxX - minX + 1) * 0.5D)
            .number("hz", (maxZ - minZ + 1) * 0.5D).id("block", block).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
          if (state != null) {
            for (int[] corner : new int[][]{{minX, minZ}, {maxX, minZ}, {minX, maxZ}, {maxX, maxZ}}) {
              fx.particle(Particles.blockCrack(state), 6, corner[0] + 0.5D - center.x(), 0.25D, corner[1] + 0.5D - center.z(),
                  0.1D, 0.02D);
            }
          }
          fx.sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.8F);
        });
  }

  private void sinkShaft(PlayerRef p, BlockRef dug, int level) {
    long cooldownMillis = (long) getConfig().shaftCooldownMillis;
    if (!shaftCooldowns.isReady(p.uuid(), cooldownMillis)) {
      return;
    }

    int depth = getShaftDepth(level);
    List<BlockRef> plan = shaft.plan(p, dug.relative(BlockFace.DOWN), depth, getConfig().safeFloorMargin);
    if (plan.isEmpty()) {
      return;
    }
    List<List<BlockRef>> sides = sideColumns(p, dug, depth);
    int blocks = plan.size();
    for (List<BlockRef> column : sides) {
      blocks += column.size();
    }

    int cost = getConfig().durabilityCostPerBlock;
    ItemRef hand = p.inventory().mainHand();
    if (!ExcavationShaft.canApplyDurability(hand, blocks * cost)) {
      return;
    }

    shaftCooldowns.mark(p.uuid(), cooldownMillis);
    BlockStateRef floorData = plan.get(plan.size() - 1).state();
    int ticksPerBlock = Math.max(1, getConfig().ticksPerBlock);
    for (ShaftListener listener : SHAFT_LISTENERS.values()) {
      listener.opening(p, dug, List.copyOf(plan), ticksPerBlock);
    }
    AdaptApi.scheduler().runEntity(p, () -> {
      if (shaft.dig(p, plan.get(0), 1.1F, cost)) {
        shaft.schedule(p, plan, floorData, ticksPerBlock, cost);
      }
    }, 1);
    for (List<BlockRef> column : sides) {
      for (int i = 0; i < column.size(); i++) {
        BlockRef block = column.get(i);
        AdaptApi.scheduler().runEntity(p, () -> shaft.dig(p, block, 1.1F, cost), 1L + ((long) i * ticksPerBlock));
      }
    }
    cue(p, MutationCue.WORK);
    LingeringSound lingering = linger(p);
    AdaptApi.scheduler().runEntity(p, lingering::stop, 1 + ((plan.size() + 1) * ticksPerBlock));
  }

  /** The extra columns of a widened shaft around the dug block, each planned from the dug block's level down. */
  private List<List<BlockRef>> sideColumns(PlayerRef p, BlockRef dug, int depth) {
    int half = shaftWidth(p) / 2;
    List<List<BlockRef>> columns = new ArrayList<>();
    for (int dx = -half; dx <= half; dx++) {
      for (int dz = -half; dz <= half; dz++) {
        if (dx == 0 && dz == 0) {
          continue;
        }
        List<BlockRef> column = shaft.plan(p, dug.relative(dx, 0, dz), depth + 1, getConfig().safeFloorMargin);
        if (!column.isEmpty()) {
          columns.add(column);
        }
      }
    }
    return columns;
  }

  int getPlaneBlocks(int level) {
    return Math.max(1, Math.min(8, getConfig().planeBlocksBase + (level * getConfig().planeBlocksPerLevel)));
  }

  int getShaftDepth(int level) {
    return Math.max(2, getConfig().shaftDepthBase + (level * getConfig().shaftDepthPerLevel));
  }

  int getGradeSide(int level) {
    return Math.max(1, getConfig().gradeSideBase + (level * getConfig().gradeSidePerLevel));
  }

  int getGradeHeight(int level) {
    return Math.max(1, (int) Math.floor(getConfig().gradeHeightAtFirstLevel
        + ((Math.max(1, level) - 1) * getConfig().gradeHeightPerLevel)));
  }

  double getSlamDamage(int level) {
    return Math.max(0D, getConfig().slamDamageBase + (level * getConfig().slamDamagePerLevel));
  }

  long getSlamCooldownMillis(int level) {
    return Math.max(500L, (long) (getConfig().slamCooldownMillisBase - (level * getConfig().slamCooldownMillisPerLevel)));
  }

  private int getHasteDurationTicks() {
    return Math.max(40, Math.min(20 * 30, getConfig().hasteDurationTicks));
  }

  @ConfigDescription("Dig a plane of soft ground at once, or a shaft down while sneaking, with haste while you dig; slam the ground and level it with Grading Stakes.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Blocks carved around each dug block before level scaling.", impact = "Higher values clear more of the plane at low levels; the plane holds at most 8.")
    int planeBlocksBase = 2;
    @ConfigDoc(value = "Plane blocks added per level.", impact = "Higher values reward higher levels more.")
    int planeBlocksPerLevel = 2;
    @ConfigDoc(value = "Shaft depth in blocks before level scaling.", impact = "Higher values dig deeper shafts at every level.")
    int shaftDepthBase = 4;
    @ConfigDoc(value = "Shaft depth added per level, in blocks.", impact = "Higher values reward higher levels more.")
    int shaftDepthPerLevel = 4;
    @ConfigDoc(value = "Time between two shafts, in milliseconds.", impact = "Lower values allow more frequent shafts.")
    double shaftCooldownMillis = 6000;
    @ConfigDoc(value = "Ticks between two shaft blocks.", impact = "Higher values dig the shaft more slowly.")
    int ticksPerBlock = 2;
    @ConfigDoc(value = "Blocks above the world floor where shafts stop.", impact = "Higher values keep shafts farther from the bottom of the world.")
    int safeFloorMargin = 1;
    @ConfigDoc(value = "Shovel durability spent on each extra block.", impact = "Higher values wear the shovel faster.")
    int durabilityCostPerBlock = 1;
    @ConfigDoc(value = "How long haste lasts after each dig, in ticks.", impact = "Higher values keep haste through slower digs; clamped between 40 and 600.")
    int hasteDurationTicks = 100;
    @ConfigDoc(value = "Skill XP for each extra block carved.", impact = "Higher values reward carving more.")
    double xpPerBlock = 1.5;
    @ConfigDoc(value = "Side of the area Grading Stakes level, in blocks, before level scaling.", impact = "Higher values level larger areas at every level.")
    int gradeSideBase = 4;
    @ConfigDoc(value = "Side added to the graded area per level, in blocks.", impact = "Higher values reward higher levels more.")
    int gradeSidePerLevel = 4;
    @ConfigDoc(value = "Most blocks the ground is raised or lowered at level 1.", impact = "Higher values cut and fill deeper at every level.")
    double gradeHeightAtFirstLevel = 3;
    @ConfigDoc(value = "Height change added per level after the first, rounded down.", impact = "Higher values reward higher levels more.")
    double gradeHeightPerLevel = 2.5;
    @ConfigDoc(value = "Ticks the outline shows before the ground is levelled.", impact = "Higher values give more time to pull the stakes.")
    int gradePreviewTicks = 60;
    @ConfigDoc(value = "Blocks dug or filled per tick while grading.", impact = "Higher values grade faster but cost more block updates per tick.")
    int gradeBlocksPerTick = 8;
    @ConfigDoc(value = "Most blocks one grade digs and fills together.", impact = "Higher values allow deeper grades of the largest areas.")
    int gradeMaxBlocks = 2048;
    @ConfigDoc(value = "Length of the slam line in blocks.", impact = "Higher values reach mobs farther ahead.")
    int slamLength = 6;
    @ConfigDoc(value = "Blocks to either side of the slam line that are still hit.", impact = "Higher values make the line wider.")
    double slamWidth = 1.25;
    @ConfigDoc(value = "Blocks above or below you that the slam still hits.", impact = "Higher values hit mobs on steeper ground.")
    double slamHeight = 2;
    @ConfigDoc(value = "Slam damage before level scaling.", impact = "Higher values hit harder at every level.")
    double slamDamageBase = 1;
    @ConfigDoc(value = "Slam damage added per level.", impact = "Higher values reward higher levels more.")
    double slamDamagePerLevel = 2;
    @ConfigDoc(value = "Time between slams before level scaling, in milliseconds.", impact = "Lower values allow more frequent slams.")
    double slamCooldownMillisBase = 12000;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values shorten the cooldown more at higher levels.")
    double slamCooldownMillisPerLevel = 2000;
    @ConfigDoc(value = "Shovel durability each slam costs.", impact = "Higher values wear the shovel faster; a shovel that cannot pay does not slam.")
    int slamDurability = 4;
    @ConfigDoc(value = "Upward speed given to each mob the slam hits.", impact = "Higher values throw mobs higher.")
    double slamLift = 0.6;
    @ConfigDoc(value = "Forward speed given to each mob the slam hits.", impact = "Higher values push mobs farther away.")
    double slamPush = 0.3;
    @ConfigDoc(value = "How long slammed mobs are slowed, in ticks.", impact = "Higher values keep them slowed longer.")
    int slamSlowTicks = 60;
    @ConfigDoc(value = "Slowness amplifier on slammed mobs (0 is Slowness I).", impact = "Higher values slow them more.")
    int slamSlowAmplifier = 1;
    @ConfigDoc(value = "Skill XP for each natural mob the slam hits.", impact = "Higher values reward slamming groups.")
    double slamXpPerMob = 2;
  }
}
