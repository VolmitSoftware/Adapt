package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Herbalism leading Nether, second ability: sneak and swap hands to grow a column of twisting vines up from your feet,
 * or weeping vines down beside the ledge you stand on, and climb it fast by holding jump or sneak. Cutting a vine ends
 * the column beyond it.
 */
public final class TwistingAscent extends PairAbility<TwistingAscent.Config> {
  static final String CUE = "twisting_ascent";
  static final String JOURNAL = "herbalism-nether-twisting-ascent";
  private static final Id TWISTING = Id.minecraft("twisting_vines");
  private static final Id TWISTING_BODY = Id.minecraft("twisting_vines_plant");
  private static final Id WEEPING = Id.minecraft("weeping_vines");
  private static final Id WEEPING_BODY = Id.minecraft("weeping_vines_plant");
  private static final Id CAP = Id.minecraft("nether_wart_block");

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, JOURNAL);
  private final Map<UUID, Column> columns = new ConcurrentHashMap<>();
  private final Map<UUID, Boolean> jumping = playerState();
  private final Map<UUID, Boolean> sneaking = playerState();

  public TwistingAscent(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("twisting_vines"));
    requires(Hellwalker.ID);
    setInterval(50L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(columns.keySet())) {
      drop(owner);
    }
    terrain.stop();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    drop(e.player().uuid());
    jumping.remove(e.player().uuid());
    sneaking.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    jumping.put(e.player().uuid(), e.input().jump());
    sneaking.put(e.player().uuid(), e.input().sneak());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !player.isSneaking() || getActiveLevel(player) <= 0) {
      return;
    }
    if (fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerSwapHandItemsEvent e = context(PlayerSwapHandItemsEvent.class);
    PlayerRef player = use.player();
    Column held = columns.get(player.uuid());
    if (e == null || held != null && held.live()) {
      return Outcome.MISSED;
    }
    Loc at = player.location();
    boolean up = at.pitch() <= getConfig().lookDegrees * -1D;
    if (!up && at.pitch() < getConfig().lookDegrees) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int height = byLevel(getConfig().heightByLevel, level);
    BlockRef feet = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
    List<TemporaryTerrain.BlockChange> plan = up ? growUp(feet, height) : growDown(feet, at, height);
    if (plan.size() < getConfig().shortest
        || !HerbalismHungryHippo.drain(player, this, getConfig().foodCost, HerbalismHungerShield.MIN_FOOD)) {
      return Outcome.MISSED;
    }
    Column column = new Column(player, up);
    int lifeTicks = byLevel(getConfig().lifeTicksByLevel, level);
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 0, false, true,
        (BlockRef broken) -> cut(column, broken));
    for (TemporaryTerrain.BlockChange change : plan) {
      TemporaryTerrain.Lease lease = terrain.place(player, List.of(change), lifeTicks, rules);
      if (lease != null) {
        column.leases.add(new Held(change.block(), lease));
      }
    }
    if (column.leases.isEmpty()) {
      return Outcome.MISSED;
    }
    columns.put(player.uuid(), column);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "herbalism.twisting_ascent.columns", 1);
    Loc base = plan.get(0).block().location();
    HerbalismFidelity.cue(this, base, CUE, FxArgs.builder().integer("blocks", column.leases.size())
            .flag("up", up).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .column(up ? Particles.WARPED_SPORE : Particles.CRIMSON_SPORE, 12, up ? 3D : -3D)
            .sound(Id.minecraft(up ? "block.weeping_vines.place" : "block.weeping_vines.step"), 0.8F, up ? 1.2F : 0.8F));
    return Outcome.QUIET;
  }

  /** Twisting vines from the feet up, stopping at the first block in the way. */
  private List<TemporaryTerrain.BlockChange> growUp(BlockRef feet, int height) {
    List<TemporaryTerrain.BlockChange> plan = new ArrayList<>();
    if (!solid(feet.relative(0, -1, 0))) {
      return plan;
    }
    for (int i = 0; i < height; i++) {
      BlockRef cell = feet.relative(0, i, 0);
      if (!open(cell)) {
        break;
      }
      plan.add(new TemporaryTerrain.BlockChange(cell, state(i == height - 1 || !open(feet.relative(0, i + 1, 0))
          ? TWISTING : TWISTING_BODY)));
    }
    return plan;
  }

  /** Weeping vines hanging from a knot above the open column the player faces off the ledge, down to the first block. */
  private List<TemporaryTerrain.BlockChange> growDown(BlockRef feet, Loc at, int height) {
    List<TemporaryTerrain.BlockChange> plan = new ArrayList<>();
    if (!solid(feet.relative(0, -1, 0))) {
      return plan;
    }
    double yaw = Math.toRadians(at.yaw());
    int fx = (int) Math.round(-Math.sin(yaw));
    int fz = (int) Math.round(Math.cos(yaw));
    int[][] sides = {{fx, fz}, {fz, -fx}, {-fz, fx}, {-fx, -fz}};
    for (int[] side : sides) {
      BlockRef top = feet.relative(side[0], 0, side[1]);
      BlockRef knot = top.relative(0, 1, 0);
      if (!open(top) || !open(top.relative(0, -1, 0)) || !open(knot) && !solid(knot)) {
        continue;
      }
      if (open(knot)) {
        plan.add(new TemporaryTerrain.BlockChange(knot, state(CAP)));
      }
      for (int i = 0; i < height; i++) {
        BlockRef cell = top.relative(0, -i, 0);
        if (!open(cell)) {
          break;
        }
        plan.add(new TemporaryTerrain.BlockChange(cell, state(i == height - 1 || !open(top.relative(0, -i - 1, 0))
            ? WEEPING : WEEPING_BODY)));
      }
      return plan;
    }
    return plan;
  }

  private static boolean open(BlockRef cell) {
    return cell.isAir() || cell.isReplaceable() && !cell.isLiquid();
  }

  private static boolean solid(BlockRef cell) {
    return cell.isSolid() && !cell.isLiquid();
  }

  private static BlockStateRef state(Id type) {
    return AdaptApi.platform().host().items().blockState(type);
  }

  /** A vine was cut: everything beyond it from the root wilts. */
  private void cut(Column column, BlockRef broken) {
    List<Held> beyond = new ArrayList<>();
    for (Held held : column.leases) {
      boolean past = column.up ? held.block.y() > broken.y() : held.block.y() < broken.y();
      if (past && held.block.x() == broken.x() && held.block.z() == broken.z()) {
        beyond.add(held);
      }
    }
    for (Held held : beyond) {
      held.lease.release();
      column.leases.remove(held);
    }
  }

  private void drop(UUID owner) {
    Column column = columns.remove(owner);
    if (column != null) {
      for (Held held : column.leases) {
        held.lease.release();
      }
    }
  }

  @Override
  public void onTick() {
    for (Map.Entry<UUID, Column> entry : columns.entrySet()) {
      Column column = entry.getValue();
      PlayerRef player = column.owner;
      if (!column.live()) {
        columns.remove(entry.getKey(), column);
        continue;
      }
      if (player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> carry(player, column));
      }
    }
  }

  /** Holding jump climbs the column, holding sneak lowers; either moves at the configured speed. */
  private void carry(PlayerRef rider, Column column) {
    if (!column.live() || getActiveLevel(column.owner) <= 0 || !column.covers(rider.location())) {
      return;
    }
    boolean jump = Boolean.TRUE.equals(jumping.get(rider.uuid()));
    boolean sneak = rider.isSneaking() || Boolean.TRUE.equals(sneaking.get(rider.uuid()));
    if (jump == sneak) {
      return;
    }
    double speed = jump ? getConfig().climbPerTick : -getConfig().climbPerTick;
    if (!rider.sendVerticalMotion(speed)) {
      Vec3 now = rider.velocity();
      rider.setVelocity(new Vec3(now.x(), speed, now.z()));
    }
    rider.setFallDistance(0F);
  }

  private record Held(BlockRef block, TemporaryTerrain.Lease lease) {
  }

  private static final class Column {
    final PlayerRef owner;
    final boolean up;
    final List<Held> leases = new CopyOnWriteArrayList<>();

    Column(PlayerRef owner, boolean up) {
      this.owner = owner;
      this.up = up;
    }

    boolean live() {
      for (Held held : leases) {
        if (held.lease.live()) {
          return true;
        }
      }
      return false;
    }

    boolean covers(Loc at) {
      Set<Long> keys = new HashSet<>();
      for (Held held : leases) {
        if (held.lease.live()) {
          keys.add(pack(held.block.x(), held.block.y(), held.block.z()));
        }
      }
      return keys.contains(pack(at.blockX(), at.blockY(), at.blockZ()))
          || keys.contains(pack(at.blockX(), at.blockY() + 1, at.blockZ()));
    }

    private static long pack(int x, int y, int z) {
      return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
    }
  }

  @ConfigDescription("Sneak and swap hands to grow a vine column up or down and climb it fast.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Column height in blocks at levels 1, 2 and 3.", impact = "Higher values climb further per use.")
    int[] heightByLevel = {12, 18, 24};
    @ConfigDoc(value = "How long a column lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the column longer.")
    int[] lifeTicksByLevel = {200, 300, 400};
    @ConfigDoc(value = "Blocks per tick a rider moves while holding jump or sneak in the column.", impact = "Higher values climb faster.")
    double climbPerTick = 0.6D;
    @ConfigDoc(value = "Food points one column costs.", impact = "Higher values cost more food per use.")
    double foodCost = 1D;
    @ConfigDoc(value = "Degrees above or below level the player must look for an up or down column.", impact = "Higher values leave a wider dead zone around level.")
    double lookDegrees = 25D;
    @ConfigDoc(value = "Fewest vines a column must grow to be worth the cost.", impact = "Higher values refuse short columns.")
    int shortest = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9_000L, 6_000L};
    }
  }
}
