package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import org.jetbrains.annotations.Nullable;

/**
 * Taming leading Discovery, second ability: an idle wolf of yours sniffs out suspicious sand and gravel nearby, even
 * buried, paws at the spot above it and brings you an Archaeologist find. The relic stays in place for your brush, and
 * each relic pays one companion find, whichever companion reached it.
 */
public final class RelicHound extends WolfErrandAbility<RelicHound.Config> {
  private static final Set<Id> SUSPICIOUS = Set.of(Id.minecraft("suspicious_sand"), Id.minecraft("suspicious_gravel"));
  private final Map<UUID, Long> dugAt = playerState();
  private final Map<String, Long> tried = new ConcurrentHashMap<>();

  public RelicHound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("suspicious_sand"));
    requires(TamingFetch.ID, DiscoveryArchaeologist.ID);
    setInterval(5000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().digMillisByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    tried.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    Long last = dugAt.get(player.uuid());
    if ((last != null && now - last < byLevel(getConfig().digMillisByLevel, use.level()))
        || PetEvents.level(TamingFetch.ID, player) <= 0 || PetEvents.level(DiscoveryArchaeologist.ID, player) <= 0
        || errands.running(player.uuid()) > 0) {
      return Outcome.MISSED;
    }
    MobRef wolf = availableWolf(player, getConfig().wolfRadius, player.location(), (MobRef candidate) -> true);
    Find find = wolf == null ? null : find(player, wolf.location(), (int) byLevel(getConfig().radiusByLevel, use.level()), now);
    if (find == null) {
      return Outcome.MISSED;
    }
    Loc at = find.digSpot().location().add(0.5D, 0D, 0.5D);
    if (!errands.send(player, wolf, at, null, getConfig().walkSpeed, getConfig().tripMillis,
        (MobRef digger) -> dig(player, find.relic(), find.digSpot()))) {
      return Outcome.MISSED;
    }
    tried.put(key(find.relic()), now);
    return Outcome.INSTANT;
  }

  private @Nullable WolfErrands.Load dig(PlayerRef player, BlockRef relic, BlockRef digSpot) {
    Id type = relic.type();
    if (!SUSPICIOUS.contains(type) || DiscoveryArchaeologist.companionFound(relic)) {
      return null;
    }
    DiscoveryArchaeologist.markCompanionFound(relic);
    dugAt.put(player.uuid(), System.currentTimeMillis());
    ItemRef find = DiscoveryArchaeologist.rollReward(ThreadLocalRandom.current().nextDouble() < getConfig().rareChance);
    GuardFx.cue(this, digSpot.location().add(0.5D, 0D, 0.5D), TamingDeclarations.CUE_DIG, FxArgs.builder().id("block", type).build(),
        FxPriority.GAMEPLAY, player, (FxEmitter emitter) -> emitter.burst(Particles.POOF, 6, 0.3D));
    return WolfErrands.stack(find, WolfErrands.toInventory());
  }

  /**
   * The nearest suspicious block within {@code radius} of the wolf, from the sniff depth below its feet to one above,
   * that no companion has worked, was not tried lately, the player may break, and has a dig spot the wolf can reach;
   * or null.
   */
  private @Nullable Find find(PlayerRef player, Loc wolf, int radius, long now) {
    tried.values().removeIf((Long at) -> now - at >= getConfig().triedMillis);
    Find nearest = null;
    double nearestSquared = Double.MAX_VALUE;
    int cx = wolf.blockX();
    int cy = wolf.blockY();
    int cz = wolf.blockZ();
    for (int dy = -getConfig().sniffDepth; dy <= 1; dy++) {
      for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
          double distanceSquared = (dx * dx) + (dy * dy) + (dz * dz);
          if (distanceSquared >= nearestSquared) {
            continue;
          }
          BlockRef relic = wolf.world().blockAt(cx + dx, cy + dy, cz + dz);
          if (!SUSPICIOUS.contains(relic.type()) || DiscoveryArchaeologist.companionFound(relic)
              || tried.containsKey(key(relic))) {
            continue;
          }
          BlockRef spot = digSpot(relic, cy);
          if (spot != null && canBlockBreak(player, relic.location())) {
            nearestSquared = distanceSquared;
            nearest = new Find(relic, spot);
          }
        }
      }
    }
    return nearest;
  }

  /**
   * The first passable block straight above {@code relic}, when it opens at the wolf's level: within two blocks of
   * {@code wolfY}, with headroom, and open all the way up to the wolf's head; null for a sealed pocket or a cavity.
   */
  private static @Nullable BlockRef digSpot(BlockRef relic, int wolfY) {
    BlockRef spot = relic.relative(0, 1, 0);
    while (spot.isSolid()) {
      if (spot.y() >= wolfY + 2) {
        return null;
      }
      spot = spot.relative(0, 1, 0);
    }
    if (spot.y() < wolfY - 2 || spot.y() > wolfY + 2 || !spot.relative(0, 1, 0).isPassable()) {
      return null;
    }
    for (int y = spot.y() + 2; y <= wolfY + 1; y++) {
      if (!spot.relative(0, y - spot.y(), 0).isPassable()) {
        return null;
      }
    }
    return spot;
  }

  private static String key(BlockRef block) {
    return block.world().uid() + ":" + block.x() + "," + block.y() + "," + block.z();
  }

  private record Find(BlockRef relic, BlockRef digSpot) {
  }

  @ConfigDescription("Stand a wolf up empty-handed to search for buried relics immediately. Idle wolves also search on their own and leave the relic for your brush.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius around the wolf searched for suspicious blocks at levels 1, 2 and 3, in blocks.", impact = "Higher values find relics farther away.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "How many blocks below a wolf's feet it sniffs for buried relics.", impact = "Higher values find relics buried deeper.")
    int sniffDepth = 6;
    @ConfigDoc(value = "How long a relic a wolf was sent for is skipped afterwards, in milliseconds.", impact = "Lower values send wolves back to a relic they could not reach sooner.")
    long triedMillis = 300_000L;
    @ConfigDoc(value = "Time between two digs at levels 1, 2 and 3, in milliseconds.", impact = "Lower values dig more often.")
    long[] digMillisByLevel = {60_000L, 45_000L, 30_000L};
    @ConfigDoc(value = "Chance a find is one of Archaeologist's rare rewards.", impact = "Higher values bring better finds.")
    double rareChance = 0.1D;
    @ConfigDoc(value = "Radius around you searched for an idle wolf, in blocks.", impact = "Higher values use farther wolves.")
    double wolfRadius = 16D;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 15_000L;
  }
}
