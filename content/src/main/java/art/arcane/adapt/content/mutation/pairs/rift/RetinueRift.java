package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftGate;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Rift leading Golemancy, first ability: golems following you arrive beside you after a pearl, blink or Rift Gate trip. */
public final class RetinueRift extends PairAbility<RetinueRift.Config> {
  public RetinueRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().golemsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !(RiftArrivals.blinkedOrPearled(e) || gateTrip(e)
        || RiftTeleports.kind(e) == RiftTeleports.Kind.TRAVEL)) {
      return;
    }
    fire(player, null, e.to(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    List<MobRef> golems = following(use.player(), e.from(), byLevel(getConfig().reachByLevel, use.level()),
        byLevel(getConfig().golemsByLevel, use.level()));
    if (golems.isEmpty()) {
      return Outcome.MISSED;
    }
    RiftArrivals.bring(use.player(), golems);
    for (MobRef golem : golems) {
      fx(golem.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player()).burst(Particles.PORTAL, 12, 0.5D);
    }
    return Outcome.INSTANT;
  }

  private static boolean gateTrip(PlayerTeleportEvent e) {
    RiftGate gate = owned(RiftGate.ID, RiftGate.class);
    return e.cause() == TeleportCause.PLUGIN && gate != null && gate.pendingChannels.containsKey(e.player().uuid());
  }

  private static List<MobRef> following(PlayerRef player, Loc from, double reach, int limit) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return List.of();
    }
    double reachSquared = reach * reach;
    List<MobRef> found = new ArrayList<>();
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef golem = handle.entity();
      GolemState state = handle.state();
      if (handle.isRetired() || handle.isDormant() || golem == null || !golem.isValid() || golem.isDead()
          || state == null || state.mode() != GolemMode.FOLLOW || !golem.location().sameWorld(from)
          || golem.location().distanceSquared(from) > reachSquared) {
        continue;
      }
      found.add(golem);
    }
    found.sort(Comparator.comparingDouble((MobRef golem) -> golem.location().distanceSquared(from)));
    return found.size() > limit ? new ArrayList<>(found.subList(0, limit)) : found;
  }

  @ConfigDescription("Golems following you arrive beside you after a pearl, a blink or a Rift Gate trip.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most golems brought along at levels 1, 2 and 3.", impact = "Higher values bring more of your golems.")
    int[] golemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from where you left within which a following golem is brought, at levels 1, 2 and 3.", impact = "Higher values reach golems farther away.")
    double[] reachByLevel = {8D, 12D, 16D};
  }
}
