package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Rift leading Enchanting, second ability: experience orbs where you left come through the rift with you. */
public final class OrbRift extends PairAbility<OrbRift.Config> {
  private static final Id CUE = Id.adapt("rift/orb_rift");

  public OrbRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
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
    List<ExperienceOrbRef> orbs = RiftArrivals.nearest(RiftMoves.from(e), byLevel(getConfig().reachByLevel, use.level()),
        Math.max(1, getConfig().maxOrbs), ExperienceOrbRef.class, (ExperienceOrbRef orb) -> true);
    if (orbs.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    RiftFidelity.tear(this, RiftMoves.from(e).add(0D, 0.8D, 0D), player);
    RiftFidelity.tear(this, e.to().add(0D, 0.8D, 0D), player);
    cue(RiftMoves.from(e), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx.burst(Particles.ENCHANT, 12, 0.6D));
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline()) {
        return;
      }
      for (ExperienceOrbRef orb : orbs) {
        AdaptApi.scheduler().runEntity(orb, () -> {
          if (orb.isValid()) {
            orb.teleport(player.location().add(0D, 0.5D, 0D), TeleportCause.PLUGIN);
          }
        });
      }
    }, 1L);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Experience orbs near where you left come through the rift with you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from where you left within which orbs come along, at levels 1, 2 and 3.", impact = "Higher values gather orbs from farther away.")
    double[] reachByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Most orb entities moved by one teleport, at most 32.", impact = "Higher values move more orbs at a time at some cost.")
    int maxOrbs = 32;
  }
}
