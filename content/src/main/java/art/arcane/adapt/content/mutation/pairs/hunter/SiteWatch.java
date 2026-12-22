package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.ActivityClock;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Hunter leading Architect, third ability: while you are near what you placed in the last half hour and not idle,
 * creepers by it cannot light, mob blasts leave it standing, and hostile mobs that come close are snared, put on your
 * blood trail and outlined for you.
 */
public final class SiteWatch extends PairAbility<SiteWatch.Config> {
  private static final int PLACEMENT_CAP = 2048;
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/hunter_site_watch"), 330);
  private static final Id CREEPER = Id.minecraft("creeper");
  private static final Set<Id> MOB_SHOTS = Set.of(Id.minecraft("fireball"), Id.minecraft("wither_skull"));
  private final PlayerPlacements placed = new PlayerPlacements("hunter-architect-site-watch", PLACEMENT_CAP);
  private final Map<UUID, Site> sites = playerState();
  private final Map<Spot, Placement> owners = new ConcurrentHashMap<>();
  private final Map<UUID, Catch> caught = new ConcurrentHashMap<>();
  private final Map<UUID, Long> snuffed = new ConcurrentHashMap<>();
  private Subscription stepBonus = Subscription.NONE;

  public SiteWatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
    requires(StalkersTrail.ID, MasterBuilder.ID);
    setInterval(500);
  }

  @Override
  protected void onRuntimeActivated() {
    stepBonus = ApexPredator.stepBonus(this::extraStacks);
  }

  @Override
  public void unregister() {
    stepBonus.cancel();
    owners.clear();
    caught.clear();
    snuffed.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, byLevel(c.creeperRadiusByLevel, level), 1);
    statLore(v, byLevel(c.snareRadiusByLevel, level), 2);
    statLore(v, Format.duration(byLevel(c.rootTicksByLevel, level) * 50L, 0), 3);
    statLore(v, c.extraStacks, 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      forgetSpot(Spot.of(e.block()));
      return;
    }
    placed.record(player, e.block());
    add(site(player), player.uuid(), Spot.of(e.block()), AdaptApi.clock().millis());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    forgetSpot(Spot.of(e.block()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID player = e.player().uuid();
    owners.values().removeIf((Placement placement) -> placement.owner().equals(player));
    placed.forget(player);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> watch(player));
      }
    }
  }

  /** A creeper lighting by a guarded site goes out; on platforms without the event the scan's fuse reset holds it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(ExplosionPrimeEvent e) {
    if (!(e.entity() instanceof MobRef creeper) || !CREEPER.equals(creeper.type())) {
      return;
    }
    PlayerRef guard = guardOf(creeper);
    if (guard != null) {
      e.setCancelled(true);
      creeper.resetFuse();
      snuff(guard, creeper, AdaptApi.clock().millis(), true);
    }
  }

  /** A mob's blast leaves the recent placements of a present owner standing; everything else breaks as usual. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExplodeEvent e) {
    if (!mobBlast(e.entity()) || owners.isEmpty()) {
      return;
    }
    long now = AdaptApi.clock().millis();
    List<BlockRef> spared = new ArrayList<>();
    Iterator<BlockRef> blocks = e.blocks().iterator();
    while (blocks.hasNext()) {
      BlockRef block = blocks.next();
      Placement placement = owners.get(Spot.of(block));
      if (placement != null && guarded(placement, now)) {
        blocks.remove();
        spared.add(block);
      }
    }
    int shown = 0;
    for (BlockRef block : spared) {
      if (shown++ >= getConfig().sparedCuesPerBlast) {
        break;
      }
      PlayerRef owner = AdaptApi.platform().host().player(owners.get(Spot.of(block)).owner());
      cue(block.location(), FxArgs.builder().flag("spared", true).integer("ticks", getConfig().flashTicks).build(),
          owner, (FxEmitter emitter) -> emitter.particle(Particles.dust(SkillMaterial.ARCHITECT_MORTAR, 0.8F), 4,
              0.5D, 0.5D, 0.5D, 0.35D, 0D));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef mob)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().rootTicksByLevel, use.level());
    if (!Roots.apply(this, mob, ticks, player, 0D)) {
      return Outcome.MISSED;
    }
    caught.put(mob.uuid(), new Catch(player.uuid(), AdaptApi.clock().millis()));
    StalkersTrail stalkers = HunterKit.stalkers(player);
    if (stalkers != null) {
      stalkers.refresh(player, mob);
    }
    ViewerGlowPort.current().setFor(LAYER, mob, player, SkillMaterial.ARCHITECT_MORTAR, ticks);
    cue(mob.location(), FxArgs.builder().integer("ticks", ticks).build(), player,
        (FxEmitter emitter) -> emitter.particle(Particles.dust(SkillMaterial.HUNTER_HIDE, 0.8F), 6, 0D, 0.2D, 0D, 0.4D, 0D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.6F, 0.9F));
    addStat(player, "hunter.site-watch.snares", 1);
    return Outcome.QUIET;
  }

  /** Every scan: is the owner at their site and awake; then creepers by it go out and hostiles near it are snared. */
  private void watch(PlayerRef player) {
    Site site = site(player);
    int level = getActiveLevel(player);
    long now = AdaptApi.clock().millis();
    if (level <= 0 || !requirementsMet(player)) {
      site.presentUntil = 0L;
      return;
    }
    Config c = getConfig();
    prune(site, player.uuid(), now);
    Loc at = player.location();
    BlockPos pos = at.blockPos();
    if (!pos.equals(site.lastPos) || !at.world().uid().equals(site.lastWorld)) {
      site.lastPos = pos;
      site.lastWorld = at.world().uid();
      site.lastMoved = now;
    }
    boolean awake = now - site.lastMoved <= c.idleMillis || ActivityClock.active(player, c.idleMillis);
    if (!awake || !site.near(at.world().uid(), at.x(), at.y(), at.z(), c.presenceRange)) {
      site.presentUntil = 0L;
      return;
    }
    site.presentUntil = now + c.presenceGraceMillis;
    double creeperRadius = byLevel(c.creeperRadiusByLevel, level);
    double snareRadius = byLevel(c.snareRadiusByLevel, level);
    double reach = c.presenceRange;
    Box area = new Box(at.x() - reach, at.y() - reach, at.z() - reach, at.x() + reach, at.y() + reach, at.z() + reach);
    for (EntityRef entity : at.world().entitiesIn(area, (EntityRef found) -> found instanceof LivingRef
        && !(found instanceof PlayerRef))) {
      if (!AdaptApi.scheduler().owns(entity) || !entity.isValid()) {
        continue;
      }
      LivingRef living = (LivingRef) entity;
      Loc where = living.location();
      UUID world = where.world().uid();
      if (living instanceof MobRef creeper && CREEPER.equals(creeper.type())
          && site.near(world, where.x(), where.y(), where.z(), creeperRadius) && creeper.resetFuse()) {
        snuff(player, creeper, now, false);
      }
      if (hostile(living) && site.near(world, where.x(), where.y(), where.z(), snareRadius) && catchable(living, now)) {
        fire(player, living, null, false);
      }
    }
  }

  /** The present owner whose site guards {@code creeper}, or null. */
  private PlayerRef guardOf(MobRef creeper) {
    long now = AdaptApi.clock().millis();
    Loc where = creeper.location();
    for (Map.Entry<UUID, Site> entry : sites.entrySet()) {
      Site site = entry.getValue();
      if (site.presentUntil < now) {
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(entry.getKey());
      int level = owner == null ? 0 : getActiveLevel(owner);
      if (level > 0 && site.near(where.world().uid(), where.x(), where.y(), where.z(),
          byLevel(getConfig().creeperRadiusByLevel, level))) {
        return owner;
      }
    }
    return null;
  }

  /** Shows the creeper going out, at most once per creeper within the cue interval. */
  private void snuff(PlayerRef owner, MobRef creeper, long now, boolean primed) {
    Long last = snuffed.get(creeper.uuid());
    boolean swelling = primed || (creeper.target() != null
        && creeper.target().location().sameWorld(creeper.location())
        && creeper.target().location().distanceSquared(creeper.location()) <= getConfig().swellReach * getConfig().swellReach);
    if (!swelling || (last != null && now - last < getConfig().snuffCueMillis)) {
      return;
    }
    snuffed.put(creeper.uuid(), now);
    cue(FxAnchors.contact(creeper, owner.location()), FxArgs.builder().flag("snuff", true)
            .integer("ticks", getConfig().flashTicks).build(), owner,
        (FxEmitter emitter) -> emitter.particle(Particles.SMOKE, 6, 0D, 0.3D, 0D, 0.25D, 0.01D)
            .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.6F, 1.1F));
    addStat(owner, "hunter.site-watch.snuffed", 1);
  }

  private void cue(Loc at, FxArgs args, PlayerRef cause, Consumer<FxEmitter> fallback) {
    cue(at, new FxCue(HunterPairCues.SITE_WATCH, args), FxPriority.COMBAT, FxKind.AESTHETIC, cause, fallback);
  }

  /** Extra Apex Predator stacks for the owner's hit on a mob their site snared within the recatch window; never players. */
  int extraStacks(PlayerRef player, EntityRef target) {
    if (target instanceof PlayerRef) {
      return 0;
    }
    Catch held = caught.get(target.uuid());
    return held != null && held.owner().equals(player.uuid())
        && AdaptApi.clock().millis() - held.at() <= getConfig().recatchMillis ? getConfig().extraStacks : 0;
  }

  private boolean catchable(LivingRef mob, long now) {
    Catch held = caught.get(mob.uuid());
    return (held == null || now - held.at() > getConfig().recatchMillis) && !TargetRules.isBoss(mob);
  }

  private static boolean hostile(LivingRef living) {
    return living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY);
  }

  /** Creepers and other hostile mobs, ghast fireballs and wither skulls a mob shot; never the Wither, TNT or players. */
  private static boolean mobBlast(EntityRef entity) {
    if (entity instanceof PlayerRef) {
      return false;
    }
    if (entity instanceof ProjectileRef shot) {
      return MOB_SHOTS.contains(shot.type()) && shot.shooter() instanceof LivingRef shooter
          && !(shooter instanceof PlayerRef);
    }
    return entity instanceof LivingRef living && hostile(living) && !TargetRules.isBoss(living);
  }

  private boolean guarded(Placement placement, long now) {
    Site site = sites.get(placement.owner());
    return site != null && site.presentUntil >= now && now - placement.millis() <= getConfig().placementWindowMillis;
  }

  private Site site(PlayerRef player) {
    return sites.computeIfAbsent(player.uuid(), (UUID ignored) -> load(player));
  }

  /**
   * Rebuilds the site from the saved record. The record keeps no readable stamp, so each block counts from the start
   * of the slice of the window it falls in, which errs toward forgetting it early.
   */
  private Site load(PlayerRef player) {
    Site site = new Site();
    long now = AdaptApi.clock().millis();
    long window = getConfig().placementWindowMillis;
    int slices = Math.max(1, getConfig().reloadSlices);
    Set<Spot> seen = ConcurrentHashMap.newKeySet();
    for (int slice = 1; slice <= slices; slice++) {
      long since = now - (window * slice / slices);
      for (BlockRef block : placed.placedSince(player, since)) {
        Spot spot = Spot.of(block);
        if (seen.add(spot)) {
          add(site, player.uuid(), spot, since);
        }
      }
    }
    return site;
  }

  private void add(Site site, UUID owner, Spot spot, long millis) {
    site.chunks.computeIfAbsent(spot.chunk(), (Chunk ignored) -> new ConcurrentHashMap<>()).put(spot, millis);
    owners.put(spot, new Placement(owner, millis));
  }

  private void forgetSpot(Spot spot) {
    Placement placement = owners.remove(spot);
    Site site = placement == null ? null : sites.get(placement.owner());
    if (site != null) {
      Map<Spot, Long> bucket = site.chunks.get(spot.chunk());
      if (bucket != null) {
        bucket.remove(spot);
      }
    }
  }

  private void prune(Site site, UUID owner, long now) {
    long oldest = now - getConfig().placementWindowMillis;
    for (Map<Spot, Long> bucket : site.chunks.values()) {
      bucket.entrySet().removeIf((Map.Entry<Spot, Long> entry) -> {
        if (entry.getValue() >= oldest) {
          return false;
        }
        owners.remove(entry.getKey(), new Placement(owner, entry.getValue()));
        return true;
      });
    }
    site.chunks.values().removeIf(Map::isEmpty);
    caught.values().removeIf((Catch held) -> now - held.at() > getConfig().recatchMillis);
    snuffed.values().removeIf((Long last) -> now - last > getConfig().snuffCueMillis);
  }

  private record Spot(UUID world, int x, int y, int z) {
    static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.x(), block.y(), block.z());
    }

    Chunk chunk() {
      return new Chunk(world, x >> 4, z >> 4);
    }
  }

  private record Chunk(UUID world, int x, int z) {
  }

  private record Placement(UUID owner, long millis) {
  }

  private record Catch(UUID owner, long at) {
  }

  /** One player's recent placements bucketed by chunk, and whether they stood at the site on the last scan. */
  private static final class Site {
    private final Map<Chunk, Map<Spot, Long>> chunks = new ConcurrentHashMap<>();
    private volatile long presentUntil;
    private volatile BlockPos lastPos;
    private volatile UUID lastWorld;
    private volatile long lastMoved;

    /** Whether any recent placement in {@code world} lies within {@code radius} of the point; cost per chunk, not per block. */
    private boolean near(UUID world, double x, double y, double z, double radius) {
      double reach = radius * radius;
      for (int cx = ((int) Math.floor(x - radius)) >> 4; cx <= ((int) Math.floor(x + radius)) >> 4; cx++) {
        for (int cz = ((int) Math.floor(z - radius)) >> 4; cz <= ((int) Math.floor(z + radius)) >> 4; cz++) {
          Map<Spot, Long> bucket = chunks.get(new Chunk(world, cx, cz));
          if (bucket == null) {
            continue;
          }
          for (Spot spot : bucket.keySet()) {
            double dx = spot.x() + 0.5D - x;
            double dy = spot.y() + 0.5D - y;
            double dz = spot.z() + 0.5D - z;
            if ((dx * dx) + (dy * dy) + (dz * dz) <= reach) {
              return true;
            }
          }
        }
      }
      return false;
    }
  }

  @ConfigDescription("Near what you placed in the last half hour, creepers cannot light, mob blasts spare it, and hostile mobs are snared.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Creepers this close to your recent placements cannot light, at levels 1, 2 and 3, in blocks.", impact = "Higher values guard a wider margin.")
    double[] creeperRadiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Hostile mobs this close to your recent placements are snared, at levels 1, 2 and 3, in blocks.", impact = "Higher values catch mobs further out.")
    double[] snareRadiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How long a snared mob is rooted at levels 1, 2 and 3, in ticks.", impact = "Higher values hold it longer.")
    int[] rootTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "How near your recent placements you must be for the site to be watched, in blocks.", impact = "Higher values guard while you stand further off.")
    double presenceRange = 32D;
    @ConfigDoc(value = "Milliseconds without moving or acting before the site stops being watched.", impact = "Higher values keep the watch through longer pauses.")
    long idleMillis = 120_000L;
    @ConfigDoc(value = "Milliseconds before the same mob can be snared again.", impact = "Lower values snare it more often.")
    long recatchMillis = 30_000L;
    @ConfigDoc(value = "How long a placed block counts as recent work, in milliseconds.", impact = "Higher values guard older work.")
    long placementWindowMillis = 1_800_000L;
    @ConfigDoc(value = "Extra Apex Predator stacks each hit on a snared mob adds.", impact = "Higher values ramp faster on caught mobs.")
    int extraStacks = 1;
    @ConfigDoc(value = "Milliseconds a scan's verdict that you are at the site lasts for blasts and fuses.", impact = "Higher values keep guarding a little after you leave.")
    long presenceGraceMillis = 1_000L;
    @ConfigDoc(value = "Distance in blocks from its target at which a creeper counts as lighting, for the snuff effect.", impact = "Higher values show the snuff more often.")
    double swellReach = 3D;
    @ConfigDoc(value = "Least milliseconds between two snuff effects on one creeper.", impact = "Lower values show it more often.")
    long snuffCueMillis = 1_500L;
    @ConfigDoc(value = "Most spared blocks one blast flashes.", impact = "Lower values send fewer effects per blast.")
    int sparedCuesPerBlast = 8;
    @ConfigDoc(value = "Ticks the snuff and spared flashes last.", impact = "Higher values keep them on screen longer.")
    int flashTicks = 10;
    @ConfigDoc(value = "Slices the half hour is cut into when a saved site is read back after a restart.", impact = "Higher values keep the restored times closer.")
    int reloadSlices = 6;
  }
}
