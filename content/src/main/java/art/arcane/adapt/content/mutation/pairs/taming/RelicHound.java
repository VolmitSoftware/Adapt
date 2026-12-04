package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Taming leading Discovery, second ability: an idle wolf of yours sniffs out suspicious sand and gravel nearby, digs it
 * up and brings you what Archaeologist would have found.
 */
public final class RelicHound extends PairAbility<RelicHound.Config> {
  private static final Set<Id> SUSPICIOUS = Set.of(Id.minecraft("suspicious_sand"), Id.minecraft("suspicious_gravel"));
  private final WolfErrands errands = new WolfErrands();
  private final Map<UUID, Long> dugAt = playerState();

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
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    errands.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    errands.on(e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    errands.abort(e.player().uuid());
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
    MobRef wolf = errands.idleWolf(player, getConfig().wolfRadius, player.location(), (MobRef candidate) -> true);
    BlockRef spot = wolf == null ? null : nearestBlock(wolf.location(), (int) byLevel(getConfig().radiusByLevel, use.level()),
        SUSPICIOUS::contains);
    if (spot == null || !canBlockBreak(player, spot.location())) {
      return Outcome.MISSED;
    }
    dugAt.put(player.uuid(), now);
    Loc at = spot.location().add(0.5D, 1D, 0.5D);
    errands.send(player, wolf, at, null, getConfig().walkSpeed, getConfig().tripMillis, (MobRef digger) -> dig(player, spot));
    return Outcome.INSTANT;
  }

  private @Nullable WolfErrands.Load dig(PlayerRef player, BlockRef spot) {
    Id type = spot.type();
    if (!SUSPICIOUS.contains(type)) {
      return null;
    }
    spot.setType(Id.minecraft(type.path().equals("suspicious_sand") ? "sand" : "gravel"), false);
    ItemRef find = DiscoveryArchaeologist.rollReward(ThreadLocalRandom.current().nextDouble() < getConfig().rareChance);
    GuardFx.cue(this, spot.location().add(0.5D, 1D, 0.5D), TamingDeclarations.CUE_DIG, FxArgs.builder().id("block", type).build(),
        FxPriority.GAMEPLAY, player, (FxEmitter emitter) -> emitter.burst(Particles.POOF, 6, 0.3D));
    return WolfErrands.stack(find, WolfErrands.toOwner());
  }

  /** A block of {@code kinds} with air above it within {@code radius} of {@code center}, at most a few layers down; or null. */
  private static @Nullable BlockRef nearestBlock(Loc center, int radius, Predicate<Id> kinds) {
    BlockRef nearest = null;
    double nearestSquared = Double.MAX_VALUE;
    int cx = center.blockX();
    int cy = center.blockY();
    int cz = center.blockZ();
    for (int dy = -3; dy <= 1; dy++) {
      for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
          BlockRef block = center.world().blockAt(cx + dx, cy + dy, cz + dz);
          if (!kinds.test(block.type()) || !center.world().blockAt(cx + dx, cy + dy + 1, cz + dz).isPassable()) {
            continue;
          }
          double distanceSquared = (dx * dx) + (dy * dy) + (dz * dz);
          if (distanceSquared < nearestSquared) {
            nearestSquared = distanceSquared;
            nearest = block;
          }
        }
      }
    }
    return nearest;
  }

  @ConfigDescription("Idle wolves dig up suspicious sand and gravel near you and bring the finds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius around the wolf searched for suspicious blocks at levels 1, 2 and 3, in blocks.", impact = "Higher values find relics farther away.")
    double[] radiusByLevel = {8D, 12D, 16D};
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
