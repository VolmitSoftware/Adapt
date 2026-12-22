package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.RayHit;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Unarmed leading Architect, first ability: an empty-handed use at a creature raises a ring of temporary tinted glass
 * round you and it, so nothing inside walks out and nothing outside walks in. Any player in the ring or touching it
 * punches a block out in one hit.
 */
public final class BrickRing extends PairAbility<BrickRing.Config> {
  static final Id CUE = UnarmedDeclarations.cue("brick_ring");
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "unarmed-architect-brick-ring");
  private final Map<UUID, Ring> rings = playerState();
  private Subscription ringKey = Subscription.NONE;

  public BrickRing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick_wall"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().secondsByLevel, level) * 1000D, 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    ringKey = BindingRoute.on(this, UnarmedDeclarations.BRICK_RING, this::cast);
  }

  @Override
  public void unregister() {
    ringKey.cancel();
    for (Ring ring : List.copyOf(rings.values())) {
      ring.close();
    }
    rings.clear();
    terrain.stop();
    super.unregister();
  }

  /** Whether a standing ring holds this block, for Hard Walls. */
  boolean raised(BlockRef block) {
    return terrain.owns(block);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() == InteractAction.RIGHT_CLICK_AIR && e.hand() == Hand.MAIN_HAND
        && BindingRoute.vanilla(e.player(), UnarmedDeclarations.BRICK_RING)) {
      cast(e.player());
    }
  }

  /** Platforms that send no empty-handed use at the air still send a use on the creature itself. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !(e.clicked() instanceof LivingRef target) || !UnarmedKit.emptyHanded(player)
        || getActiveLevel(player) <= 0 || !BindingRoute.vanilla(player, UnarmedDeclarations.BRICK_RING)
        || !(target instanceof PlayerRef || UnarmedKit.hostile(target)) || !canDamageTarget(player, target)
        || !readyToFire(player)) {
      return;
    }
    fire(player, target, player.location(), false, new Cast(midpoint(player.location(), target.location())));
  }

  private void cast(PlayerRef player) {
    if (!UnarmedKit.emptyHanded(player) || getActiveLevel(player) <= 0 || !readyToFire(player)) {
      return;
    }
    if (player.isSneaking()) {
      fire(player, null, player.location(), false, new Cast(player.location()));
      return;
    }
    LivingRef target = aimed(player);
    if (target != null) {
      fire(player, target, player.location(), false, new Cast(midpoint(player.location(), target.location())));
    }
  }

  /** The creature the player looks at within reach that they may hurt; null when none or a block is in the way. */
  private @Nullable LivingRef aimed(PlayerRef player) {
    Loc eye = player.eyeLocation();
    double reach = getConfig().targetRange;
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), reach, getConfig().aimWidth,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(player.uuid())
            && !entity.has(EntityTrait.ARMOR_STAND));
    if (hit == null || !(hit.entity() instanceof LivingRef target) || !canDamageTarget(player, target)) {
      return null;
    }
    double distance = eye.position().distance(hit.position());
    return player.world().rayTraceBlockHit(eye.position(), eye.direction(), distance, false) == null ? target : null;
  }

  /** Ring glass gives way to one hit from any player standing in the ring or touching it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    if (terrain.owns(e.block()) && reaches(e.player(), e.block())) {
      e.setInstaBreak(true);
    }
  }

  /** Nobody outside breaks in, whatever their tool. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    if (terrain.owns(e.block()) && !reaches(e.player(), e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Ring ring = rings.remove(e.player().uuid());
    if (ring != null) {
      ring.close();
    }
  }

  private boolean reaches(PlayerRef player, BlockRef block) {
    for (Ring ring : rings.values()) {
      if (ring.holds(block)) {
        return ring.within(player.location(), ring.radius + getConfig().reachMargin);
      }
    }
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Cast cast = context(Cast.class);
    PlayerRef player = use.player();
    if (cast == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    Loc center = cast.center();
    LivingRef target = use.target() instanceof LivingRef living ? living : null;
    double spread = target == null ? 0D : flat(player.location(), center) + c.insideMargin;
    int radius = Math.max(byLevel(c.radiusByLevel, use.level()), (int) Math.ceil(spread));
    int ticks = byLevel(c.secondsByLevel, use.level()) * 20;
    List<BlockRef> cells = plan(player, center, radius);
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    Ring old = rings.remove(player.uuid());
    if (old != null) {
      old.close();
    }
    Ring ring = new Ring(center, radius);
    int batch = Math.max(1, c.buildBlocksPerTick);
    int batches = (cells.size() + batch - 1) / batch;
    lay(player, ring, cells.subList(0, Math.min(batch, cells.size())), ticks);
    if (ring.leases.isEmpty() && batches <= 1) {
      return Outcome.MISSED;
    }
    rings.put(player.uuid(), ring);
    for (int index = 1; index < batches; index++) {
      List<BlockRef> part = cells.subList(index * batch, Math.min(cells.size(), (index + 1) * batch));
      int delay = index;
      AdaptApi.scheduler().runAt(center, () -> {
        if (rings.get(player.uuid()) == ring) {
          lay(player, ring, part, ticks - delay);
        }
      }, delay);
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(center, new FxCue(CUE, FxArgs.builder().number("radius", radius).integer("height", c.height)
            .integer("build", Math.max(c.riseTicks, batches)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .ring(Particles.dust(SkillMaterial.ARCHITECT_MORTAR, 0.8F), radius, 24, 0.1D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_PLACE, 0.9F, 0.9F)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.7F, 0.8F));
    return Outcome.QUIET;
  }

  /** The ring's cells, bottom row first, each column standing on the ground near the center's height. */
  private List<BlockRef> plan(PlayerRef player, Loc center, int radius) {
    Config c = getConfig();
    WorldRef world = center.world();
    ChalkWandItem.Point middle = new ChalkWandItem.Point(center.blockX(), center.blockY(), center.blockZ());
    ChalkWandItem.Plan plan = new ChalkWandItem.Plan(world.uid(),
        List.of(middle, new ChalkWandItem.Point(middle.x() + radius, middle.y(), middle.z())), ChalkWandItem.Plane.XZ);
    List<List<BlockRef>> rows = new ArrayList<>();
    for (int up = 0; up < c.height; up++) {
      rows.add(new ArrayList<>());
    }
    for (ChalkWandItem.Point column : ArchitectChalkFill.fill(ChalkWandItem.Mode.CIRCLE, plan,
        ArchitectChalkFill.Shape.OUTLINE, 1, 1, radius)) {
      int ground = ground(world, column.x(), center.blockY(), column.z());
      for (int up = 0; ground != Integer.MIN_VALUE && up < c.height && ground + up < world.maxHeight(); up++) {
        BlockRef cell = world.blockAt(column.x(), ground + up, column.z());
        if (cell.isAir() && canBlockPlace(player, cell.location())) {
          rows.get(up).add(cell);
        }
      }
    }
    List<BlockRef> cells = new ArrayList<>();
    rows.forEach(cells::addAll);
    return cells;
  }

  /** The first open cell standing on a solid block from a little above {@code y} down; MIN_VALUE when none. */
  private int ground(WorldRef world, int x, int y, int z) {
    for (int at = y + getConfig().snapUp; at >= y - getConfig().snapDown; at--) {
      if (at - 1 >= world.minHeight() && at < world.maxHeight() && world.blockAt(x, at, z).isAir()
          && world.blockAt(x, at - 1, z).isSolid()) {
        return at;
      }
    }
    return Integer.MIN_VALUE;
  }

  private void lay(PlayerRef player, Ring ring, List<BlockRef> cells, int ticks) {
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(TINTED_GLASS);
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      changes.add(new TemporaryTerrain.BlockChange(cell, glass));
    }
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, getConfig().playerGap, true, true, null);
    TemporaryTerrain.Lease lease = terrain.place(player, changes, Math.max(1, ticks), rules);
    if (lease != null) {
      ring.leases.add(lease);
    }
  }

  private static Loc midpoint(Loc a, Loc b) {
    return new Loc(a.world(), (a.x() + b.x()) / 2D, Math.min(a.y(), b.y()), (a.z() + b.z()) / 2D);
  }

  private static double flat(Loc a, Loc b) {
    return Math.hypot(a.x() - b.x(), a.z() - b.z());
  }

  private record Cast(Loc center) {
  }

  /** One standing ring: where it rose, how wide, and the leases that hold its glass. */
  private static final class Ring {
    private final Loc center;
    private final int radius;
    private final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();

    private Ring(Loc center, int radius) {
      this.center = center;
      this.radius = radius;
    }

    private boolean holds(BlockRef block) {
      for (TemporaryTerrain.Lease lease : leases) {
        if (lease.live() && lease.cells().contains(block)) {
          return true;
        }
      }
      return false;
    }

    private boolean within(Loc at, double reach) {
      return at.sameWorld(center) && flat(at, center) <= reach;
    }

    private void close() {
      for (TemporaryTerrain.Lease lease : leases) {
        lease.release();
      }
    }
  }

  @ConfigDescription("Use the air with empty hands at a creature to raise a ring of tinted glass round you and it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ring radius at levels 1, 2 and 3, in blocks.", impact = "Higher values give the fight more room.")
    int[] radiusByLevel = {4, 5, 6};
    @ConfigDoc(value = "Ring height in blocks.", impact = "Higher values stop more jumps and shots from outside.")
    int height = 3;
    @ConfigDoc(value = "How long the ring stands at levels 1, 2 and 3, in seconds.", impact = "Higher values hold the fight longer.")
    int[] secondsByLevel = {8, 10, 12};
    @ConfigDoc(value = "How far the creature you look at may be, in blocks.", impact = "Higher values raise rings round farther creatures.")
    double targetRange = 8D;
    @ConfigDoc(value = "Width of the look ray that finds the creature, in blocks.", impact = "Higher values forgive a rougher aim.")
    double aimWidth = 0.3D;
    @ConfigDoc(value = "Blocks inside the ring kept between its edge and you and the creature, when they stand farther apart than the radius allows.", impact = "Higher values widen rings round far creatures.")
    double insideMargin = 1.5D;
    @ConfigDoc(value = "Blocks past the radius from which a player can still punch a ring block out.", impact = "Higher values let players further out break in.")
    double reachMargin = 1D;
    @ConfigDoc(value = "Blocks of ring left open round other players.", impact = "Higher values leave wider gaps.")
    int playerGap = 1;
    @ConfigDoc(value = "Most ring blocks placed in one tick.", impact = "Lower values spread the build over more ticks.")
    int buildBlocksPerTick = 64;
    @ConfigDoc(value = "Ticks the rising glass takes to sweep round the ring in the effect.", impact = "Higher values slow the rise.")
    int riseTicks = 4;
    @ConfigDoc(value = "Blocks above the center a ring column may stand.", impact = "Higher values follow rising ground further.")
    int snapUp = 2;
    @ConfigDoc(value = "Blocks below the center a ring column may stand.", impact = "Higher values follow falling ground further.")
    int snapDown = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{45_000L, 40_000L, 35_000L};
    }
  }
}
