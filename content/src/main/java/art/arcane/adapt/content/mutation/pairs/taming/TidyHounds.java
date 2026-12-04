package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.adaptation.architect.ArchitectScaffolder;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Architect, third ability: your idle wolves fetch the block refunds and overflow that fall while you
 * build with Scaffolder and Mason's Eraser and bring them back to you.
 */
public final class TidyHounds extends PairAbility<TidyHounds.Config> {
  private final WolfErrands errands = new WolfErrands();
  private final Map<UUID, UUID> refunds = new ConcurrentHashMap<>();

  public TidyHounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bamboo"));
    requires(TamingFetch.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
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

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemSpawnEvent e) {
    if (e.isCancelled() || !AdaptApi.platform().host().items().isBlock(e.item().item().type())) {
      return;
    }
    double near = getConfig().spawnNear;
    UUID thrower = e.item().thrower();
    for (EntityRef entity : e.item().nearbyEntities(near, near, near)) {
      if (entity instanceof PlayerRef player && (thrower == null || thrower.equals(player.uuid()))
          && getActiveLevel(player) > 0 && builds(player)) {
        refunds.put(e.item().uuid(), player.uuid());
        if (refunds.size() > 1024) {
          refunds.clear();
        }
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (refunds.isEmpty() || PetEvents.level(TamingFetch.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    double reach = byLevel(getConfig().reachByLevel, use.level());
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (errands.running(player.uuid()) >= getConfig().maxTrips) {
        break;
      }
      if (!(entity instanceof ItemEntityRef item) || !player.uuid().equals(refunds.get(item.uuid())) || errands.claimed(item.uuid())
          || !canSnatchItem(player, item)) {
        continue;
      }
      MobRef wolf = errands.idleWolf(player, reach, item.location(), (MobRef candidate) -> true);
      if (wolf != null && errands.send(player, wolf, item.location(), item.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
          WolfErrands.item(item, WolfErrands.toInventory()))) {
        refunds.remove(item.uuid());
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean builds(PlayerRef player) {
    return PetEvents.level(ArchitectScaffolder.ID, player) > 0 || PetEvents.level(ArchitectDemolition.ID, player) > 0;
  }

  @ConfigDescription("Idle wolves fetch the block refunds and overflow that fall while you build.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the fetch at levels 1, 2 and 3, in blocks.", impact = "Higher values fetch from farther.")
    double[] reachByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Farthest from you a block item may spawn and still count as your refund, in blocks.", impact = "Higher values mark more drops as yours.")
    double spawnNear = 6D;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 15_000L;
    @ConfigDoc(value = "Most trips running for one player at a time.", impact = "Higher values send more wolves at once.")
    int maxTrips = 3;
  }
}
