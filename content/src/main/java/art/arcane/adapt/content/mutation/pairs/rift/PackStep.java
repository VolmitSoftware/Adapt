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
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;

/** Rift leading Taming, first ability: a pearl or a blink brings your nearest pets along. */
public final class PackStep extends PairAbility<PackStep.Config> {
  private static final Id CUE = Id.adapt("rift/pack_step");

  public PackStep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().petsByLevel, level), 1);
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
    double near = getConfig().alreadyNearBlocks * getConfig().alreadyNearBlocks;
    List<LivingRef> pets = RiftArrivals.nearest(RiftMoves.from(e), byLevel(getConfig().reachByLevel, use.level()),
        byLevel(getConfig().petsByLevel, use.level()), LivingRef.class, (LivingRef pet) -> pet.has(EntityTrait.TAMEABLE)
            && owner.equals(pet.tameOwner()) && !AdaptApi.platform().host().animals().isSitting(pet)
            && (!pet.location().sameWorld(e.to()) || pet.location().distanceSquared(e.to()) > near));
    if (pets.isEmpty()) {
      return Outcome.MISSED;
    }
    if (RiftFidelity.registered()) {
      RiftArrivals.bringThroughTears(this, player, pets, 4, null);
    } else {
      RiftArrivals.bring(player, pets);
    }
    for (LivingRef pet : pets) {
      cue(pet.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> cueFx.burst(Particles.REVERSE_PORTAL, 10, 0.3D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A thrown ender pearl or a blink brings your nearest pets along.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most pets brought along at levels 1, 2 and 3.", impact = "Higher values bring more of your pack.")
    int[] petsByLevel = {1, 2, 4};
    @ConfigDoc(value = "Blocks from where you left within which a pet is brought, at levels 1, 2 and 3.", impact = "Higher values reach pets farther away.")
    double[] reachByLevel = {10D, 14D, 18D};
    @ConfigDoc(value = "Blocks from your arrival within which a pet already counts as beside you and stays put.", impact = "Higher values leave more nearby pets where they are.")
    double alreadyNearBlocks = 4D;
  }
}
