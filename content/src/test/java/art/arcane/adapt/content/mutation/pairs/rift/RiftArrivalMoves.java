package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

/** The teleports the Rift arrival tests make: a blink or a pearl landing, then the tick after it. */
final class RiftArrivalMoves {
  static final double FAR_X = 40.5D;

  private RiftArrivalMoves() {
  }

  /** Stone under y 60 from x -6 to 50 so both ends of a move have floor. */
  static void floor(SignatureBench bench) {
    for (int x = -6; x <= 50; x++) {
      for (int z = -6; z <= 6; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
  }

  static Loc far(SignatureBench bench) {
    return new Loc(bench.world, FAR_X, SignatureBench.Y, 0.5D);
  }

  /** A Phase Step blink, the blink of a player who mutated Rift, with Phase Step learned. */
  static PlayerTeleportEvent blink(SignatureBench bench, Loc to) {
    bench.upgrade("rift", PhaseStep.class, 1);
    RiftTeleports.phasing(bench.player, to);
    return move(bench, to, TeleportCause.PLUGIN);
  }

  /** A plain Rift Blink. */
  static PlayerTeleportEvent riftBlink(SignatureBench bench, Loc to) {
    RiftTeleports.blinking(bench.player, to);
    return move(bench, to, TeleportCause.PLUGIN);
  }

  static PlayerTeleportEvent pearl(SignatureBench bench, Loc to) {
    return move(bench, to, TeleportCause.ENDER_PEARL);
  }

  static PlayerTeleportEvent move(SignatureBench bench, Loc to, TeleportCause cause) {
    Loc from = bench.player.location();
    PlayerTeleportEvent e = bench.adapt.post(new PlayerTeleportEvent(bench.player, from, to, cause));
    bench.player.moveTo(e.to());
    bench.advance(6);
    return e;
  }

  static FakeLiving zombie(SignatureBench bench, double x) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
  }
}
