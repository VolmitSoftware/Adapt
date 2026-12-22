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
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.entity.EntityBreakDoorEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Chronos, first ability: anything you ever placed remembers itself. Blocks of yours an explosion or a
 * fire takes come back exactly as they were a few seconds later while you are online in that world, and mobs cannot
 * lift, break or tear out your blocks at all. Player explosives, player-lit fire and player breaks are never undone, so
 * raids still work. Placements are known through {@link OwnedPlacements}, so builds of any age count.
 */
public final class BuildMemory extends PairAbility<BuildMemory.Config> {
  private static final Id AIR = Id.minecraft("air");
  private static final Id FIRE = Id.minecraft("fire");
  private static final Id SOUL_FIRE = Id.minecraft("soul_fire");
  private static final Id TNT = Id.minecraft("tnt");
  private static final Id TNT_MINECART = Id.minecraft("tnt_minecart");
  private static final Id END_CRYSTAL = Id.minecraft("end_crystal");
  private final Map<Spot, Deque<Long>> restores = new ConcurrentHashMap<>();
  private final Map<Spot, Long> playerFires = new ConcurrentHashMap<>();

  public BuildMemory(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
  }

  /** A block position in one world. */
  private record Spot(UUID world, int x, int y, int z) {
    static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.x(), block.y(), block.z());
    }
  }

  /** One lost block: where, the state it had, and whether fire took it. */
  private record Lost(BlockRef block, BlockStateRef state, boolean burned) {
  }

  /** The blocks of one owner one event took. */
  private record Restore(List<Lost> blocks) {
  }

  @Override
  public void unregister() {
    restores.clear();
    playerFires.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().delayMillisByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().blocksPerEventByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockIgniteEvent e) {
    if (!e.isCancelled() && (e.player() != null || e.cause() == BlockIgniteEvent.Cause.FLINT)) {
      long now = AdaptApi.clock().millis();
      playerFires.values().removeIf((Long at) -> now - at > getConfig().playerFireMemoryMillis);
      playerFires.put(Spot.of(e.block()), now);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExplodeEvent e) {
    if (e.isCancelled() || playerExplosive(e.entity())) {
      return;
    }
    List<Lost> lost = new ArrayList<>();
    for (BlockRef block : e.blocks()) {
      lost.add(new Lost(block, block.state(), false));
    }
    for (BlockRef kept : remember(lost)) {
      e.blocks().remove(kept);
      kept.setType(AIR, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    if (e.isCancelled() || playerFireNear(e.block())) {
      return;
    }
    remember(List.of(new Lost(e.block(), e.block().state(), true)));
  }

  /** Endermen, Ravagers, Withers, silverfish and the like never change a block you placed. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityChangeBlockEvent e) {
    if (!e.isCancelled() && !(e.entity() instanceof PlayerRef) && getConfig().mobTypes.contains(e.entity().type().toString())
        && guarded(e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityBreakDoorEvent e) {
    BlockRef door = e.door();
    BlockRef other = door.relative("upper".equals(door.state().property("half")) ? BlockFace.DOWN : BlockFace.UP);
    if (!e.isCancelled() && (guarded(door) || (other.type().equals(door.type()) && guarded(other)))) {
      e.setCancelled(true);
    }
  }

  /** An owned block whose owner is online in its world with this ability. */
  private boolean guarded(BlockRef block) {
    return owner(block) != null;
  }

  private @Nullable PlayerRef owner(BlockRef block) {
    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    if (mark == null || !mark.type().equals(block.type())) {
      return null;
    }
    PlayerRef owner = AdaptApi.platform().host().player(mark.owner());
    return owner != null && owner.isOnline() && owner.world().uid().equals(block.world().uid()) && getActiveLevel(owner) > 0
        ? owner : null;
  }

  /** TNT a player lit, TNT minecarts and End crystals stay player raids and are never undone. */
  private boolean playerExplosive(EntityRef source) {
    if (source instanceof PlayerRef) {
      return true;
    }
    if (TNT.equals(source.type())) {
      return !getConfig().restorePlayerTnt && source.responsibleEntity() instanceof PlayerRef;
    }
    return !getConfig().restorePlayerTnt && (TNT_MINECART.equals(source.type()) || END_CRYSTAL.equals(source.type()));
  }

  private boolean playerFireNear(BlockRef block) {
    long now = AdaptApi.clock().millis();
    UUID world = block.world().uid();
    double radius = getConfig().playerFireRadius;
    for (Map.Entry<Spot, Long> fire : playerFires.entrySet()) {
      Spot at = fire.getKey();
      if (now - fire.getValue() <= getConfig().playerFireMemoryMillis && at.world().equals(world)
          && Math.abs(at.x() - block.x()) <= radius && Math.abs(at.y() - block.y()) <= radius
          && Math.abs(at.z() - block.z()) <= radius) {
        return true;
      }
    }
    return false;
  }

  /** Queues every owned block among {@code lost} for its owner's restore, up to the per-event cap; returns them. */
  private List<BlockRef> remember(List<Lost> lost) {
    Map<UUID, List<Lost>> byOwner = new HashMap<>();
    Map<UUID, PlayerRef> owners = new HashMap<>();
    for (Lost one : lost) {
      if (Erasing.keeps(one.block())) {
        continue;
      }
      PlayerRef owner = owner(one.block());
      if (owner == null) {
        continue;
      }
      List<Lost> queued = byOwner.computeIfAbsent(owner.uuid(), (UUID id) -> new ArrayList<>());
      if (queued.size() < byLevel(getConfig().blocksPerEventByLevel, getActiveLevel(owner))) {
        queued.add(one);
        owners.put(owner.uuid(), owner);
      }
    }
    List<BlockRef> kept = new ArrayList<>();
    for (Map.Entry<UUID, List<Lost>> entry : byOwner.entrySet()) {
      PlayerRef owner = owners.get(entry.getKey());
      List<Lost> blocks = entry.getValue();
      if (owner != null && !blocks.isEmpty() && fire(owner, null, blocks.getFirst().block().center(), false, new Restore(blocks))) {
        for (Lost one : blocks) {
          kept.add(one.block());
        }
      }
    }
    return kept;
  }

  @Override
  public Outcome run(BlockUse use) {
    Restore restore = context(Restore.class);
    if (restore == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    int ticks = (int) Math.max(1L, byLevel(getConfig().delayMillisByLevel, use.level()) / 50L);
    int shown = 0;
    for (Lost one : restore.blocks()) {
      if (shown++ < getConfig().shownPerEvent) {
        cue(one.block().center(), new FxCue(ArchitectDeclarations.Cues.BUILD_MEMORY, FxArgs.builder()
                .id("block", one.state().type()).integer("ticks", ticks).flag("back", false).build()),
            FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
            (FxEmitter fallback) -> fallback.particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.5F), 3, 0D, 0D, 0D,
                0.3D, 0D));
      }
    }
    List<Lost> pending = new ArrayList<>(restore.blocks());
    AdaptApi.scheduler().runAt(restore.blocks().getFirst().block().location(), () -> place(owner, pending, 0), ticks);
    addStat(owner, "architect.build-memory.remembered", restore.blocks().size());
    return Outcome.QUIET;
  }

  /**
   * Puts back up to the per-tick pace of {@code pending}; burned blocks still beside fire wait a second at a time, up
   * to the fire wait, before they are given up.
   */
  private void place(PlayerRef owner, List<Lost> pending, int waited) {
    if (!owner.isOnline() || getActiveLevel(owner) <= 0) {
      return;
    }
    long now = AdaptApi.clock().millis();
    List<Lost> burning = new ArrayList<>();
    int placed = 0;
    int shown = 0;
    Iterator<Lost> next = pending.iterator();
    while (next.hasNext() && placed < getConfig().blocksPerTick) {
      Lost one = next.next();
      next.remove();
      BlockRef block = one.block();
      if (!owner.world().uid().equals(block.world().uid())) {
        continue;
      }
      if (one.burned() && fireBeside(block)) {
        burning.add(one);
        continue;
      }
      if (!(block.isAir() || block.isReplaceable()) || !mayRestore(Spot.of(block), now)
          || !canBlockPlace(owner, block.location()) || !ProtectionProbes.attemptBlockPlaceProbe(owner, block)) {
        continue;
      }
      block.setState(one.state(), true);
      if (!block.type().equals(one.state().type())) {
        continue;
      }
      XpProvenance.recordPlacement(block, owner);
      restores.computeIfAbsent(Spot.of(block), (Spot spot) -> new ArrayDeque<>()).addLast(now);
      placed++;
      if (shown++ < getConfig().shownPerEvent) {
        back(owner, one);
      }
    }
    if (!pending.isEmpty()) {
      BlockRef at = pending.getFirst().block();
      List<Lost> rest = new ArrayList<>(pending);
      rest.addAll(burning);
      AdaptApi.scheduler().runAt(at.location(), () -> place(owner, rest, waited), 1);
    } else if (!burning.isEmpty() && waited + getConfig().fireRetryTicks <= getConfig().fireWaitTicks) {
      AdaptApi.scheduler().runAt(burning.getFirst().block().location(),
          () -> place(owner, burning, waited + getConfig().fireRetryTicks), getConfig().fireRetryTicks);
    }
  }

  /** A position restored the most times within the restore window is left alone, so a lasting fire cannot loop. */
  private boolean mayRestore(Spot spot, long now) {
    Deque<Long> times = restores.get(spot);
    if (times == null) {
      return true;
    }
    while (!times.isEmpty() && now - times.peekFirst() > getConfig().restoreWindowMillis) {
      times.pollFirst();
    }
    if (times.isEmpty()) {
      restores.remove(spot, times);
      return true;
    }
    return times.size() < getConfig().maxRestoresPerPositionPerWindow;
  }

  private static boolean fireBeside(BlockRef block) {
    for (int dx = -1; dx <= 1; dx++) {
      for (int dy = -1; dy <= 1; dy++) {
        for (int dz = -1; dz <= 1; dz++) {
          Id type = block.relative(dx, dy, dz).type();
          if (FIRE.equals(type) || SOUL_FIRE.equals(type)) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /** The block gathers back: its crumbs draw in with its place sound and one quiet clock tick. */
  private void back(PlayerRef owner, Lost one) {
    BlockRef block = one.block();
    Id sound = FreeClimb.materialSound(block, "place");
    cue(block.center(), new FxCue(ArchitectDeclarations.Cues.BUILD_MEMORY, FxArgs.builder()
            .id("block", one.state().type()).id("sound", sound).integer("ticks", getConfig().returnTicks).flag("back", true)
            .build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(one.state()), 6, 0.4D)
            .chord(sound, 0.8F, 1.0F, Id.minecraft("block.note_block.hat"), 0.2F, 1.5F));
    ArchitectPlain.packCard(this, block.center(), owner, PackLook.SAND_SMALL, SkillMaterial.CHRONOS_SAND, 0.9D,
        Quat.IDENTITY, getConfig().returnTicks);
  }

  @ConfigDescription("Blocks you placed that explosions or fire take grow back, and mobs cannot change them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Delay before a lost block comes back at levels 1, 2 and 3, in milliseconds.", impact = "Lower values repair sooner.")
    long[] delayMillisByLevel = {20_000L, 12_000L, 6_000L};
    @ConfigDoc(value = "Most blocks one explosion or fire restores per owner at levels 1, 2 and 3.", impact = "Higher values repair bigger holes.")
    int[] blocksPerEventByLevel = {128, 256, 512};
    @ConfigDoc(value = "Blocks put back per tick.", impact = "Higher values finish big repairs sooner and cost more per tick.")
    int blocksPerTick = 64;
    @ConfigDoc(value = "Whether TNT a player lit, TNT minecarts and End crystals are also undone.", impact = "On makes raids with explosives useless against owners who are online.")
    boolean restorePlayerTnt = false;
    @ConfigDoc(value = "How many times one position may be restored within the restore window before it is left alone.", impact = "Higher values let a lasting fire be undone more often.")
    int maxRestoresPerPositionPerWindow = 2;
    @ConfigDoc(value = "The window the restore count per position covers, in milliseconds.", impact = "Longer windows stop repeat restores for longer.")
    long restoreWindowMillis = 60_000L;
    @ConfigDoc(value = "How near a fire a player lit must be for a burn to count as theirs, in blocks.", impact = "Higher values leave more burns to a player's fire.")
    double playerFireRadius = 8D;
    @ConfigDoc(value = "How long a fire a player lit counts as theirs, in milliseconds.", impact = "Longer values leave more burns unrestored after a player lights a fire.")
    long playerFireMemoryMillis = 60_000L;
    @ConfigDoc(value = "Ticks between checks whether the fire beside a burned block is out.", impact = "Lower values restore sooner after the fire dies.")
    int fireRetryTicks = 20;
    @ConfigDoc(value = "Longest a burned block waits for the fire beside it to go out, in ticks.", impact = "Higher values restore after longer fires.")
    int fireWaitTicks = 1_200;
    @ConfigDoc(value = "Lost blocks per event that show their outline and return effect.", impact = "Higher values show more of a big repair and cost more to draw.")
    int shownPerEvent = 24;
    @ConfigDoc(value = "How long the return effect plays, in ticks.", impact = "Higher values linger longer.")
    int returnTicks = 10;
    @ConfigDoc(value = "Mob types whose block changes are refused on your blocks.", impact = "Add types to protect builds from more mobs.")
    List<String> mobTypes = new ArrayList<>(List.of("minecraft:enderman", "minecraft:ravager", "minecraft:wither",
        "minecraft:wither_skull", "minecraft:silverfish", "minecraft:zombie", "minecraft:zombie_villager",
        "minecraft:husk", "minecraft:drowned", "minecraft:vindicator", "minecraft:ender_dragon"));
  }
}
