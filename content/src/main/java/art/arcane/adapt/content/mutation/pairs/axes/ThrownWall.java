package art.arcane.adapt.content.mutation.pairs.axes;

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
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.item.ItemRef;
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
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Axes leading Architect, second ability: a sneaking axe throw that hits a block, with a full block in the off hand,
 * raises a temporary wall of that block where the axe lands, square to the thrower's line of sight. Every block is paid
 * before it is placed and comes back to the thrower exactly once: when the wall dissolves or when the block is broken.
 */
public final class ThrownWall extends PairAbility<ThrownWall.Config> {
  private static final Id MODDED_HIT = Id.adapt("axes/pair/thrown_wall");
  private static final int LEASE_GRACE_TICKS = 40;
  private static final int OWED_BYTES = 128;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "axes-architect-thrown-wall");
  private final Map<UUID, Wall> walls = playerState();
  private final MutationStore.PlayerSlot<String> owed;

  public ThrownWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
    requires(Worldsplitter.ID);
    owed = MutationStore.player(this, "owed", DataCodecs.STRING, OWED_BYTES);
    AxesKit.onImpact(MODDED_HIT, this::impact);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    walls.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + "x" + byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, byLevel(getConfig().secondsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  /** Blocks of a wall that stood when the thrower left or the server stopped come back on their next join. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    Owed held = Owed.parse(owed.get(player));
    if (held != null && !walls.containsKey(player.uuid())) {
      owed.clear(player);
      give(player, held.item(), held.count());
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (impact.hitBlock() == null || impact.hitEntity() != null || getActiveLevel(player) <= 0
        || !AxesKit.thrownSneaking(player, impact.axe()) || !ArchitectPlacement.placeable(player.inventory().offHand())) {
      return;
    }
    fire(player, null, impact.at(), false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact impact = context(AxesKit.Impact.class);
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().offHand();
    BlockStateRef state = ArchitectBuilds.placedState(hand);
    if (impact == null || state == null || !ArchitectPlacement.placeable(hand)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int width = byLevel(getConfig().widthByLevel, level);
    int height = byLevel(getConfig().heightByLevel, level);
    Vec3 look = player.location().direction();
    boolean alongZ = Math.abs(look.x()) >= Math.abs(look.z());
    Loc at = impact.at();
    BlockRef center = ground(at.world().blockAt(at.blockX(), at.blockY(), at.blockZ()), getConfig().groundReach);
    List<List<BlockRef>> rows = new ArrayList<>(height);
    for (int row = 0; row < height; row++) {
      rows.add(new ArrayList<>(width));
    }
    for (int offset = -(width / 2); offset <= width / 2 - (width % 2 == 0 ? 1 : 0); offset++) {
      BlockRef column = ground(center.relative(alongZ ? 0 : offset, 0, alongZ ? offset : 0), getConfig().columnStep);
      for (int row = 0; row < height; row++) {
        rows.get(row).add(column.relative(0, row, 0));
      }
    }
    Id item = hand.type();
    ArchitectSupplyPayment payment = AxesArchitectBuild.payment(player);
    ItemRef unit = hand.copyWithAmount(1);
    List<List<TemporaryTerrain.BlockChange>> paid = new ArrayList<>(2);
    paid.add(new ArrayList<>());
    paid.add(new ArrayList<>());
    int split = (height + 1) / 2;
    boolean broke = false;
    for (int row = 0; row < height && !broke; row++) {
      for (BlockRef cell : rows.get(row)) {
        if (!AxesArchitectBuild.open(cell) || AxesArchitectBuild.occupied(cell) || !canBlockPlace(player, cell.location())) {
          continue;
        }
        if (payment.take(unit) == null) {
          broke = true;
          break;
        }
        paid.get(row < split ? 0 : 1).add(new TemporaryTerrain.BlockChange(cell, state));
      }
    }
    if (paid.get(0).isEmpty() && paid.get(1).isEmpty()) {
      return Outcome.MISSED;
    }
    Wall previous = walls.remove(player.uuid());
    if (previous != null) {
      dissolve(previous);
    }
    int life = byLevel(getConfig().secondsByLevel, level) * 20;
    Wall wall = new Wall(player.uuid(), item, center.location(), new CopyOnWriteArrayList<>(), new AtomicInteger());
    walls.put(player.uuid(), wall);
    raise(player, wall, paid.get(0), life);
    if (!paid.get(1).isEmpty()) {
      List<TemporaryTerrain.BlockChange> upper = paid.get(1);
      if (!AdaptApi.scheduler().runAt(wall.anchor(), () -> raise(player, wall, upper, life - 1), 1L)) {
        give(player, item, upper.size());
      }
    }
    AdaptApi.scheduler().runAt(wall.anchor(), () -> {
      if (walls.remove(wall.owner(), wall)) {
        dissolve(wall);
      }
    }, life);
    Vec3 along = alongZ ? new Vec3(0D, 0D, 1D) : new Vec3(1D, 0D, 0D);
    Loc base = wall.anchor().add(0.5D, 0D, 0.5D);
    Vec3 end = base.position().add(along.multiply(width * 0.5D));
    cue(base.add(along.x() * -width * 0.5D, 0D, along.z() * -width * 0.5D), new FxCue(AxesDeclarations.CUE_THROWN_WALL, FxArgs.builder().vector("along", along)
            .integer("width", width).integer("height", height).id("block", state.type()).flag("dissolve", false).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter plain) -> plain.line(Particles.dust(SkillMaterial.ARCHITECT_MORTAR, 1F), end.x(), end.y(), end.z(), width * 2)
            .particle(Particles.blockCrack(state), 12, 0D, 0.5D, 0D, 0.6D, 0.05D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.8F, 0.9F));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** Places one part of the wall; what the terrain refused goes straight back. */
  private void raise(PlayerRef player, Wall wall, List<TemporaryTerrain.BlockChange> changes, int life) {
    if (changes.isEmpty()) {
      return;
    }
    if (walls.get(wall.owner()) != wall || !player.isOnline()) {
      give(player, wall.item(), changes.size());
      return;
    }
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 1, true, true,
        (BlockRef broken) -> brokenEarly(wall));
    TemporaryTerrain.Lease lease = terrain.place(player, changes, Math.max(1, life) + LEASE_GRACE_TICKS, rules);
    int placed = lease == null ? 0 : lease.cells().size();
    if (lease != null) {
      wall.leases().add(lease);
    }
    wall.owed().addAndGet(placed);
    remember(player, wall);
    give(player, wall.item(), changes.size() - placed);
  }

  /** A wall block broken before the wall dissolves drops nothing and goes back to the thrower. */
  private void brokenEarly(Wall wall) {
    PlayerRef player = AdaptApi.platform().host().player(wall.owner());
    if (player == null || !player.isOnline() || wall.owed().getAndUpdate((int left) -> Math.max(0, left - 1)) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      remember(player, wall);
      give(player, wall.item(), 1);
    });
  }

  /** Puts the wall's spots back as they were and returns every block still standing. */
  private void dissolve(Wall wall) {
    int standing = 0;
    for (TemporaryTerrain.Lease lease : wall.leases()) {
      standing += lease.cells().size();
      lease.release();
    }
    int back = Math.min(wall.owed().getAndSet(0), standing);
    PlayerRef player = AdaptApi.platform().host().player(wall.owner());
    if (player == null || !player.isOnline()) {
      return;
    }
    Runnable refund = () -> {
      if (!walls.containsKey(wall.owner())) {
        owed.clear(player);
      }
      give(player, wall.item(), back);
    };
    if (AdaptApi.scheduler().owns(player)) {
      refund.run();
    } else {
      AdaptApi.scheduler().runEntity(player, refund);
    }
    cue(wall.anchor().add(0.5D, 0D, 0.5D), new FxCue(AxesDeclarations.CUE_THROWN_WALL, FxArgs.builder().vector("along", Vec3.ZERO)
            .integer("width", 1).integer("height", 1).id("block", wall.item()).flag("dissolve", true).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter plain) -> plain.burst(Particles.POOF, 6, 0.8D).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.2F));
  }

  private void remember(PlayerRef player, Wall wall) {
    int left = wall.owed().get();
    if (left <= 0) {
      owed.clear(player);
    } else {
      owed.set(player, wall.item() + "|" + left);
    }
  }

  private static void give(PlayerRef player, Id item, int count) {
    if (count <= 0) {
      return;
    }
    BuildPayment.give(player, List.of(AdaptApi.platform().host().items().create(item, count)));
  }

  /** The first open cell at or above solid ground near {@code start}, within {@code reach} up or down. */
  private static BlockRef ground(BlockRef start, int reach) {
    BlockRef cell = start;
    for (int step = 0; step < reach && !cell.isPassable(); step++) {
      cell = cell.relative(0, 1, 0);
    }
    WorldRef world = cell.world();
    for (int step = 0; step < reach && cell.y() > world.minHeight() && cell.relative(0, -1, 0).isPassable(); step++) {
      cell = cell.relative(0, -1, 0);
    }
    return cell;
  }

  /** One standing wall: its owner, block, anchor, leased parts and how many blocks are still owed back. */
  private record Wall(UUID owner, Id item, Loc anchor, List<TemporaryTerrain.Lease> leases, AtomicInteger owed) {
  }

  /** Blocks owed back from a wall that outlived its owner's session, as saved with the player. */
  private record Owed(Id item, int count) {
    static @Nullable Owed parse(@Nullable String text) {
      int split = text == null ? -1 : text.lastIndexOf('|');
      Id item = split <= 0 ? null : Id.tryParse(text.substring(0, split));
      if (item == null) {
        return null;
      }
      try {
        int count = Integer.parseInt(text.substring(split + 1));
        return count > 0 ? new Owed(item, count) : null;
      } catch (NumberFormatException malformed) {
        return null;
      }
    }
  }

  @ConfigDescription("A sneaking axe throw with a block in the off hand raises a temporary wall of it where the axe lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width in blocks at levels 1, 2 and 3.", impact = "Higher values cover more.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Wall height in blocks at levels 1, 2 and 3.", impact = "Higher values stop taller creatures and arcing shots.")
    int[] heightByLevel = {3, 3, 4};
    @ConfigDoc(value = "Seconds the wall stands at levels 1, 2 and 3.", impact = "Higher values keep cover up longer.")
    int[] secondsByLevel = {20, 30, 45};
    @ConfigDoc(value = "Blocks searched up or down from the impact for the ground.", impact = "Higher values find the ground under higher hits.")
    int groundReach = 4;
    @ConfigDoc(value = "Blocks each column may step up or down to follow uneven ground.", impact = "Higher values hug rougher ground.")
    int columnStep = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
