package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedKeys;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Herbalism, third ability: the Bow Key arms the next arrow, and where it lands a thicket of berry bushes
 * and vines grows outward in a ripple, slowing and scratching the creatures inside until it withers.
 */
public final class ThornSeed extends PairAbility<ThornSeed.Config> {
  private static final ProjectileMemo<UUID> SEEDS = ProjectileMemo.create();
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id VINE = Id.minecraft("vine");
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};
  private static final TemporaryTerrain.Rules RULES = new TemporaryTerrain.Rules(false, true, 0, false, true, null);
  private static final long TICK_MILLIS = 50L;
  private static final int PHASE_ARM = 0;
  private static final int PHASE_GROW = 1;
  private static final int PHASE_WITHER = 2;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "ranged-herbalism-thorn-seed");
  private final Map<UUID, Long> armed = playerState();
  private final Set<Thicket> thickets = ConcurrentHashMap.newKeySet();

  public ThornSeed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("vine"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Thicket thicket : List.copyOf(thickets)) {
      thicket.end();
    }
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int size = byLevel(getConfig().sizeByLevel, level);
    statLore(v, size + "x" + size, 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeTicksByLevel, level) * TICK_MILLIS, 0), 2);
    statLore(v, Format.pc(getConfig().slowShare, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !readyToFire(player)) {
      return;
    }
    PlayerRef pressed = RangedKeys.bowKey(e, this);
    if (pressed == null) {
      return;
    }
    armed.put(pressed.uuid(), AdaptApi.clock().tick() + getConfig().armTicks);
    cue(pressed, pressed.location().add(0D, 1D, 0D), PHASE_ARM, 0);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null) {
      return;
    }
    Long until = armed.remove(player.uuid());
    if (until != null && AdaptApi.clock().tick() <= until && getActiveLevel(player) > 0) {
      SEEDS.set(ArrowShots.arrow(e), player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    UUID owner = SEEDS.get(e.projectile());
    if (owner == null || e.isCancelled()) {
      return;
    }
    SEEDS.remove(e.projectile());
    PlayerRef player = ArrowShots.owner(e.projectile(), getConfig().projectiles);
    BlockRef at = e.hitBlock() != null ? e.hitBlock() : e.hitEntity() == null ? null
        : e.hitEntity().world().blockAt(e.hitEntity().location());
    if (player == null || !player.uuid().equals(owner) || at == null || getActiveLevel(player) <= 0
        || !player.world().equals(at.world())) {
      return;
    }
    fire(player, null, at.center(), false, new Landing(e.projectile(), at));
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    BlockStateRef bush = AdaptApi.platform().host().items().blockState(BUSH);
    if (landing == null || bush == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int size = byLevel(getConfig().sizeByLevel, use.level());
    int life = byLevel(getConfig().lifeTicksByLevel, use.level());
    BlockRef centre = landing.at;
    Map<Integer, List<TemporaryTerrain.BlockChange>> rings = new TreeMap<>();
    for (int dx = -(size / 2); dx <= size / 2; dx++) {
      for (int dz = -(size / 2); dz <= size / 2; dz++) {
        BlockRef ground = groundAt(centre.relative(dx, 0, dz));
        if (ground == null) {
          continue;
        }
        List<TemporaryTerrain.BlockChange> ring = rings.computeIfAbsent(Math.max(Math.abs(dx), Math.abs(dz)),
            (Integer ignored) -> new ArrayList<>());
        ring.add(new TemporaryTerrain.BlockChange(ground, bush.with("age", "1")));
        BlockStateRef vine = vineAt(ground.relative(BlockFace.UP));
        if (vine != null) {
          ring.add(new TemporaryTerrain.BlockChange(ground.relative(BlockFace.UP), vine));
        }
      }
    }
    // Establish an actual lease before spending the shot or affecting crops and creatures.
    Thicket thicket = new Thicket(player, centre, size / 2, life);
    int firstRing = -1;
    for (Map.Entry<Integer, List<TemporaryTerrain.BlockChange>> ring : rings.entrySet()) {
      if (thicket.lay(ring.getValue())) {
        firstRing = ring.getKey();
        break;
      }
    }
    if (firstRing < 0) {
      return Outcome.MISSED;
    }
    thickets.add(thicket);
    if (ArrowShots.movable(landing.arrow)) {
      landing.arrow.remove();
    }
    int grown = grow(player, centre, size / 2);
    for (Map.Entry<Integer, List<TemporaryTerrain.BlockChange>> ring : rings.entrySet()) {
      if (ring.getKey() <= firstRing) {
        continue;
      }
      long delay = (long) (ring.getKey() - firstRing) * getConfig().rippleTicks;
      if (delay <= 0L) {
        thicket.lay(ring.getValue());
      } else {
        AdaptApi.scheduler().runAt(centre.location(), () -> thicket.lay(ring.getValue()), delay);
      }
    }
    thicket.start();
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "ranged.thorn-seed.thickets", 1);
    if (grown > 0) {
      addStat(player, "ranged.thorn-seed.crops", grown);
    }
    cue(player, centre.center(), PHASE_GROW, size);
    return Outcome.QUIET;
  }

  /** Grows every crop in the footprint one stage; the growth helper stamps them so they pay no XP. */
  private int grow(PlayerRef player, BlockRef centre, int half) {
    int grown = 0;
    for (int dx = -half; dx <= half; dx++) {
      for (int dz = -half; dz <= half; dz++) {
        for (int dy = -getConfig().groundReach; dy <= getConfig().groundReach; dy++) {
          BlockRef block = centre.relative(dx, dy, dz);
          if (HerbalismGrowables.isCrop(block.type()) && !terrain.owns(block)
              && HerbalismGrowables.advance(this, player, block, getConfig().growStages)) {
            grown++;
          }
        }
      }
    }
    return grown;
  }

  /** The open cell nearest the landing height in this column that stands on a solid block. */
  private @Nullable BlockRef groundAt(BlockRef column) {
    for (int step = 0; step <= getConfig().groundReach * 2; step++) {
      int dy = (step + 1) / 2 * (step % 2 == 1 ? 1 : -1);
      BlockRef cell = column.relative(0, dy, 0);
      BlockRef below = cell.relative(BlockFace.DOWN);
      if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && below.isSolid() && !below.isLiquid()) {
        return cell;
      }
    }
    return null;
  }

  /** A vine in the cell, clinging to the solid sides around it, or null when none or it is not open. */
  private @Nullable BlockStateRef vineAt(BlockRef cell) {
    if (!getConfig().vines || !(cell.isAir() || cell.isReplaceable()) || cell.isLiquid()) {
      return null;
    }
    BlockStateRef vine = AdaptApi.platform().host().items().blockState(VINE);
    boolean clings = false;
    for (BlockFace side : SIDES) {
      BlockRef wall = cell.relative(side);
      if (wall.isSolid() && !wall.isLiquid()) {
        vine = vine == null ? null : vine.with(side.name().toLowerCase(Locale.ROOT), "true");
        clings = true;
      }
    }
    return clings ? vine : null;
  }

  private void cue(PlayerRef player, Loc at, int phase, int size) {
    cue(at, new FxCue(RangedPairCues.THORN_SEED, FxArgs.builder().integer("phase", phase).integer("size", size)
            .integer("ripple", getConfig().rippleTicks).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, phase == PHASE_ARM ? 3 : 8, 0.3D));
  }

  private record Landing(ProjectileRef arrow, BlockRef at) {
  }

  /** One grown thicket: its leases, and the pulse that slows and scratches what stands in it. */
  private final class Thicket {
    private final PlayerRef owner;
    private final BlockRef centre;
    private final int half;
    private final int life;
    private final List<TemporaryTerrain.Lease> leases = new ArrayList<>();
    private int age;
    private boolean over;
    private @Nullable TaskHandle task;

    Thicket(PlayerRef owner, BlockRef centre, int half, int life) {
      this.owner = owner;
      this.centre = centre;
      this.half = half;
      this.life = life;
    }

    boolean lay(List<TemporaryTerrain.BlockChange> changes) {
      if (over || !owner.isOnline() || getActiveLevel(owner) <= 0) {
        return false;
      }
      TemporaryTerrain.Lease lease = terrain.place(owner, changes, life, RULES);
      if (lease == null) {
        return false;
      }
      leases.add(lease);
      return true;
    }

    void start() {
      task = AdaptApi.scheduler().repeatAt(centre.location(), this::pulse, getConfig().pulseTicks, getConfig().pulseTicks);
    }

    private void pulse() {
      age += getConfig().pulseTicks;
      if (over || !owner.isOnline() || !owner.world().equals(centre.world()) || getActiveLevel(owner) <= 0
          || age > life + getConfig().rippleTicks * (half + 1)) {
        end();
        return;
      }
      WorldRef world = centre.world();
      Box area = new Box(centre.x() - half, centre.y() - getConfig().groundReach, centre.z() - half,
          centre.x() + half + 1D, centre.y() + getConfig().groundReach + 2D, centre.z() + half + 1D);
      boolean hurt = age % Math.max(1, getConfig().damageTicks) < getConfig().pulseTicks;
      for (EntityRef found : world.entitiesIn(area, (EntityRef entity) -> entity instanceof LivingRef && !(entity instanceof PlayerRef))) {
        LivingRef mob = (LivingRef) found;
        if (!mob.isValid() || mob.isDead() || TargetRules.isBoss(mob) || !standingInThorns(world.blockAt(mob.location()))
            || !TargetRules.harmable(ThornSeed.this, owner, mob)) {
          continue;
        }
        AdaptAttributeService.get().applyTimed(mob, getId().toString(), "thorn", Attributes.MOVEMENT_SPEED,
            -getConfig().slowShare, AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().pulseTicks + getConfig().slowGraceTicks);
        if (hurt) {
          mob.damage(getConfig().thornDamage, BUSH, owner);
        }
      }
    }

    private boolean standingInThorns(BlockRef feet) {
      for (TemporaryTerrain.Lease lease : leases) {
        if (lease.holds(feet)) {
          return true;
        }
      }
      return false;
    }

    void end() {
      if (over) {
        return;
      }
      over = true;
      if (task != null) {
        task.cancel();
      }
      boolean standing = false;
      for (TemporaryTerrain.Lease lease : leases) {
        standing |= lease.live();
        lease.release();
      }
      leases.clear();
      thickets.remove(this);
      if (standing) {
        cue(owner, centre.center(), PHASE_WITHER, half * 2 + 1);
      }
    }
  }

  @ConfigDescription("The Bow Key arms the next arrow; where it lands a thicket of thorns grows and slows and scratches what walks in.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = "Width of the square thicket at levels 1, 2 and 3.", impact = "Higher values cover a wider field.")
    int[] sizeByLevel = {5, 7, 9};
    @ConfigDoc(value = "Ticks the thicket stands at levels 1, 2 and 3.", impact = "Higher values keep the field up longer.")
    int[] lifeTicksByLevel = {200, 240, 300};
    @ConfigDoc(value = "Ticks after the Bow Key within which the next arrow carries the seed.", impact = "Higher values give more time to loose.")
    int armTicks = 100;
    @ConfigDoc(value = "Ticks between each ring of the ripple as the thicket grows outward.", impact = "Higher values grow the thicket more slowly.")
    int rippleTicks = 2;
    @ConfigDoc(value = "Blocks above and below the landing the thicket looks for ground and crops.", impact = "Higher values follow uneven ground farther.")
    int groundReach = 3;
    @ConfigDoc(value = "Whether vines cling to walls beside the bushes.", impact = "Off leaves bushes only.")
    boolean vines = true;
    @ConfigDoc(value = "Share of its speed a creature in the thicket loses.", impact = "Higher values hold creatures nearer to a stop.")
    double slowShare = 0.6D;
    @ConfigDoc(value = "Damage a creature in the thicket takes each damage interval.", impact = "Higher values make the thicket hurt more.")
    double thornDamage = 1D;
    @ConfigDoc(value = "Ticks between thorn damage.", impact = "Lower values hurt more often.")
    int damageTicks = 20;
    @ConfigDoc(value = "Ticks between checks of what stands in the thicket.", impact = "Lower values react faster at more cost.")
    int pulseTicks = 10;
    @ConfigDoc(value = "Ticks the slow outlasts one check.", impact = "Higher values keep a creature slowed a moment after it leaves.")
    int slowGraceTicks = 5;
    @ConfigDoc(value = "Growth stages each crop in the thicket gains.", impact = "Higher values ripen crops faster.")
    int growStages = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
