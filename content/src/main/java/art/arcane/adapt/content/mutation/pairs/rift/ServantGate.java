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
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;

/** Rift leading Trag'oul, first ability: your Skeletal Servants follow a blink or a pearl and rise around you. */
public final class ServantGate extends PairAbility<ServantGate.Config> {
  public ServantGate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().servantsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftArrivals.blinkedOrPearled(e)) {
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
    PlayerRef player = use.player();
    UUID owner = player.uuid();
    List<LivingRef> servants = RiftArrivals.nearest(e.from(), byLevel(getConfig().reachByLevel, use.level()),
        byLevel(getConfig().servantsByLevel, use.level()), LivingRef.class,
        (LivingRef servant) -> TragoulSkeletalServant.isServant(servant)
            && owner.equals(TragoulSkeletalServant.getServantOwnerId(servant)));
    if (servants.isEmpty()) {
      return Outcome.MISSED;
    }
    RiftArrivals.bring(player, servants);
    for (LivingRef servant : servants) {
      fx(servant.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).burst(Particles.SOUL, 8, 0.3D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your Skeletal Servants follow a blink or a pearl and arrive around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most servants brought along at levels 1, 2 and 3.", impact = "Higher values bring more of your servants.")
    int[] servantsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from where you left within which a servant is brought, at levels 1, 2 and 3.", impact = "Higher values reach servants farther away.")
    double[] reachByLevel = {8D, 16D, 24D};
  }
}
