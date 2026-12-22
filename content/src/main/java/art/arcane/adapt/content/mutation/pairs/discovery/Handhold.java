package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Discovery leading Agility, first ability: aim at a ledge while airborne and Vault's motion pulls you onto it; look
 * at a wall from the ground and the way up is traced for you. The first climb in a chunk you just entered for the
 * first time refreshes every air move.
 */
public final class Handhold extends PairAbility<Handhold.Config> {
  static final Id CUE_HANDHOLD = Id.adapt("discovery/handhold");
  private static final long CHECK_MILLIS = 50L;
  private static final Id ROUTE_BLOCK = Id.minecraft("calcite");

  private final Map<UUID, Spent> spent = playerState();
  private final Map<UUID, Long> lastMantle = playerState();
  private final Map<UUID, LookHold> looks = playerState();
  private final Map<UUID, Long> lastRoute = playerState();
  private final Map<UUID, Set<ChunkKey>> freshChunks = playerState();

  public Handhold(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("scaffolding"));
    setInterval(CHECK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(ledgeHeight(level), 0), 1);
    statLore(v, onOff(level >= getConfig().dashRefundLevel), 2);
    statLore(v, onOff(true), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> check(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(DiscoveryFindEvent e) {
    if (!e.chunk() || e.at().world() == null || getActiveLevel(e.player()) <= 0) {
      return;
    }
    Set<ChunkKey> fresh = freshChunks.computeIfAbsent(e.player().uuid(),
        (UUID ignored) -> Collections.synchronizedSet(new LinkedHashSet<>()));
    synchronized (fresh) {
      fresh.add(ChunkKey.of(e.at()));
      Iterator<ChunkKey> oldest = fresh.iterator();
      while (fresh.size() > Math.max(1, getConfig().freshChunkMemory) && oldest.hasNext()) {
        oldest.next();
        oldest.remove();
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  void check(PlayerRef player) {
    int level = getActiveLevel(player);
    UUID id = player.uuid();
    if (level <= 0 || !usable() || !eligible(player)) {
      looks.remove(id);
      return;
    }
    if (player.isOnGround()) {
      spent.remove(id);
      readClimb(player, level);
      return;
    }
    looks.remove(id);
    Spent used = spent.get(id);
    if (used != null) {
      if (Objects.equals(used.move(), AgilityMoves.lastMove(player))) {
        return;
      }
      spent.remove(id);
    }
    Long last = lastMantle.get(id);
    if (last != null && System.currentTimeMillis() - last < getConfig().mantleCooldownMillis) {
      return;
    }
    Loc eye = player.eyeLocation();
    BlockHit hit = player.world().rayTraceBlockHit(eye.position(), eye.direction(), getConfig().lookReach, false);
    Ledge ledge = hit == null ? null : ledge(player, player.location(), hit.block(), ledgeHeight(level));
    if (ledge != null) {
      fire(player, null, ledge.top(), false, ledge);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Ledge ledge = context(Ledge.class);
    if (ledge == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    UUID id = player.uuid();
    Loc feet = player.location();
    FallGuard.arm(player, this, getConfig().landingGuardMillis, false);
    MotionPush.velocity(player, AgilityVault.mantleVelocity(player, ledge.top()));
    lastMantle.put(id, System.currentTimeMillis());
    spent.put(id, new Spent(AgilityMoves.lastMove(player)));
    if (firstClimb(player, ledge.top())) {
      UnchartedGround.resetAirMoves(player);
    } else if (use.level() >= getConfig().dashRefundLevel) {
      AgilityDash.refundAirCharge(player);
    }
    grip(player, feet, ledge);
    return Outcome.INSTANT;
  }

  /** The gripped block's dust at the edge facing the climber, its step sound and a leather creak. */
  private void grip(PlayerRef player, Loc feet, Ledge ledge) {
    BlockStateRef state = ledge.block().state();
    Id step = stepSound(state.breakSound());
    Vec3 back = new Vec3(feet.x() - ledge.top().x(), 0D, feet.z() - ledge.top().z());
    Vec3 face = back.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : back.normalize();
    Loc edge = ledge.top().add(face.multiply(0.5D));
    FxArgs args = FxArgs.builder().id("block", ledge.block().type()).id("step", step).vector("face", face).build();
    cue(edge, new FxCue(CUE_HANDHOLD, args), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(state), 8, 0D, 0.05D, 0D, 0.15D, 0.05D)
        .sound(step, 0.6F, 0.9F)
        .sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.4F, 0.7F));
  }

  /** The step sound of the block group that breaks with {@code breakSound}. */
  static Id stepSound(Id breakSound) {
    String path = breakSound.path();
    return path.endsWith(".break") ? new Id(breakSound.namespace(), path.substring(0, path.length() - 6) + ".step")
        : Sounds.BLOCK_WOOL_STEP;
  }

  /** True once per chunk entered for the first time: the first mantle there takes it off the record. */
  private boolean firstClimb(PlayerRef player, Loc at) {
    Set<ChunkKey> fresh = freshChunks.get(player.uuid());
    return fresh != null && fresh.remove(ChunkKey.of(at));
  }

  /** A grounded look held on a wall for the read time traces the climb, once per look and cooldown. */
  private void readClimb(PlayerRef player, int level) {
    UUID id = player.uuid();
    Loc eye = player.eyeLocation();
    BlockHit hit = player.world().rayTraceBlockHit(eye.position(), eye.direction(), getConfig().routeLookReach, false);
    if (hit == null || !wall(player, hit.block())) {
      looks.remove(id);
      return;
    }
    long now = System.currentTimeMillis();
    LookHold hold = looks.get(id);
    if (hold == null || hold.x() != hit.block().x() || hold.z() != hit.block().z()) {
      looks.put(id, new LookHold(hit.block().x(), hit.block().z(), now, false));
      return;
    }
    if (hold.read() || now - hold.since() < getConfig().routeLookMillis) {
      return;
    }
    looks.put(id, new LookHold(hold.x(), hold.z(), hold.since(), true));
    Long last = lastRoute.get(id);
    if (last != null && now - last < getConfig().routeCooldownMillis) {
      return;
    }
    if (traceRoute(player, hit.block(), level) > 0) {
      lastRoute.put(id, now);
      HudStatus.cooldown(player, this, getConfig().routeCooldownMillis);
    }
  }

  private boolean wall(PlayerRef player, BlockRef block) {
    return block.isSolid() && (block.relative(0, 1, 0).isSolid() || block.y() + 1D - player.location().y() >= getConfig().minimumRise);
  }

  /**
   * Walks up from the looked-at wall through the columns behind it along the look, each step to the highest ledge a
   * mantle from the last one reaches, and draws the route for the player alone. Returns the steps drawn.
   */
  int traceRoute(PlayerRef player, BlockRef wall, int level) {
    Loc feet = player.location();
    Vec3 look = player.eyeLocation().direction();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    Vec3 along = flat.lengthSquared() < 1.0E-6D ? new Vec3(wall.x() + 0.5D - feet.x(), 0D, wall.z() + 0.5D - feet.z()).normalize()
        : flat.normalize();
    List<int[]> columns = new ArrayList<>();
    for (int step = 0; step < getConfig().routeWidth; step++) {
      int x = (int) Math.floor(wall.x() + 0.5D + along.x() * step);
      int z = (int) Math.floor(wall.z() + 0.5D + along.z() * step);
      if (columns.isEmpty() || columns.get(columns.size() - 1)[0] != x || columns.get(columns.size() - 1)[1] != z) {
        columns.add(new int[]{x, z});
      }
    }
    double maxRise = ledgeHeight(level);
    WorldRef world = player.world();
    BlockStateRef chalk = AdaptApi.platform().host().items().blockState(ROUTE_BLOCK);
    Loc stand = feet;
    int from = -1;
    int drawn = 0;
    while (true) {
      Ledge best = null;
      int bestColumn = -1;
      int low = (int) Math.ceil(stand.y() + getConfig().minimumRise - 1D);
      int high = (int) Math.floor(stand.y() + maxRise - 1D);
      for (int column = from + 1; column < columns.size(); column++) {
        for (int y = high; y >= low; y--) {
          Ledge ledge = ledge(player, stand, world.blockAt(columns.get(column)[0], y, columns.get(column)[1]), maxRise);
          if (ledge != null && ledge.top().y() - feet.y() <= getConfig().routeHeight
              && (best == null || ledge.top().y() > best.top().y())) {
            best = ledge;
            bestColumn = column;
          }
        }
      }
      if (best == null) {
        return drawn;
      }
      MarkViews.line(getId().toString(), "route-" + drawn, player, stand.add(0D, 0.05D, 0D), best.top().add(0D, 0.05D, 0D),
          chalk, SkillMaterial.AGILITY_AIR, getConfig().routeThickness, getConfig().routeTicks);
      stand = best.top();
      from = bestColumn;
      drawn++;
    }
  }

  /**
   * The ledge {@code block} offers a climber standing at {@code feet}: a solid block with two passable blocks over it,
   * its top within the rise and reach, inside the border, and when a player placed it, a top the climber may build on.
   */
  @Nullable Ledge ledge(PlayerRef player, Loc feet, BlockRef block, double maxRise) {
    if (!block.isSolid() || !block.relative(0, 1, 0).isPassable() || !block.relative(0, 2, 0).isPassable()) {
      return null;
    }
    double top = block.y() + 1D;
    double rise = top - feet.y();
    double dx = block.x() + 0.5D - feet.x();
    double dz = block.z() + 0.5D - feet.z();
    double reach = getConfig().horizontalReach;
    if (rise < getConfig().minimumRise || rise > maxRise || (dx * dx) + (dz * dz) > reach * reach) {
      return null;
    }
    Loc at = new Loc(feet.world(), block.x() + 0.5D, top, block.z() + 0.5D);
    if (!insideBorder(at)) {
      return null;
    }
    if (XpProvenance.wasPlaced(block) &&!canBlockPlace(player, block.relative(0, 1, 0).location())) {
      return null;
    }
    return new Ledge(block, at);
  }

  private boolean insideBorder(Loc at) {
    double margin = getConfig().borderMargin;
    WorldRef world = at.world();
    return world.isInsideBorder(at.position().add(margin, 0D, margin)) && world.isInsideBorder(at.position().add(-margin, 0D, -margin))
        && world.isInsideBorder(at.position().add(margin, 0D, -margin)) && world.isInsideBorder(at.position().add(-margin, 0D, margin));
  }

  private static boolean eligible(PlayerRef player) {
    GameMode mode = player.gameMode();
    return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !player.isFlying() && !player.isGliding()
        && !player.isSwimming() && player.vehicle() == null;
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  double ledgeHeight(int level) {
    return Math.max(getConfig().minimumRise, byLevel(getConfig().ledgeHeightByLevel, level));
  }

  /** A ledge to mantle onto: the block and the middle of its top face. */
  record Ledge(BlockRef block, Loc top) {
  }

  /** The air move a mantle was spent on; the next mantle waits for another move or the ground. */
  private record Spent(AgilityMoves.@Nullable Move move) {
  }

  /** The wall column a grounded look rests on, since when, and whether it was read already. */
  private record LookHold(int x, int z, long since, boolean read) {
  }

  private record ChunkKey(UUID world, int x, int z) {
    static ChunkKey of(Loc at) {
      return new ChunkKey(at.world().uid(), at.chunkX(), at.chunkZ());
    }
  }

  @ConfigDescription("Aim at a ledge as you jump or move through the air to pull yourself onto it; look at a wall to see the way up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest ledge top above your feet you can pull yourself onto, at levels 1, 2 and 3, in blocks.", impact = "Higher values climb taller steps in one mantle.")
    double[] ledgeHeightByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Lowest ledge top above your feet that counts as a ledge, in blocks.", impact = "Lower values mantle onto small steps a jump already clears.")
    double minimumRise = 1.6D;
    @ConfigDoc(value = "Farthest a ledge can be from your feet, measured flat, in blocks.", impact = "Higher values grab ledges from farther out.")
    double horizontalReach = 4D;
    @ConfigDoc(value = "How far your crosshair is traced for a ledge, in blocks.", impact = "Higher values find ledges farther along your look.")
    double lookReach = 5D;
    @ConfigDoc(value = "Time between two mantles, in milliseconds.", impact = "Lower values let you mantle again sooner at the same edge.")
    long mantleCooldownMillis = 600L;
    @ConfigDoc(value = "Time the landing after a mantle is kept from fall damage, at most, in milliseconds.", impact = "Higher values cover longer flights onto the ledge.")
    long landingGuardMillis = 3_000L;
    @ConfigDoc(value = "The ability level from which each mantle gives back one Air Dash charge.", impact = "Lower values give the refund sooner.")
    int dashRefundLevel = 2;
    @ConfigDoc(value = "Chunks entered for the first time that are remembered for a first climb.", impact = "Higher values keep more fresh ground waiting for its first climb.")
    int freshChunkMemory = 32;
    @ConfigDoc(value = "Time a grounded look must rest on a wall to read the climb, in milliseconds.", impact = "Lower values trace the route sooner.")
    long routeLookMillis = 500L;
    @ConfigDoc(value = "How far a grounded look reaches for a wall to read, in blocks.", impact = "Higher values read walls from farther away.")
    double routeLookReach = 6D;
    @ConfigDoc(value = "Highest the traced route climbs above your feet, in blocks.", impact = "Higher values trace taller climbs but scan more blocks.")
    double routeHeight = 24D;
    @ConfigDoc(value = "Columns along your look the route trace reads, starting at the wall.", impact = "Higher values follow climbs that lean farther back.")
    int routeWidth = 8;
    @ConfigDoc(value = "How long the traced route shows, in ticks.", impact = "Higher values keep the route up longer.")
    int routeTicks = 80;
    @ConfigDoc(value = "Time between two route traces, in milliseconds.", impact = "Lower values let you read climbs more often.")
    long routeCooldownMillis = 4_000L;
    @ConfigDoc(value = "Thickness of the traced route line, in blocks.", impact = "Higher values draw a bolder line.")
    double routeThickness = 0.06D;
    @ConfigDoc(value = "Distance a ledge must keep from the world border, in blocks.", impact = "Higher values refuse ledges farther from the border.")
    double borderMargin = 1D;
  }
}
