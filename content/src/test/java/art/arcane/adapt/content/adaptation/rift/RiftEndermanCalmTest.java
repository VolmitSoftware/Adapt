package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift Visage and Voidborn calm a staring enderman, never one fighting back. */
class RiftEndermanCalmTest {
  @TempDir
  Path data;

  @Test
  void anEndermanThePlayerHitIsNotCalmed() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Walker", 0.5D, 61D, 0.5D);
    FakeLiving enderman = platform.world().add(new FakeLiving(Id.minecraft("enderman"),
        new Loc(platform.world(), 3.5D, 61D, 0.5D)));

    assertThat(RiftEndermanCalm.endermanTarget(new EntityTargetEvent(enderman, player,
        EntityTargetEvent.Reason.CLOSEST_PLAYER))).isSameAs(player);
    assertThat(RiftEndermanCalm.endermanTarget(new EntityTargetEvent(enderman, player,
        EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY))).isNull();
    assertThat(RiftEndermanCalm.endermanTarget(new EntityTargetEvent(enderman, player,
        EntityTargetEvent.Reason.TARGET_ATTACKED_NEARBY_ENTITY))).isNull();
  }
}
