package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Raising servants by hand on a {@link SignatureBench}: a sneak-right-click with a bone raises one servant at the
 * player's feet into the real pack, as Skeletal Servant would on a server.
 */
final class ServantBench {
  final SignatureBench bench;
  final TragoulSkeletalServant pack;
  final List<ServantTestRaise.ServantTestMob> raised = new ArrayList<>();
  /** Whether servants raised by the gesture never expire, as at Skeletal Servant's top level. */
  boolean permanent;

  ServantBench(SignatureBench bench) {
    this.bench = bench;
    this.pack = ServantRaises.pack();
    // Receives cancelled clicks as Skeletal Servant does: an air click is posted with its block use denied.
    bench.adapt.bus().register(this, PlayerInteractEvent.class, EventPriority.NORMAL, false,
        (PlayerInteractEvent e) -> {
          if (ServantRaises.raiseGesture(e)) {
            raised.add(ServantTestRaise.raise(pack, e.player(), e.player().location(), 600, permanent));
          }
        });
  }

  /** Raises one servant with {@code offHand} in the off hand and returns it. */
  ServantTestRaise.ServantTestMob raise(ItemRef offHand) {
    bench.player.inventory().setOffHand(offHand);
    return raise();
  }

  ServantTestRaise.ServantTestMob raise() {
    bench.player.setSneaking(true);
    ItemRef bone = FakeItem.of("bone");
    bench.player.holding(bone);
    BridgedPost.post(bench.adapt.bus(), () -> new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, bone, null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSneaking(false);
    return raised.get(raised.size() - 1);
  }

  /** A servant already in the pack, raised without the gesture. */
  ServantTestRaise.ServantTestMob servantAt(double x, double z) {
    return ServantTestRaise.raise(pack, bench.player,
        new Loc(bench.world, x, SignatureBench.Y, z), 600);
  }
}
