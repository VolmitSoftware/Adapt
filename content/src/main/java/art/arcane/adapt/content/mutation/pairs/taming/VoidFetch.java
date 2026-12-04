package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Taming leading Rift, second ability: what your wolves fetch goes straight into your ender chest. */
public final class VoidFetch extends PairAbility<VoidFetch.Config> {
  private final WolfErrands errands = new WolfErrands();
  private final Map<UUID, Window> sentThisMinute = playerState();

  public VoidFetch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("purpur_block"));
    requires(TamingFetch.ID, RiftVoidMagnet.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsPerMinuteByLevel, level), 1);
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
    if (PetEvents.level(TamingFetch.ID, player) <= 0 || PetEvents.level(RiftVoidMagnet.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Window window = sentThisMinute.get(player.uuid());
    if (window == null || now - window.start >= 60_000L) {
      window = new Window(now);
      sentThisMinute.put(player.uuid(), window);
    }
    int allowance = byLevel(getConfig().itemsPerMinuteByLevel, use.level());
    double reach = getConfig().range;
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (errands.running(player.uuid()) >= getConfig().maxTrips || window.items >= allowance) {
        break;
      }
      if (!(entity instanceof ItemEntityRef item) || errands.claimed(item.uuid()) || !item.canPlayerPickup()
          || (item.owner() != null && !player.uuid().equals(item.owner())) || item.item().amount() > allowance - window.items) {
        continue;
      }
      MobRef wolf = errands.idleWolf(player, getConfig().wolfRadius, item.location(), (MobRef candidate) -> true);
      if (wolf != null && errands.send(player, wolf, item.location(), item.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
          WolfErrands.item(item, this::intoEnderChest))) {
        window.items += item.item().amount();
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void intoEnderChest(PlayerRef owner, MobRef wolf, ItemRef carried) {
    GuardFx.accent(this, wolf, TamingDeclarations.CUE_RIFT_TEAR, FxArgs.builder().flag("swallow", true).build(), owner);
    for (ItemRef left : owner.enderChest().addItem(carried)) {
      WolfErrands.drop(wolf.location(), owner.uuid(), left);
    }
  }

  private static final class Window {
    private final long start;
    private int items;

    private Window(long start) {
      this.start = start;
    }
  }

  @ConfigDescription("Drops your wolves fetch go into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most items sent to your ender chest each minute at levels 1, 2 and 3.", impact = "Higher values store more.")
    int[] itemsPerMinuteByLevel = {8, 16, 32};
    @ConfigDoc(value = "Range around you in which drops are fetched, in blocks, as Fetch's own range.", impact = "Higher values fetch from farther.")
    double range = 9D;
    @ConfigDoc(value = "Radius around you searched for idle wolves, in blocks.", impact = "Higher values use farther wolves.")
    double wolfRadius = 24D;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 15_000L;
    @ConfigDoc(value = "Most trips running for one player at a time.", impact = "Higher values send more wolves at once.")
    int maxTrips = 3;
  }
}
