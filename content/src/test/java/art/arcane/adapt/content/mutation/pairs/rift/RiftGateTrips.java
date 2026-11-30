package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftGate;
import art.arcane.adapt.content.item.BoundEyeOfEnder;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;

/** Starts Rift Gate trips on a {@link SignatureBench}: the gate learned, a bound eye in hand, a right click. */
final class RiftGateTrips {
  private RiftGateTrips() {
  }

  static void learnGate(SignatureBench bench) {
    RiftGate gate = PairAbility.owned(RiftGate.ID, RiftGate.class);
    bench.profile.getData().getSkillLine("rift").setAdaptation(gate, 1);
  }

  static Loc destination(SignatureBench bench) {
    return new Loc(bench.world, 40.5D, SignatureBench.Y, 0.5D);
  }

  static void channel(SignatureBench bench) {
    ItemRef eye = BoundEyeOfEnder.create(new BoundEyeOfEnder.Data(destination(bench)));
    bench.player.holding(eye);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, eye, null,
        null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  static boolean arrived(SignatureBench bench) {
    return bench.player.location().distance(destination(bench)) < 1D;
  }
}
