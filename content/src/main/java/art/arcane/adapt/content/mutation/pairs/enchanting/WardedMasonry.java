package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Architect, first ability: the blocks Builder's Wand faces, Chalk Line fills and Mason's Template
 * stamps place are warded against mob explosions, fire and endermen, for a level cost per block count. Wards hold per
 * player up to a cap, the oldest lapsing first.
 */
public final class WardedMasonry extends PairAbility<WardedMasonry.Config> {
  private static final DataKey<String> WARD = DataKey.adapt("enchanting-ward", DataCodecs.STRING);
  private static final int LONGS_PER_SPOT = 3;
  private static final int LEDGER_BYTES = 1 << 20;
  private static final List<BlockFace> TOUCHING = List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST);
  private static final Set<Id> BUILDERS = Set.of(ArchitectPlacement.ID, MasterBuilder.ID, ArchitectChalkLine.ID, Skyhook.ID);

  private final MutationStore.PlayerSlot<long[]> ledgerSlot = MutationStore.player(this, "wards", DataCodecs.LONG_ARRAY, LEDGER_BYTES);
  private final MutationStore.PlayerSlot<Integer> prepaidSlot = MutationStore.player(this, "prepaid", DataCodecs.INT, 8);
  private final Map<UUID, Ledger> ledgers = new ConcurrentHashMap<>();
  private Subscription placedHook = Subscription.NONE;

  public WardedMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
    statLore(v, byLevel(getConfig().blocksPerLevelByLevel, level), 2);
    statLore(v, onOff(level >= getConfig().handPlacedAtLevel), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    placedHook = BuildBatches.onPlaced(this::placed);
  }

  @Override
  public void unregister() {
    placedHook.cancel();
    placedHook = Subscription.NONE;
    super.unregister();
  }

  /** A pending ward: the blocks to ward and whether a build tool or a hand placed them. */
  private record Placed(List<BlockRef> blocks) {
  }

  private void placed(BuildBatch batch, BuildResult result) {
    PlayerRef player = batch.player();
    if (!isRuntimeRegistered() || !batch.paid() || !BUILDERS.contains(batch.owner().getId()) || result.blocks().isEmpty()
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, centre(result.blocks()), false, new Placed(result.blocks()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (e.isCancelled() || getActiveLevel(e.player()) < getConfig().handPlacedAtLevel) {
      return;
    }
    fire(e.player(), null, e.block().center(), false, new Placed(List.of(e.block())));
  }

  @Override
  public Outcome run(BlockUse use) {
    Placed placed = context(Placed.class);
    if (placed == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> warded = ward(use.player(), placed.blocks(), use.level());
    if (warded.isEmpty()) {
      return Outcome.MISSED;
    }
    double radius = 0.5D;
    Loc centre = centre(warded);
    for (BlockRef block : warded) {
      radius = Math.max(radius, block.center().position().distance(centre.position()) + 0.5D);
    }
    double reach = Math.min(radius, getConfig().shimmerRadiusCap);
    EnchantingCues.play(this, centre, EnchantingDeclarations.CUE_WARD_INSCRIBE,
        FxArgs.builder().number("radius", reach).integer("count", Math.min(warded.size(), getConfig().shimmerCountCap)).build(),
        FxPriority.TRANSITION, use.player(),
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, Math.min(warded.size(), getConfig().shimmerCountCap), reach * 0.5D, 0.3D,
            reach * 0.5D, 0.4D, 0.05D));
    return Outcome.QUIET;
  }

  private List<BlockRef> ward(PlayerRef player, List<BlockRef> blocks, int level) {
    int perLevel = Math.max(1, byLevel(getConfig().blocksPerLevelByLevel, level));
    int cap = Math.max(1, byLevel(getConfig().capByLevel, level));
    Ledger ledger = ledger(player);
    int credit = prepaidSlot.getOr(player, () -> 0);
    List<BlockRef> warded = new ArrayList<>(blocks.size());
    String owner = player.uuid().toString();
    for (BlockRef block : blocks) {
      if (block.isAir()) {
        continue;
      }
      if (credit <= 0) {
        if (!EnchantingBooks.spendLevels(player, 1)) {
          break;
        }
        credit = perLevel;
      }
      credit--;
      block.data().set(WARD, owner);
      ledger.add(new Spot(block.world().uid(), block.pos().asLong()));
      warded.add(block);
    }
    while (ledger.size() > cap) {
      lapse(ledger.removeOldest(), owner);
    }
    prepaidSlot.set(player, credit);
    save(player, ledger);
    return warded;
  }

  private static void lapse(Spot spot, String owner) {
    WorldRef world = AdaptApi.platform().host().world(spot.world());
    BlockPos pos = BlockPos.fromLong(spot.pos());
    if (world == null || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
      return;
    }
    BlockRef block = world.blockAt(pos);
    if (block.hasData() && owner.equals(block.data().get(WARD))) {
      block.data().remove(WARD);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    BlockRef block = e.block();
    if (!block.hasData() || !block.data().has(WARD)) {
      return;
    }
    String owner = block.data().get(WARD);
    block.data().remove(WARD);
    try {
      Ledger ledger = ledgers.get(UUID.fromString(owner));
      if (ledger != null) {
        ledger.remove(new Spot(block.world().uid(), block.pos().asLong()));
      }
    } catch (IllegalArgumentException ignored) {
      // A ward written by something else carries no owner we can find.
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExplodeEvent e) {
    if (e.blocks().isEmpty() || !(getConfig().wardsResistPlayerExplosives || mobCaused(e.entity()))) {
      return;
    }
    flash(e.blocks());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockExplodeEvent e) {
    if (e.blocks().isEmpty() || !getConfig().wardsResistPlayerExplosives) {
      return;
    }
    flash(e.blocks());
  }

  /** Drops every warded block from {@code blocks}, flashing glyphs on the first few. */
  private void flash(List<BlockRef> blocks) {
    int shown = 0;
    Iterator<BlockRef> each = blocks.iterator();
    while (each.hasNext()) {
      BlockRef block = each.next();
      if (!warded(block)) {
        continue;
      }
      each.remove();
      if (shown++ < getConfig().flashCap) {
        flashAt(block, shown == 1);
      }
    }
  }

  private void flashAt(BlockRef block, boolean voiced) {
    EnchantingCues.play(this, block.center(), EnchantingDeclarations.CUE_WARD_FLASH,
        FxArgs.builder().flag("voice", voiced).build(), FxPriority.COMBAT, null,
        (FxEmitter fx) -> {
          fx.particle(Particles.ENCHANT, 6, 0.4D, 0.4D, 0.4D, 0.5D, 0.05D);
          if (voiced) {
            fx.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.7F, 1.2F);
          }
        });
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBurnEvent e) {
    if (warded(e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockIgniteEvent e) {
    if (e.player() != null || e.cause() == BlockIgniteEvent.Cause.FLINT) {
      return;
    }
    if (warded(e.block())) {
      e.setCancelled(true);
      return;
    }
    for (BlockFace face : TOUCHING) {
      if (warded(e.block().relative(face))) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityChangeBlockEvent e) {
    if (changesWarded(e.entity()) && warded(e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Ledger ledger = ledgers.remove(e.player().uuid());
    if (ledger != null && ledger.dirty) {
      ledgerSlot.set(e.player(), ledger.encode());
    }
  }

  private boolean mobCaused(EntityRef source) {
    if (!contains(getConfig().mobExplosionTypes, source.type())) {
      return false;
    }
    return !(source instanceof ProjectileRef projectile) || !(projectile.shooter() instanceof PlayerRef);
  }

  private boolean changesWarded(EntityRef entity) {
    return contains(getConfig().mobChangerTypes, entity.type());
  }

  private static boolean contains(String[] paths, Id type) {
    for (String path : paths) {
      if (path.equals(type.path())) {
        return true;
      }
    }
    return false;
  }

  private static boolean warded(BlockRef block) {
    return block.hasData() && block.data().has(WARD);
  }

  private static Loc centre(List<BlockRef> blocks) {
    double x = 0D;
    double y = 0D;
    double z = 0D;
    for (BlockRef block : blocks) {
      x += block.x();
      y += block.y();
      z += block.z();
    }
    BlockRef first = blocks.get(0);
    int count = blocks.size();
    return first.center().add(x / count - first.x(), y / count - first.y(), z / count - first.z());
  }

  private Ledger ledger(PlayerRef player) {
    return ledgers.computeIfAbsent(player.uuid(), (UUID ignored) -> Ledger.decode(ledgerSlot.get(player)));
  }

  private void save(PlayerRef player, Ledger ledger) {
    if (ledgerSlot.set(player, ledger.encode())) {
      ledger.dirty = false;
    }
  }

  private record Spot(UUID world, long pos) {
  }

  /** A player's warded blocks, oldest first. */
  private static final class Ledger {
    private final LinkedHashSet<Spot> spots = new LinkedHashSet<>();
    private boolean dirty;

    synchronized void add(Spot spot) {
      spots.remove(spot);
      spots.add(spot);
      dirty = true;
    }

    synchronized void remove(Spot spot) {
      dirty |= spots.remove(spot);
    }

    synchronized int size() {
      return spots.size();
    }

    synchronized Spot removeOldest() {
      Iterator<Spot> oldest = spots.iterator();
      Spot spot = oldest.next();
      oldest.remove();
      dirty = true;
      return spot;
    }

    synchronized long[] encode() {
      long[] packed = new long[spots.size() * LONGS_PER_SPOT];
      int i = 0;
      for (Spot spot : spots) {
        packed[i++] = spot.world().getMostSignificantBits();
        packed[i++] = spot.world().getLeastSignificantBits();
        packed[i++] = spot.pos();
      }
      return packed;
    }

    static Ledger decode(long[] packed) {
      Ledger ledger = new Ledger();
      if (packed == null) {
        return ledger;
      }
      Set<Spot> seen = new HashSet<>();
      for (int i = 0; i + LONGS_PER_SPOT <= packed.length; i += LONGS_PER_SPOT) {
        Spot spot = new Spot(new UUID(packed[i], packed[i + 1]), packed[i + 2]);
        if (seen.add(spot)) {
          ledger.spots.add(spot);
        }
      }
      return ledger;
    }
  }

  @ConfigDescription("Blocks your Architect tools place are warded against mob explosions, fire and endermen.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most warded blocks per player at levels 1, 2 and 3; past it the oldest ward lapses first.", impact = "Higher values keep more of a build warded.")
    int[] capByLevel = {4096, 8192, 16384};
    @ConfigDoc(value = "Blocks one experience level of cost wards at levels 1, 2 and 3.", impact = "Higher values make warding cheaper.")
    int[] blocksPerLevelByLevel = {256, 192, 128};
    @ConfigDoc(value = "Ability level from which blocks you place by hand are warded too.", impact = "Lower values ward hand placements sooner.")
    int handPlacedAtLevel = 3;
    @ConfigDoc(value = "Whether wards also hold against player-lit TNT, TNT minecarts, end crystals, beds and respawn anchors.", impact = "On makes bases proof against player explosives too.")
    boolean wardsResistPlayerExplosives = false;
    @ConfigDoc(value = "Entity types whose explosions never break a ward; a fireball only counts when no player shot it.", impact = "Adding a type makes its blasts harmless to wards.")
    String[] mobExplosionTypes = {"creeper", "wither", "wither_skull", "fireball"};
    @ConfigDoc(value = "Entity types that cannot lift or smash a warded block.", impact = "Adding a type keeps it away from wards.")
    String[] mobChangerTypes = {"enderman", "wither"};
    @ConfigDoc(value = "Most warded blocks that flash glyphs in one blast.", impact = "Higher values draw more flashes per blast.")
    int flashCap = 6;
    @ConfigDoc(value = "Widest the placement shimmer spreads, in blocks.", impact = "Higher values let the shimmer cover bigger builds.")
    double shimmerRadiusCap = 8D;
    @ConfigDoc(value = "Most glints one placement shimmer draws.", impact = "Higher values draw a denser shimmer.")
    int shimmerCountCap = 12;
  }
}
