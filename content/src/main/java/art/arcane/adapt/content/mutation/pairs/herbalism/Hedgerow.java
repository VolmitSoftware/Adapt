package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDefaultCost;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.blocks.HerbalismFuel;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Herbalism leading Blocking, first ability: planting Living Wall grows a hedge of leaves and vines out of the shield,
 * paid in saplings or seeds. Hostile mobs in front of it cannot jump and are slowed. The hedge withers when the wall
 * comes down, when its own life runs out or when the owner leaves, and the next one waits out a cooldown.
 */
public final class Hedgerow extends PairAbility<Hedgerow.Config> {
  static final String CUE = "hedgerow";
  static final String JOURNAL = "herbalism-blocking-hedgerow";
  private static final Id LEAVES = Id.minecraft("oak_leaves");
  private static final Id VINE = Id.minecraft("vine");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id GROUNDED = Id.adapt("herbalism/hedgerow");
  private static final Id VINE_PLACE = Id.minecraft("block.vine.place");

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, JOURNAL);
  private final Map<UUID, Hedge> hedges = new ConcurrentHashMap<>();
  private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();
  private Subscription walls = Subscription.NONE;

  public Hedgerow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_leaves"));
    requires(LivingWall.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeMillisByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    walls = LivingWall.onWall(new LivingWall.WallListener() {
      @Override
      public void planted(PlayerRef owner, List<BlockRef> glass) {
        Hedgerow.this.planted(owner);
      }

      @Override
      public void lifted(PlayerRef owner, boolean pickedUp) {
        wither(owner.uuid(), true);
      }
    });
  }

  @Override
  public void unregister() {
    walls.cancel();
    for (UUID owner : List.copyOf(hedges.keySet())) {
      wither(owner, false);
    }
    terrain.stop();
    readyAt.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    wither(e.player().uuid(), false);
    readyAt.remove(e.player().uuid());
  }

  private void planted(PlayerRef owner) {
    if (getActiveLevel(owner) <= 0 || hedges.containsKey(owner.uuid())
        || readyAt.getOrDefault(owner.uuid(), 0L) > AdaptApi.clock().millis()) {
      return;
    }
    LivingWall wall = PairAbility.owned(LivingWall.ID, LivingWall.class);
    LivingWall.Span span = wall == null ? null : wall.span(owner.uuid());
    if (span != null && !span.blocks().isEmpty()) {
      fire(owner, null, span.center(), false, span);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingWall.Span span = context(LivingWall.Span.class);
    PlayerRef player = use.player();
    if (span == null || hedges.containsKey(player.uuid())) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Vec3 facing = cardinal(span.facing());
    Loc center = span.center();
    WorldRef world = center.world();
    BlockRef base = world.blockAt((int) Math.floor(center.x()), (int) Math.floor(center.y()), (int) Math.floor(center.z()));
    int width = byLevel(getConfig().widthByLevel, level);
    int height = byLevel(getConfig().heightByLevel, level);
    TreeMap<Integer, List<TemporaryTerrain.BlockChange>> waves = plan(base, facing, width, height);
    if (waves.isEmpty() || !pay(player)) {
      return Outcome.MISSED;
    }
    int lifeTicks = (int) (byLevel(getConfig().lifeMillisByLevel, level) / 50L);
    Hedge hedge = new Hedge(player, center, facing, width, height, base.y(), level);
    hedges.put(player.uuid(), hedge);
    int last = waves.lastKey();
    for (Map.Entry<Integer, List<TemporaryTerrain.BlockChange>> wave : waves.entrySet()) {
      int delay = last == 0 ? 0 : (int) Math.round(wave.getKey() * (double) getConfig().growTicks / last);
      List<TemporaryTerrain.BlockChange> changes = wave.getValue();
      Runnable grow = () -> {
        if (hedges.get(player.uuid()) == hedge && !hedge.withering) {
          TemporaryTerrain.Lease lease = terrain.place(player, changes, lifeTicks + getConfig().growTicks, rules());
          if (lease != null) {
            hedge.leases.add(lease);
          }
        }
      };
      if (delay <= 0) {
        grow.run();
      } else {
        AdaptApi.scheduler().runAt(center, grow, delay);
      }
    }
    hedge.zone = AdaptApi.scheduler().repeatAt(center, () -> zone(hedge), 1L, getConfig().zoneIntervalTicks);
    AdaptApi.scheduler().runAt(center, () -> {
      if (hedges.get(player.uuid()) == hedge) {
        wither(player.uuid(), true);
      }
    }, lifeTicks);
    cue(hedge, false);
    addStat(player, "herbalism.hedgerow.hedges", 1);
    return Outcome.QUIET;
  }

  /** The hedge's cells by growth wave: the shield block first, then outward and upward one block a wave. */
  private TreeMap<Integer, List<TemporaryTerrain.BlockChange>> plan(BlockRef base, Vec3 facing, int width, int height) {
    Vec3 lateral = new Vec3(-facing.z(), 0D, facing.x());
    BlockStateRef leaves = AdaptApi.platform().host().items().blockState(LEAVES).with("persistent", "true");
    BlockStateRef vine = AdaptApi.platform().host().items().blockState(VINE).with(face(facing.multiply(-1D)), "true");
    TreeMap<Integer, List<TemporaryTerrain.BlockChange>> waves = new TreeMap<>();
    int half = width / 2;
    for (int offset = -half; offset <= half; offset++) {
      for (int row = 0; row < height; row++) {
        BlockRef cell = base.relative((int) lateral.x() * offset, row, (int) lateral.z() * offset);
        if (!open(cell)) {
          continue;
        }
        int wave = Math.abs(offset) + row;
        waves.computeIfAbsent(wave, (Integer ignored) -> new ArrayList<>()).add(new TemporaryTerrain.BlockChange(cell, leaves));
        if (row == height - 1 && Math.abs(offset) % 2 == 1) {
          BlockRef hang = cell.relative((int) facing.x(), 0, (int) facing.z());
          if (open(hang)) {
            waves.computeIfAbsent(wave + 1, (Integer ignored) -> new ArrayList<>()).add(new TemporaryTerrain.BlockChange(hang, vine));
          }
        }
      }
    }
    return waves;
  }

  /** Air, or grass, flowers and snow: never a block someone would miss, never a fluid. */
  private boolean open(BlockRef cell) {
    if (cell.isAir()) {
      return true;
    }
    return !cell.isLiquid() && (cell.isReplaceable() || getConfig().plants.contains(cell.type().toString()));
  }

  private static TemporaryTerrain.Rules rules() {
    return new TemporaryTerrain.Rules(false, false, 1, true, true, null);
  }

  /** Saplings first; seeds or crops when there are too few saplings. Nothing is taken when neither is enough. */
  private boolean pay(PlayerRef player) {
    int saplings = getConfig().saplingCost;
    Map<Id, Integer> held = new LinkedHashMap<>();
    ItemRef unit = null;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && sapling(item.type())) {
        held.merge(item.type(), item.amount(), Integer::sum);
        if (unit == null) {
          unit = item.copyWithAmount(1);
        }
      }
    }
    int total = 0;
    for (int count : held.values()) {
      total += count;
    }
    if (total >= saplings) {
      AbilityDefaultCost cost = () -> {
        int taken = 0;
        for (Map.Entry<Id, Integer> entry : held.entrySet()) {
          if (taken < saplings) {
            taken += player.inventory().removeItem(entry.getKey(), Math.min(saplings - taken, entry.getValue()));
          }
        }
        return taken >= saplings;
      };
      return payItemCost(player, "fuel", unit, saplings, cost);
    }
    return HerbalismFuel.take(player, this, getConfig().fuelCost);
  }

  static boolean sapling(Id type) {
    String path = type.path();
    return path.endsWith("_sapling") || path.equals("mangrove_propagule");
  }

  /** Every pass: hostile mobs in the band in front of the hedge are slowed and cannot jump; those that left can again. */
  private void zone(Hedge hedge) {
    if (hedges.get(hedge.owner.uuid()) != hedge || hedge.withering) {
      return;
    }
    PlayerRef owner = hedge.owner;
    double depth = byLevel(getConfig().slowDepthByLevel, hedge.level);
    Vec3 plane = hedge.center.position().add(hedge.facing.multiply(0.5D));
    Vec3 far = plane.add(hedge.facing.multiply(depth));
    Vec3 lateral = new Vec3(-hedge.facing.z(), 0D, hedge.facing.x()).multiply(hedge.width / 2D + 0.5D);
    Vec3 a = plane.add(lateral);
    Vec3 b = far.subtract(lateral);
    Box box = new Box(Math.min(a.x(), b.x()), hedge.baseY - 1D, Math.min(a.z(), b.z()),
        Math.max(a.x(), b.x()), hedge.baseY + hedge.height + 1D, Math.max(a.z(), b.z()));
    Set<UUID> inside = new HashSet<>();
    int ticks = getConfig().zoneEffectTicks;
    for (EntityRef entity : hedge.center.world().entitiesIn(box, (EntityRef found) -> found instanceof LivingRef)) {
      LivingRef mob = (LivingRef) entity;
      if (mob instanceof PlayerRef || mob.isDead() || !mob.has(EntityTrait.ENEMY) || TargetRules.claimed(mob)
          || !TargetRules.harmable(this, owner, mob)) {
        continue;
      }
      inside.add(mob.uuid());
      boolean grounded = mob.hasAttribute(Attributes.JUMP_STRENGTH) && mob.setTransientModifier(Attributes.JUMP_STRENGTH,
          new AttributeMod(GROUNDED, -1D, AttributeOperation.ADD_MULTIPLIED_TOTAL));
      if (grounded) {
        hedge.grounded.put(mob.uuid(), mob);
      }
      int amplifier = grounded ? getConfig().slownessAmplifier : getConfig().slownessAmplifier + 1;
      mob.addEffect(EffectInstance.of(SLOWNESS, ticks, amplifier));
    }
    for (Map.Entry<UUID, LivingRef> held : List.copyOf(hedge.grounded.entrySet())) {
      if (!inside.contains(held.getKey())) {
        free(hedge, held.getKey(), held.getValue());
      }
    }
  }

  private static void free(Hedge hedge, UUID id, LivingRef mob) {
    hedge.grounded.remove(id);
    if (mob.isValid()) {
      AdaptApi.scheduler().runEntity(mob, () -> mob.removeModifier(Attributes.JUMP_STRENGTH, GROUNDED));
    }
  }

  /**
   * Ends the owner's hedge: with {@code shrink} the leaves go back wave by wave from the tips to the shield, otherwise
   * all at once. The cooldown starts either way.
   */
  private void wither(UUID owner, boolean shrink) {
    Hedge hedge = hedges.remove(owner);
    if (hedge == null) {
      return;
    }
    hedge.withering = true;
    if (hedge.zone != null) {
      hedge.zone.cancel();
    }
    for (Map.Entry<UUID, LivingRef> held : List.copyOf(hedge.grounded.entrySet())) {
      free(hedge, held.getKey(), held.getValue());
    }
    List<TemporaryTerrain.Lease> leases = List.copyOf(hedge.leases);
    int count = leases.size();
    for (int index = 0; index < count; index++) {
      TemporaryTerrain.Lease lease = leases.get(index);
      int delay = shrink && count > 1 ? (int) Math.round((count - 1 - index) * (double) getConfig().shrinkTicks / (count - 1)) : 0;
      if (delay <= 0) {
        lease.release();
      } else if (!AdaptApi.scheduler().runAt(hedge.center, lease::release, delay)) {
        lease.release();
      }
    }
    long cooldown = getConfig().cooldownMillis;
    readyAt.put(owner, AdaptApi.clock().millis() + cooldown);
    if (hedge.owner.isOnline()) {
      HudStatus.cooldown(hedge.owner, this, cooldown);
      if (shrink) {
        cue(hedge, true);
      }
    }
  }

  private void cue(Hedge hedge, boolean wither) {
    FxArgs args = FxArgs.builder().integer("width", hedge.width).integer("height", hedge.height)
        .vector("facing", hedge.facing).integer("ticks", wither ? getConfig().shrinkTicks : getConfig().growTicks)
        .flag("wither", wither).build();
    HerbalismFidelity.cue(this, hedge.center, CUE, args, FxPriority.GAMEPLAY, FxKind.AESTHETIC, hedge.owner,
        (FxEmitter fx) -> {
          fx.burst(wither ? Particles.COMPOSTER : Particles.HAPPY_VILLAGER, Math.min(16, hedge.width * 2), hedge.width / 2D);
          if (wither) {
            fx.sound(Sounds.BLOCK_AZALEA_LEAVES_BREAK, 0.8F, 0.9F);
          } else {
            fx.chord(Sounds.BLOCK_AZALEA_LEAVES_PLACE, 0.9F, 0.9F, VINE_PLACE, 0.6F, 1.0F);
          }
        });
  }

  private static Vec3 cardinal(Vec3 direction) {
    if (Math.abs(direction.x()) >= Math.abs(direction.z())) {
      return new Vec3(direction.x() >= 0D ? 1D : -1D, 0D, 0D);
    }
    return new Vec3(0D, 0D, direction.z() >= 0D ? 1D : -1D);
  }

  private static String face(Vec3 toward) {
    if (Math.abs(toward.x()) >= Math.abs(toward.z())) {
      return toward.x() >= 0D ? "east" : "west";
    }
    return toward.z() >= 0D ? "south" : "north";
  }

  private static final class Hedge {
    private final PlayerRef owner;
    private final Loc center;
    private final Vec3 facing;
    private final int width;
    private final int height;
    private final int baseY;
    private final int level;
    private final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();
    private final Map<UUID, LivingRef> grounded = new ConcurrentHashMap<>();
    private volatile TaskHandle zone;
    private volatile boolean withering;

    private Hedge(PlayerRef owner, Loc center, Vec3 facing, int width, int height, int baseY, int level) {
      this.owner = owner;
      this.center = center;
      this.facing = facing;
      this.width = width;
      this.height = height;
      this.baseY = baseY;
      this.level = level;
    }
  }

  @ConfigDescription("Planting Living Wall grows a hedge from your saplings or seeds; hostile mobs in front of it cannot jump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hedge width in blocks at levels 1, 2 and 3, centred on the shield.", impact = "Higher values cover a wider front.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Hedge height in blocks at levels 1, 2 and 3.", impact = "Higher values hide taller players and stop more climbing.")
    int[] heightByLevel = {3, 4, 4};
    @ConfigDoc(value = "Longest the hedge stands at levels 1, 2 and 3, in milliseconds; it withers sooner when the wall comes down.", impact = "Higher values keep the cover up longer.")
    long[] lifeMillisByLevel = {30_000L, 45_000L, 60_000L};
    @ConfigDoc(value = "How far in front of the hedge hostile mobs cannot jump and are slowed at levels 1, 2 and 3, in blocks.", impact = "Higher values hold mobs farther out.")
    double[] slowDepthByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Saplings one hedge costs, taken before seeds.", impact = "Higher values make each hedge dearer.")
    int saplingCost = 4;
    @ConfigDoc(value = "Seeds or crops one hedge costs when you carry too few saplings.", impact = "Higher values make each hedge dearer.")
    int fuelCost = 8;
    @ConfigDoc(value = "Wait after a hedge withers before the next can grow, in milliseconds.", impact = "Lower values allow hedges more often.")
    long cooldownMillis = 20_000L;
    @ConfigDoc(value = "Ticks the hedge takes to grow from the shield to its tips.", impact = "Lower values raise the cover faster.")
    int growTicks = 40;
    @ConfigDoc(value = "Ticks the hedge takes to shrink back when it withers.", impact = "Lower values clear the way faster.")
    int shrinkTicks = 20;
    @ConfigDoc(value = "Ticks between passes over the band in front of the hedge.", impact = "Lower values catch mobs sooner at a small cost.")
    int zoneIntervalTicks = 10;
    @ConfigDoc(value = "Ticks each pass keeps a mob slowed.", impact = "Higher values keep mobs slowed a little after they leave.")
    int zoneEffectTicks = 15;
    @ConfigDoc(value = "Slowness amplifier in front of the hedge (1 is Slowness II); one higher where the game has no jump strength attribute.", impact = "Higher values slow mobs more.")
    int slownessAmplifier = 1;
    @ConfigDoc(value = "Plants the hedge may grow over besides air, grass and snow, as namespaced ids; each comes back when the hedge withers.", impact = "Remove a plant to keep the hedge off it.")
    List<String> plants = new ArrayList<>(List.of("minecraft:dandelion", "minecraft:poppy", "minecraft:blue_orchid",
        "minecraft:allium", "minecraft:azure_bluet", "minecraft:red_tulip", "minecraft:orange_tulip",
        "minecraft:white_tulip", "minecraft:pink_tulip", "minecraft:oxeye_daisy", "minecraft:cornflower",
        "minecraft:lily_of_the_valley", "minecraft:pink_petals"));
  }
}
