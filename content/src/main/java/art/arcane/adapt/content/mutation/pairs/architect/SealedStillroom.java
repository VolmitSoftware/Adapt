package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.content.adaptation.brewing.BrewingDuration;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Brewing, third ability: a brewing stand in a room you built yourself, walls, floor and roof all your
 * placements, brews faster, and its potions come out with Lingering Brew's longer times.
 */
public final class SealedStillroom extends PairAbility<SealedStillroom.Config> {
  private static final String CHANNEL = "architect/sealed_stillroom";
  private static final Rgb SEAL = Rgb.of(0xB58CFF);
  private static final int TRACE_TICKS = 30;
  private static final int MAX_TRACE = 96;
  private static final Id BREWING_STAND = Id.minecraft("brewing_stand");
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST,
      BlockFace.UP, BlockFace.DOWN};
  private final PlacedBlocks placed = new PlacedBlocks(4096);
  private final Map<BlockRef, Long> sealedChecked = new ConcurrentHashMap<>();
  private final Set<BlockRef> stands = ConcurrentHashMap.newKeySet();

  public SealedStillroom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().roomSizeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
      if (BREWING_STAND.equals(e.block().type()) && stands.size() < getConfig().maxStands) {
        stands.add(e.block());
      }
    }
  }

  @Override
  public void onTick() {
    for (BlockRef stand : List.copyOf(stands)) {
      if (placed.at(stand) == null) {
        stands.remove(stand);
        sealedChecked.remove(stand);
      } else if (stand.world().isChunkLoaded(stand.x() >> 4, stand.z() >> 4)) {
        AdaptApi.scheduler().runAt(stand.location(), () -> hurry(stand));
      }
    }
  }

  private void hurry(BlockRef stand) {
    Optional<BrewingStandRef> brewing = stand.brewingStand();
    PlacedBlocks.Placement placement = placed.at(stand);
    PlayerRef owner = placement == null ? null : AdaptApi.platform().host().player(placement.owner());
    if (brewing.isEmpty() || brewing.get().brewingTime() <= 1 || owner == null) {
      return;
    }
    int level = getActiveLevel(owner);
    if (level > 0 && sealed(stand, owner, level)) {
      int ticks = (int) Math.round(20D * byLevel(getConfig().fasterByLevel, level));
      TimePort time = TimePort.current();
      if (time.blocksAvailable() && time.accelerate(stand, 1.0D + ticks / 20.0D, 20)) {
        return;
      }
      brewing.get().setBrewingTime(Math.max(1, brewing.get().brewingTime() - ticks));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BrewEvent e) {
    PlacedBlocks.Placement placement = placed.at(e.block());
    PlayerRef owner = placement == null ? null : AdaptApi.platform().host().player(placement.owner());
    if (owner != null && getActiveLevel(owner) > 0 && sealed(e.block(), owner, getActiveLevel(owner))) {
      fire(owner, null, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null || BrewingDuration.extendAll(e.results(), 0D, getConfig().durationMultiplier, false) <= 0) {
      return Outcome.MISSED;
    }
    cue(e.block().center(), FxCue.of(ArchitectDeclarations.Cues.FILL_WAVE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.burst(Particles.WITCH, 8, 0.4D));
    return Outcome.INSTANT;
  }

  /**
   * True when the air around the stand is closed in within the room size, and every block closing it in is one the
   * owner placed. The answer is kept for a while per stand.
   */
  boolean sealed(BlockRef stand, PlayerRef owner, int level) {
    Long until = sealedChecked.get(stand);
    long now = System.currentTimeMillis();
    if (until != null && until > now) {
      return true;
    }
    int size = (int) byLevel(getConfig().roomSizeByLevel, level);
    List<BlockRef> walls = new ArrayList<>();
    boolean sealed = enclosed(stand, owner, size, walls);
    if (sealed) {
      if (until == null && ArchitectMarks.renders(owner)) {
        for (int i = 0; i < Math.min(MAX_TRACE, walls.size()); i++) {
          ArchitectMarks.block(owner, CHANNEL, walls.get(i), SEAL, TRACE_TICKS);
        }
      }
      sealedChecked.put(stand, now + getConfig().recheckMillis);
    } else {
      sealedChecked.remove(stand);
    }
    return sealed;
  }

  private boolean enclosed(BlockRef stand, PlayerRef owner, int size, List<BlockRef> walls) {
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(stand);
    seen.add(stand);
    int half = size / 2;
    int limit = size * size * size;
    while (!open.isEmpty()) {
      BlockRef next = open.poll();
      for (BlockFace side : SIDES) {
        BlockRef neighbor = next.relative(side);
        if (!seen.add(neighbor)) {
          continue;
        }
        if (Math.abs(neighbor.x() - stand.x()) > half || Math.abs(neighbor.y() - stand.y()) > size
            || Math.abs(neighbor.z() - stand.z()) > half || seen.size() > limit) {
          return false;
        }
        if (neighbor.isAir() || neighbor.isPassable() || BREWING_STAND.equals(neighbor.type())) {
          open.add(neighbor);
        } else if (!placed.placedBy(neighbor, owner.uuid())) {
          return false;
        } else {
          walls.add(neighbor);
        }
      }
    }
    return true;
  }

  @ConfigDescription("A brewing stand in a room you built brews faster and makes longer potions.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest room that counts at levels 1, 2 and 3, in blocks.", impact = "Higher values allow bigger stillrooms.")
    double[] roomSizeByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Share faster the stand brews at levels 1, 2 and 3.", impact = "Higher values finish brews sooner.")
    double[] fasterByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Times longer the potions from a sealed room last.", impact = "Higher values make longer potions.")
    double durationMultiplier = 1.25D;
    @ConfigDoc(value = "How long a room found sealed is trusted before it is checked again, in milliseconds.", impact = "Lower values notice a broken wall sooner at more cost.")
    long recheckMillis = 10_000L;
    @ConfigDoc(value = "Most brewing stands tracked on the server.", impact = "Higher values allow more stillrooms at more cost.")
    int maxStands = 256;
  }
}
