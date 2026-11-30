package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Discovery, first ability: a golem following you outlines chests and spawners all around itself,
 * as Keen Eye does. At level 3 it waits at the first chest it finds until you catch up.
 */
public final class ScoutGolem extends PairAbility<ScoutGolem.Config> {
  private final Map<UUID, Loc> waiting = new ConcurrentHashMap<>();

  public ScoutGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    boolean waits = use.level() >= getConfig().waitLevel;
    int found = 0;
    for (GolemHandle golem : Golems.near(owner, getConfig().followRadius, (GolemHandle h) -> h.state().mode() == GolemMode.FOLLOW)) {
      if (found >= getConfig().maxHighlights) {
        break;
      }
      MobRef body = golem.entity();
      List<BlockRef> seen = KeenEyeScan.within(owner, body.location(), radius, getConfig().maxHighlights - found, (Id type) -> true);
      for (BlockRef block : seen) {
        KeenEyeScan.glimmer(this, owner, block,
            KeenEyeScan.isSpawner(block.type()) ? DiscoveryKeenEye.SPAWNER_COLOR : DiscoveryKeenEye.CHEST_COLOR, getConfig().glimmerTicks);
      }
      found += seen.size();
      if (waits) {
        hold(owner, body, seen);
      }
    }
    return found > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Keeps the golem at the first chest it found until its owner comes close. */
  private void hold(PlayerRef owner, MobRef body, List<BlockRef> seen) {
    Loc chest = waiting.get(body.uuid());
    if (chest == null) {
      for (BlockRef block : seen) {
        if (!KeenEyeScan.isSpawner(block.type())) {
          chest = block.center();
          waiting.put(body.uuid(), chest);
          break;
        }
      }
    }
    if (chest == null) {
      return;
    }
    if (owner.location().sameWorld(chest) && owner.location().distanceSquared(chest) <= getConfig().catchUpRadius * getConfig().catchUpRadius) {
      waiting.remove(body.uuid());
      return;
    }
    Loc stay = chest;
    AdaptApi.scheduler().runEntity(body, () -> body.pathTo(stay, 1D));
  }

  @ConfigDescription("A golem following you outlines chests and spawners around itself and, at the top level, waits at the first chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the golem it searches at levels 1, 2 and 3.", impact = "Higher values find chests farther away.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Level from which the golem waits at the first chest it finds.", impact = "Lower values make golems wait sooner.")
    int waitLevel = 3;
    @ConfigDoc(value = "Blocks from the chest at which you count as caught up.", impact = "Higher values release the golem sooner.")
    double catchUpRadius = 6D;
    @ConfigDoc(value = "Ticks each outline lasts.", impact = "Higher values keep outlines up longer.")
    int glimmerTicks = 60;
    @ConfigDoc(value = "Most outlines shown per scan.", impact = "Higher values show more at once.")
    int maxHighlights = 8;
    @ConfigDoc(value = "Blocks from you within which following golems scout.", impact = "Higher values let golems farther ahead scout.")
    double followRadius = 32D;
  }
}
