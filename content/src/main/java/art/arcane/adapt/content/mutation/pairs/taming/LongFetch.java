package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Taming leading Hunter, second ability: Fetch wolves also go after the drops of mobs you killed far away, such as with
 * a bow, and bring them back to you.
 */
public final class LongFetch extends PairAbility<LongFetch.Config> {
  private static final Rgb PATH = Rgb.of(0xE8C468);
  private final WolfErrands errands = new WolfErrands(this);

  public LongFetch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    requires(TamingFetch.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    errands.clear();
    super.unregister();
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
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.killer();
    if (e.platformCancelled() || player == null || e.entity() instanceof PlayerRef || getActiveLevel(player) <= 0
        || PetEvents.level(TamingFetch.ID, player) <= 0) {
      return;
    }
    Loc corpse = e.entity().location();
    double reach = byLevel(getConfig().reachByLevel, getActiveLevel(player));
    if (!corpse.sameWorld(player.location()) || corpse.distanceSquared(player.location()) <= getConfig().fetchRange * getConfig().fetchRange
        || corpse.distanceSquared(player.location()) > reach * reach) {
      return;
    }
    AdaptApi.scheduler().runAt(corpse, () -> fire(player, null, corpse, false), 2L);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc corpse = use.center();
    double reach = byLevel(getConfig().reachByLevel, use.level());
    int sent = 0;
    for (EntityRef entity : corpse.world().nearbyEntities(corpse.position(), 2D, 2D, 2D)) {
      if (sent >= getConfig().maxWolves) {
        break;
      }
      if (!(entity instanceof ItemEntityRef item) || errands.claimed(item.uuid()) || !item.canPlayerPickup()) {
        continue;
      }
      MobRef wolf = errands.idleWolf(player, reach, item.location(), (MobRef candidate) -> true);
      if (wolf != null && errands.send(player, wolf, item.location(), item.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
          WolfErrands.item(item, WolfErrands.toOwner()))) {
        GuardFx.line("taming-long-fetch", item.uuid().toString(), player, player.location().add(0, 0.1D, 0),
            item.location().add(0, 0.1D, 0), PATH, (int) (getConfig().tripMillis / 50L));
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Fetch wolves run out for the drops of mobs you kill far away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest kill whose drops are fetched at levels 1, 2 and 3, in blocks.", impact = "Higher values fetch from farther.")
    double[] reachByLevel = {24D, 36D, 48D};
    @ConfigDoc(value = "Distance within which Fetch already brings drops, so these are left to it, in blocks.", impact = "Lower values send wolves for closer kills too.")
    double fetchRange = 9D;
    @ConfigDoc(value = "Most wolves sent for one kill.", impact = "Higher values fetch more drops at once.")
    int maxWolves = 3;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 20_000L;
  }
}
