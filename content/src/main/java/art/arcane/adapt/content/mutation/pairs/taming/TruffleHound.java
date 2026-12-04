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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTreasureHunter;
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
 * Taming leading Excavation, first ability: now and then an idle wolf of yours paws up a dirt, sand or gravel block
 * nearby, rolls your Treasure Hunter loot and brings it to you.
 */
public final class TruffleHound extends PairAbility<TruffleHound.Config> {
  private static final Set<String> SOFT = Set.of("dirt", "coarse_dirt", "grass_block", "sand", "red_sand", "gravel",
      "rooted_dirt", "podzol", "mud");
  private final WolfErrands errands = new WolfErrands();
  private final ExcavationLoot loot = new ExcavationLoot();
  private final Map<UUID, Long> dugAt = playerState();

  public TruffleHound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
    requires(TamingFetch.ID, ExcavationTreasureHunter.ID);
    setInterval(5000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().digMillisByLevel, level), 0), 1);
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
        || PetEvents.level(TamingFetch.ID, player) <= 0 || PetEvents.level(ExcavationTreasureHunter.ID, player) <= 0
        || errands.running(player.uuid()) > 0) {
      return Outcome.MISSED;
    }
    MobRef wolf = errands.idleWolf(player, getConfig().wolfRadius, player.location(), (MobRef candidate) -> true);
    BlockRef spot = wolf == null ? null : nearestBlock(wolf.location(), getConfig().digRadius,
        (Id type) -> type.isMinecraft() && SOFT.contains(type.path()));
    if (spot == null || Mutations.farmed(spot)) {
      return Outcome.MISSED;
    }
    dugAt.put(player.uuid(), now);
    Loc at = spot.location().add(0.5D, 1D, 0.5D);
    errands.send(player, wolf, at, null, getConfig().walkSpeed, getConfig().tripMillis, (MobRef digger) -> dig(player, at));
    return Outcome.INSTANT;
  }

  private @Nullable WolfErrands.Load dig(PlayerRef player, Loc at) {
    ExcavationLoot.Roll roll = loot.roll(ExcavationFinds.TREASURE_TABLE, ThreadLocalRandom.current());
    GuardFx.cue(this, at, TamingDeclarations.CUE_DIG, FxArgs.EMPTY, FxPriority.GAMEPLAY, player,
        (FxEmitter emitter) -> emitter.burst(Particles.POOF, 6, 0.3D));
    if (roll == null || roll.amount() <= 0) {
      return null;
    }
    ItemRef find = AdaptApi.platform().host().items().create(roll.material(), roll.amount());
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

  @ConfigDescription("Idle wolves dig up Treasure Hunter finds from soft ground near you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between two digs at levels 1, 2 and 3, in milliseconds.", impact = "Lower values dig more often.")
    long[] digMillisByLevel = {60_000L, 45_000L, 30_000L};
    @ConfigDoc(value = "Radius around you searched for an idle wolf, in blocks.", impact = "Higher values use farther wolves.")
    double wolfRadius = 16D;
    @ConfigDoc(value = "Radius around the wolf searched for soft ground, in blocks.", impact = "Higher values find ground farther away.")
    int digRadius = 6;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 15_000L;
  }
}
