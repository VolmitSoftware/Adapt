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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.adaptation.nether.upgraded.WitherKing;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Herbalism leading Nether, first ability: a mob you kill while it burns or withers, or a Wither King skull that lands,
 * blooms a patch of wither roses that wither whatever walks through them. A mob that dies withered inside a patch grows
 * the next one and resets the old timer, up to a few patches a kill.
 */
public final class WitherGarden extends PairAbility<WitherGarden.Config> {
  static final String CUE = "wither_garden";
  static final String JOURNAL = "herbalism-nether-wither-garden";
  private static final String HOOK = "herbalism-nether-wither-garden";
  private static final Id ROSE = Id.minecraft("wither_rose");
  private static final Id WITHER = Id.minecraft("wither");

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, JOURNAL);
  private final Map<UUID, List<Patch>> patches = new ConcurrentHashMap<>();

  public WitherGarden(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
    setInterval(500L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rosesByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeTicksByLevel, level) * 50L, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    NetherSkullToss.onImpact(HOOK, (NetherSkullToss.Impact impact) -> {
      PlayerRef thrower = impact.thrower();
      if (isRuntimeRegistered() && getActiveLevel(thrower) > 0 && works(WitherKing.ID, thrower)) {
        fire(thrower, null, impact.at(), false, new Bloom(impact.at(), null));
      }
    });
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(patches.keySet())) {
      wilt(owner);
    }
    terrain.stop();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    wilt(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = e.killer();
    if (killer == null) {
      UUID lit = NetherBurn.ignitedBy(victim);
      killer = lit == null ? null : AdaptApi.platform().host().player(lit);
    }
    if (killer == null || victim instanceof PlayerRef || getActiveLevel(killer) <= 0 || !fed(killer)) {
      return;
    }
    boolean withered = victim.hasEffect(WITHER);
    if (!withered && !NetherBurn.burningOrSeared(victim)) {
      return;
    }
    Loc at = victim.location();
    Patch parent = withered ? patchAt(killer.uuid(), at) : null;
    fire(killer, victim, at, Mutations.farmed(killer, victim), new Bloom(at, parent));
  }

  private boolean fed(PlayerRef player) {
    return works(Brimstone.ID, player) || works(WitherKing.ID, player);
  }

  private @Nullable Patch patchAt(UUID owner, Loc at) {
    for (Patch patch : patches.getOrDefault(owner, List.of())) {
      if (patch.lease.live() && patch.cells.contains(key(at.blockX(), at.blockY(), at.blockZ()))) {
        return patch;
      }
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    Bloom bloom = context(Bloom.class);
    PlayerRef player = use.player();
    if (bloom == null) {
      return Outcome.MISSED;
    }
    int chain = bloom.parent == null ? 1 : bloom.parent.chain + 1;
    if (chain > getConfig().maxChain) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int lifeTicks = byLevel(getConfig().lifeTicksByLevel, level);
    List<BlockRef> spots = spots(bloom.at, byLevel(getConfig().rosesByLevel, level));
    if (spots.isEmpty()) {
      return Outcome.MISSED;
    }
    BlockStateRef rose = AdaptApi.platform().host().items().blockState(ROSE);
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
    for (BlockRef spot : spots) {
      changes.add(new TemporaryTerrain.BlockChange(spot, rose));
    }
    TemporaryTerrain.Lease lease = terrain.place(player, changes, lifeTicks, rules());
    if (lease == null || lease.cells().isEmpty()) {
      return Outcome.MISSED;
    }
    List<Patch> owned = patches.computeIfAbsent(player.uuid(), (UUID id) -> new CopyOnWriteArrayList<>());
    while (owned.size() >= getConfig().maxPatches) {
      Patch oldest = owned.remove(0);
      oldest.lease.release();
    }
    Patch patch = new Patch(player, lease, chain, AdaptApi.clock().tick() + lifeTicks, level);
    for (BlockRef cell : lease.cells()) {
      patch.cells.add(key(cell.x(), cell.y(), cell.z()));
    }
    owned.add(patch);
    if (bloom.parent != null && bloom.parent.lease.live()) {
      long gap = patch.expiresAt - bloom.parent.expiresAt;
      if (gap > 0L) {
        bloom.parent.lease.extend((int) gap);
        bloom.parent.expiresAt = patch.expiresAt;
      }
    }
    addStat(player, "herbalism.wither_garden.patches", 1);
    HerbalismFidelity.cue(this, bloom.at, CUE, FxArgs.builder().integer("roses", lease.cells().size())
            .integer("chain", chain).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.SOUL, 8, 0, 0.3D, 0, 0.8D, 0.03D)
            .particle(Particles.ASH, 10, 0, 0.5D, 0, 0.9D, 0.02D)
            .sound(Sounds.BLOCK_GRASS_PLACE, 0.8F, 0.6F));
    return Outcome.QUIET;
  }

  /** Open cells standing on solid ground within two blocks of the body, the body's own cell first. */
  private List<BlockRef> spots(Loc at, int wanted) {
    WorldRef world = at.world();
    int cx = at.blockX();
    int cy = at.blockY();
    int cz = at.blockZ();
    int reach = getConfig().reach;
    List<BlockRef> found = new ArrayList<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        for (int dy = 1; dy >= -2; dy--) {
          BlockRef cell = world.blockAt(cx + dx, cy + dy, cz + dz);
          BlockRef floor = cell.relative(0, -1, 0);
          if ((cell.isAir() || cell.isReplaceable() && !cell.isLiquid()) && floor.isSolid() && !floor.isLiquid()) {
            found.add(cell);
            break;
          }
        }
      }
    }
    found.sort((BlockRef a, BlockRef b) -> Integer.compare(distance(a, cx, cz), distance(b, cx, cz)));
    return found.size() > wanted ? new ArrayList<>(found.subList(0, wanted)) : found;
  }

  private static int distance(BlockRef cell, int cx, int cz) {
    int dx = cell.x() - cx;
    int dz = cell.z() - cz;
    return dx * dx + dz * dz;
  }

  private static TemporaryTerrain.Rules rules() {
    return new TemporaryTerrain.Rules(false, true, 0, false, true, null);
  }

  private static long key(int x, int y, int z) {
    return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
  }

  @Override
  public void onTick() {
    for (List<Patch> owned : patches.values()) {
      for (Patch patch : owned) {
        if (!patch.lease.live()) {
          owned.remove(patch);
          continue;
        }
        List<BlockRef> cells = patch.lease.cells();
        if (!cells.isEmpty()) {
          AdaptApi.scheduler().runAt(cells.get(0).location(), () -> touch(patch));
        }
      }
    }
  }

  /** Withers hostile mobs and rival players standing in a rose cell; the owner and their allies are spared the rose's own sting. */
  private void touch(Patch patch) {
    if (!patch.lease.live()) {
      return;
    }
    PlayerRef owner = patch.owner;
    List<BlockRef> cells = patch.lease.cells();
    int minX = Integer.MAX_VALUE;
    int minY = Integer.MAX_VALUE;
    int minZ = Integer.MAX_VALUE;
    int maxX = Integer.MIN_VALUE;
    int maxY = Integer.MIN_VALUE;
    int maxZ = Integer.MIN_VALUE;
    for (BlockRef cell : cells) {
      minX = Math.min(minX, cell.x());
      minY = Math.min(minY, cell.y());
      minZ = Math.min(minZ, cell.z());
      maxX = Math.max(maxX, cell.x());
      maxY = Math.max(maxY, cell.y());
      maxZ = Math.max(maxZ, cell.z());
    }
    Box box = new Box(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
    Set<Long> inside = new HashSet<>(patch.cells);
    for (EntityRef entity : cells.get(0).world().entitiesIn(box, (EntityRef found) -> found instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      Loc feet = living.location();
      if (living.isDead() || !inside.contains(key(feet.blockX(), feet.blockY(), feet.blockZ()))) {
        continue;
      }
      if (TargetRules.isAlly(owner, living)) {
        shield(living);
        continue;
      }
      boolean rival = living instanceof PlayerRef;
      if ((!rival && !living.has(EntityTrait.ENEMY)) || TargetRules.claimed(living) && !rival
          || !TargetRules.harmable(this, owner, living)) {
        continue;
      }
      living.addEffect(EffectInstance.of(WITHER, getConfig().witherTicks, getConfig().witherAmplifier));
    }
  }

  /** The vanilla rose gives its own short Wither I to anything touching it; it is lifted from the owner's side. */
  private void shield(LivingRef ally) {
    EffectInstance effect = ally.effect(WITHER);
    if (effect != null && effect.amplifier() == 0 && effect.durationTicks() <= getConfig().roseStingTicks) {
      ally.removeEffect(WITHER);
    }
  }

  private void wilt(UUID owner) {
    List<Patch> owned = patches.remove(owner);
    if (owned != null) {
      for (Patch patch : owned) {
        patch.lease.release();
      }
    }
  }

  private record Bloom(Loc at, @Nullable Patch parent) {
  }

  private static final class Patch {
    final PlayerRef owner;
    final TemporaryTerrain.Lease lease;
    final int chain;
    final int level;
    final Set<Long> cells = ConcurrentHashMap.newKeySet();
    long expiresAt;

    Patch(PlayerRef owner, TemporaryTerrain.Lease lease, int chain, long expiresAt, int level) {
      this.owner = owner;
      this.lease = lease;
      this.chain = chain;
      this.expiresAt = expiresAt;
      this.level = level;
    }
  }

  @ConfigDescription("Burning or withered kills and landed Wither King skulls bloom wither roses that wither what walks through them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wither roses in one patch at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    int[] rosesByLevel = {3, 5, 8};
    @ConfigDoc(value = "How long a patch lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the hazard longer.")
    int[] lifeTicksByLevel = {200, 300, 400};
    @ConfigDoc(value = "Most patches one player keeps at once; the oldest wilts for a new one.", impact = "Higher values let more of a fight stay covered.")
    int maxPatches = 3;
    @ConfigDoc(value = "Most patches one kill's chain grows, counting the first.", impact = "Higher values let a fight in the roses spread further.")
    int maxChain = 3;
    @ConfigDoc(value = "Blocks from the body or impact a rose may grow.", impact = "Higher values scatter the roses wider.")
    int reach = 2;
    @ConfigDoc(value = "Duration of the Wither a touching mob gets, in ticks, refreshed while it stays.", impact = "Higher values keep the wither on longer after leaving.")
    int witherTicks = 40;
    @ConfigDoc(value = "Wither amplifier a touching mob gets; 1 is Wither II.", impact = "Higher values deal more wither damage.")
    int witherAmplifier = 1;
    @ConfigDoc(value = "Longest vanilla rose Wither I, in ticks, lifted from the owner and allies standing in a patch.", impact = "Raise it only if the owner is still stung.")
    int roseStingTicks = 40;
  }
}
