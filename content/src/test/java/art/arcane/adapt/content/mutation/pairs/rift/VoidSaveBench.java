package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.Voidborn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;

import static org.assertj.core.api.Assertions.assertThat;

/** Drives a real Voidborn save in a rift ability test: a stone floor, a pearl, a killing hit and the save blink. */
final class VoidSaveBench {
  static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  static final int FLOOR = 14;

  private VoidSaveBench() {
  }

  /** Learns Voidborn, lays a floor to land on and gives the player one pearl to pay with. */
  static void ready(SignatureBench bench) {
    bench.upgrade("rift", Voidborn.class, 1);
    for (int x = -FLOOR; x <= FLOOR; x++) {
      for (int z = -FLOOR; z <= FLOOR; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    bench.player.inventory().addItem(new FakeItem(ENDER_PEARL, 1));
    bench.player.setHealth(4D);
  }

  /** {@link #ready}, then a killing hit that Voidborn escapes, then the save blink it makes. */
  static PlayerTeleportEvent save(SignatureBench bench) {
    ready(bench);
    return escape(bench, new EntityDamageEvent(bench.player, DamageCause.CUSTOM, Id.minecraft("generic"), 10D,
        FinalDamage.IDENTITY));
  }

  /**
   * Posts {@code hit}, checks Voidborn escaped it, and posts the save blink from where the player stood. The hit is
   * posted off the tick thread so the escape stays pending, as it does on a server while the teleport runs.
   */
  static PlayerTeleportEvent escape(SignatureBench bench, EntityDamageEvent hit) {
    Loc origin = bench.player.location();
    Thread poster = new Thread(() -> bench.adapt.post(hit));
    poster.start();
    try {
      poster.join();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
    assertThat(bench.adapt.handlerFailures()).isEmpty();
    assertThat(hit.isCancelled()).isTrue();
    assertThat(RiftSaveReactions.escaping(bench.player)).isTrue();
    Loc destination = bench.player.location();
    return blink(bench, origin, destination);
  }

  /** Posts a plugin blink the way Void Skin and Voidborn make one. */
  static PlayerTeleportEvent blink(SignatureBench bench, Loc from, Loc to) {
    RiftTeleports.blinking(bench.player, to);
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, from, to, TeleportCause.PLUGIN));
  }
}
