package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Hunter, first ability: a mob you hit in the last few seconds that turns and runs, or backs off to
 * shoot, meets a short wall of the ground's own blocks raised across its path. The wall slows it and stands for a few
 * seconds, and your next melee hit on it keeps your Apex Predator or Predator Focus ramp unbroken and adds a stack, or
 * deals a bonus when you hold neither.
 */
public final class Headwall extends PairAbility<Headwall.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Set<Id> FLYERS = Set.of(Id.minecraft("phantom"), Id.minecraft("ghast"), Id.minecraft("blaze"),
      Id.minecraft("vex"), Id.minecraft("allay"), Id.minecraft("bee"), Id.minecraft("bat"), Id.minecraft("parrot"),
      Id.minecraft("happy_ghast"));
  private static final Set<String> NOT_CUBES = Set.of("farmland", "dirt_path", "snow", "soul_sand", "mud");
  private static final String[] PARTIAL_SUFFIXES = {"_slab", "_stairs", "_wall", "_fence", "_fence_gate", "_trapdoor", "_door", "_pane", "_carpet"};
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "headwall");
  private final Map<UUID, Map<UUID, Quarry>> quarry = playerState();
  private final Map<UUID, Wall> walls = playerState();
  private final Map<UUID, Primed> primed = playerState();
  private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

  /** A mob the player hit: when, and where it stood at the last look. */
  record Quarry(LivingRef mob, long hitAtMillis, @Nullable Loc lastAt) {
  }

  /** A mob that just ran into a wall, ready for its trigger. */
  record Chase(LivingRef mob, Vec3 heading) {
  }

  private record Wall(TemporaryTerrain.Lease lease) {
  }

  private record Primed(UUID mob, long untilMillis) {
  }

  public Headwall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
    setInterval(200);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(walls.keySet())) {
      fold(owner, null);
    }
    quarry.clear();
    primed.clear();
    cooldowns.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + " x " + getConfig().heightBlocks, 1);
    statLore(v, Format.duration(byLevel(getConfig().standMillisByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().plainBonusByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = striker(e.damager());
    if (player == null || e.isCancelled() || !(e.entity() instanceof LivingRef mob) || mob instanceof PlayerRef) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    Map<UUID, Quarry> mine = quarry.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    mine.put(mob.uuid(), new Quarry(mob, System.currentTimeMillis(), mine.containsKey(mob.uuid()) ? mine.get(mob.uuid()).lastAt() : null));
    if (mine.size() > getConfig().maxTracked) {
      mine.entrySet().stream().min(Map.Entry.comparingByValue(java.util.Comparator.comparingLong(Quarry::hitAtMillis)))
          .ifPresent((Map.Entry<UUID, Quarry> oldest) -> mine.remove(oldest.getKey()));
    }
  }

  /** Your next melee hit on the walled mob keeps the ramp going, or deals the plain bonus when you hold none. */
  @Handle(priority = EventPriority.HIGH)
  public void onFollow(EntityDamageByEntityEvent e) {
    if (primed.isEmpty() || !(e.damager() instanceof PlayerRef player) || e.cause() != DamageCause.ENTITY_ATTACK) {
      return;
    }
    Primed next = primed.get(player.uuid());
    if (next == null || !next.mob().equals(e.entity().uuid())) {
      return;
    }
    primed.remove(player.uuid(), next);
    int level = getActiveLevel(player);
    if (level <= 0 || System.currentTimeMillis() > next.untilMillis()) {
      return;
    }
    if (HunterRamp.raise(player, e.entity(), getConfig().rampStacks) <= 0) {
      e.setDamage(e.damage() * (1D + byLevel(getConfig().plainBonusByLevel, level)));
    }
    addStat(player, "architect.headwall.follow-ups", 1);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    quarry.remove(id);
    primed.remove(id);
    fold(id, null);
  }

  private static @Nullable PlayerRef striker(@Nullable EntityRef damager) {
    if (damager instanceof PlayerRef player) {
      return player;
    }
    return damager instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef shooter ? shooter : null;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    cooldowns.values().removeIf((Long until) -> until < now);
    if (quarry.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      Map<UUID, Quarry> mine = player == null ? null : quarry.get(player.uuid());
      if (mine == null) {
        continue;
      }
      for (Quarry tracked : List.copyOf(mine.values())) {
        if (now - tracked.hitAtMillis() > getConfig().chainWindowMillis || !tracked.mob().isValid()) {
          mine.remove(tracked.mob().uuid(), tracked);
          continue;
        }
        AdaptApi.scheduler().runEntity(tracked.mob(), () -> look(player, tracked));
      }
    }
  }

  /** Reads the mob's step since the last look: out past the minimum range and heading away from the player. */
  private void look(PlayerRef player, Quarry tracked) {
    LivingRef mob = tracked.mob();
    Map<UUID, Quarry> mine = quarry.get(player.uuid());
    if (mine == null || !mob.isValid() || !player.isOnline() || !mob.world().equals(player.world())) {
      return;
    }
    Loc now = mob.location();
    Loc before = tracked.lastAt();
    mine.computeIfPresent(mob.uuid(), (UUID id, Quarry old) -> new Quarry(mob, old.hitAtMillis(), now));
    if (before == null || !before.sameWorld(now)) {
      return;
    }
    Vec3 step = new Vec3(now.x() - before.x(), 0D, now.z() - before.z());
    Vec3 away = new Vec3(now.x() - player.location().x(), 0D, now.z() - player.location().z());
    if (step.length() < getConfig().awayStepBlocks || away.length() <= getConfig().minDistance
        || step.dot(away.normalize()) < step.length() * getConfig().awayAlignment) {
      return;
    }
    if (cooldowns.getOrDefault(mob.uuid(), 0L) > System.currentTimeMillis() || !eligible(player, mob)) {
      return;
    }
    Vec3 heading = step.normalize();
    AdaptApi.scheduler().runEntity(player, () -> fire(player, mob, now, false, new Chase(mob, heading)));
  }

  private boolean eligible(PlayerRef player, LivingRef mob) {
    return !(mob instanceof PlayerRef) && !TargetRules.isBoss(mob) && !FLYERS.contains(mob.type()) && mob.hasGravity()
        && TargetRules.harmable(this, player, mob);
  }

  @Override
  public Outcome run(BlockUse use) {
    Chase chase = context(Chase.class);
    PlayerRef player = use.player();
    if (chase == null || !chase.mob().isValid() || !eligible(player, chase.mob())) {
      return Outcome.MISSED;
    }
    LivingRef mob = chase.mob();
    int level = use.level();
    List<TemporaryTerrain.BlockChange> changes = changes(mob.location(), chase.heading(), byLevel(getConfig().widthByLevel, level));
    if (changes == null) {
      return Outcome.MISSED;
    }
    fold(player.uuid(), null);
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(true, true, getConfig().playerGap, true, true, null);
    long stand = byLevel(getConfig().standMillisByLevel, level);
    int lifeTicks = ticks(stand);
    TemporaryTerrain.Lease lease = terrain.place(player, changes, lifeTicks + getConfig().leaseGraceTicks, rules);
    if (lease == null || lease.cells().isEmpty()) {
      if (lease != null) {
        lease.release();
      }
      return Outcome.MISSED;
    }
    UUID owner = player.uuid();
    Wall wall = new Wall(lease);
    walls.put(owner, wall);
    List<BlockRef> standing = lease.cells();
    AdaptApi.scheduler().runAt(standing.get(0).location(), () -> fold(owner, wall), lifeTicks);
    long now = System.currentTimeMillis();
    cooldowns.put(mob.uuid(), now + getConfig().perMobCooldownMillis);
    primed.put(owner, new Primed(mob.uuid(), now + getConfig().nextHitMillis));
    HunterRamp.holdDecay(player, mob.uuid(), now + getConfig().nextHitMillis);
    AdaptApi.scheduler().runEntity(mob, () -> mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slownessTicks, getConfig().slownessAmplifier)));
    addStat(player, "architect.headwall.raised", standing.size());
    BlockStateRef look = changes.get(0).state();
    cue(base(standing), new FxCue(ArchitectDeclarations.Cues.HEADWALL, args(look.type(), standing, false, look.breakSound())),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(look), standing.size() * 2, 0.8D)
            .sound(look.breakSound(), 0.8F, 0.6F));
    return Outcome.QUIET;
  }

  /** The cells of a wall {@code width} wide across {@code heading}, ahead of {@code at}; null when any column is refused. */
  private @Nullable List<TemporaryTerrain.BlockChange> changes(Loc at, Vec3 heading, int width) {
    Vec3 across = new Vec3(-heading.z(), 0D, heading.x());
    Vec3 center = at.position().add(heading.multiply(getConfig().aheadBlocks));
    Map<Long, TemporaryTerrain.BlockChange[]> columns = new LinkedHashMap<>();
    for (int slot = 0; slot < width; slot++) {
      double offset = slot - (width - 1) / 2D;
      int x = (int) Math.floor(center.x() + across.x() * offset);
      int z = (int) Math.floor(center.z() + across.z() * offset);
      if (columns.containsKey(pack(x, z))) {
        continue;
      }
      TemporaryTerrain.BlockChange[] column = column(at, x, z);
      if (column == null) {
        return null;
      }
      columns.put(pack(x, z), column);
    }
    List<TemporaryTerrain.BlockChange> all = new ArrayList<>();
    for (TemporaryTerrain.BlockChange[] column : columns.values()) {
      all.addAll(List.of(column));
    }
    return all;
  }

  private TemporaryTerrain.BlockChange @Nullable [] column(Loc at, int x, int z) {
    int top = at.blockY() + 1;
    for (int y = top; y >= at.blockY() - getConfig().stepDown; y--) {
      BlockRef ground = at.world().blockAt(x, y, z);
      BlockRef above = ground.relative(0, 1, 0);
      if (!ground.isSolid() || ground.isLiquid() || !(above.isAir() || above.isReplaceable() || above.isPassable())) {
        continue;
      }
      if (ground.blockEntityData() != null || ground.hasData() || ground.container() != null) {
        return null;
      }
      BlockStateRef state = AdaptApi.platform().host().items().blockState(material(ground));
      TemporaryTerrain.BlockChange[] cells = new TemporaryTerrain.BlockChange[getConfig().heightBlocks];
      for (int row = 0; row < cells.length; row++) {
        BlockRef cell = ground.relative(0, row + 1, 0);
        if (cell.isLiquid()) {
          return null;
        }
        cells[row] = new TemporaryTerrain.BlockChange(cell, state);
      }
      return cells;
    }
    return null;
  }

  /** The ground's own block, or plain dirt where it is not a whole cube. */
  private static Id material(BlockRef ground) {
    String path = ground.type().path();
    if (NOT_CUBES.contains(path)) {
      return DIRT;
    }
    for (String suffix : PARTIAL_SUFFIXES) {
      if (path.endsWith(suffix)) {
        return DIRT;
      }
    }
    return ground.type();
  }

  private FxArgs args(Id type, List<BlockRef> cells, boolean fold, Id sound) {
    BlockRef first = cells.get(0);
    BlockRef last = cells.get(cells.size() - 1);
    int low = Integer.MAX_VALUE;
    int high = Integer.MIN_VALUE;
    for (BlockRef cell : cells) {
      low = Math.min(low, cell.y());
      high = Math.max(high, cell.y());
    }
    return FxArgs.builder().id("block", type)
        .vector("from", new Vec3(first.x() + 0.5D, low, first.z() + 0.5D))
        .vector("to", new Vec3(last.x() + 0.5D, low, last.z() + 0.5D))
        .integer("height", high - low + 1).flag("fold", fold).id("sound", sound).build();
  }

  /** Lets go of the owner's wall (only {@code expected} when given) and sinks it with the block's step sound. */
  private void fold(UUID owner, @Nullable Wall expected) {
    Wall wall = expected == null ? walls.remove(owner) : (walls.remove(owner, expected) ? expected : null);
    if (wall == null || !wall.lease().live()) {
      return;
    }
    List<BlockRef> standing = wall.lease().cells();
    wall.lease().release();
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (standing.isEmpty() || player == null || !player.isOnline()) {
      return;
    }
    BlockStateRef look = standing.get(0).state();
    Id step = FreeClimb.materialSound(standing.get(0), "step");
    cue(base(standing), new FxCue(ArchitectDeclarations.Cues.HEADWALL, args(standing.get(0).type(), standing, true, step)),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(look), standing.size(), 0.5D)
            .sound(step, 0.7F, 0.9F));
  }

  /** The middle of the wall's bottom row. */
  private static Loc base(List<BlockRef> cells) {
    double x = 0D;
    double z = 0D;
    double y = Double.MAX_VALUE;
    for (BlockRef cell : cells) {
      x += cell.x() + 0.5D;
      z += cell.z() + 0.5D;
      y = Math.min(y, cell.y());
    }
    return new Loc(cells.get(0).world(), x / cells.size(), y, z / cells.size());
  }

  private static long pack(int x, int z) {
    return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
  }

  private static int ticks(long millis) {
    return (int) Math.max(1L, millis / 50L);
  }

  @ConfigDescription("A mob you hit that runs or backs away meets a wall of the ground raised across its path.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a hit keeps a mob tracked, in milliseconds.", impact = "Higher values wall mobs that flee later.")
    long chainWindowMillis = 4_000L;
    @ConfigDoc(value = "Least distance from you before a fleeing mob is walled, in blocks.", impact = "Higher values wait until the mob is farther off.")
    double minDistance = 5D;
    @ConfigDoc(value = "Wall width in blocks at levels 1, 2 and 3.", impact = "Higher values leave less room to path around.")
    int[] widthByLevel = {3, 4, 5};
    @ConfigDoc(value = "Wall height in blocks.", impact = "Higher values stop taller steps and jumps.")
    int heightBlocks = 2;
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold the mob longer.")
    long[] standMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Damage bonus of your next melee hit when you hold no Apex Predator or Predator Focus, at levels 1, 2 and 3.", impact = "Higher values reward the follow-up more.")
    double[] plainBonusByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Time one mob must wait before it can be walled again, in milliseconds.", impact = "Lower values wall the same mob more often.")
    long perMobCooldownMillis = 10_000L;
    @ConfigDoc(value = "How far ahead of the mob the wall rises, in blocks.", impact = "Higher values wall farther down its path.")
    double aheadBlocks = 1.5D;
    @ConfigDoc(value = "Time you have for the follow-up hit after the wall rises, in milliseconds.", impact = "Higher values give a longer window.")
    long nextHitMillis = 3_000L;
    @ConfigDoc(value = "Ramp stacks the follow-up hit adds.", impact = "Higher values build the hunt faster.")
    int rampStacks = 1;
    @ConfigDoc(value = "Ticks of Slowness on the walled mob.", impact = "Higher values hold it longer.")
    int slownessTicks = 30;
    @ConfigDoc(value = "Slowness amplifier on the walled mob; 1 is Slowness II.", impact = "Higher values slow it more.")
    int slownessAmplifier = 1;
    @ConfigDoc(value = "Least distance a mob must cover between looks to count as running, in blocks.", impact = "Higher values ignore slow retreats.")
    double awayStepBlocks = 0.25D;
    @ConfigDoc(value = "How directly away from you the mob must move, from 0 to 1.", impact = "Higher values ignore sideways movement.")
    double awayAlignment = 0.5D;
    @ConfigDoc(value = "Cells within this many blocks of another player stay open.", impact = "Higher values keep the wall farther from players.")
    int playerGap = 1;
    @ConfigDoc(value = "Most mobs tracked per player.", impact = "Higher values follow more mobs at once.")
    int maxTracked = 8;
    @ConfigDoc(value = "How far below the mob's feet a wall column may find ground, in blocks.", impact = "Higher values wall over steeper ground.")
    int stepDown = 2;
    @ConfigDoc(value = "Ticks the blocks stay held past the fold, so the fold always runs first.", impact = "Rarely needs changing.")
    int leaseGraceTicks = 20;
  }
}
