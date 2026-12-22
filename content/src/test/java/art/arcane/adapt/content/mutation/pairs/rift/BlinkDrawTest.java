package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Ranged, second ability: Blink Draw makes the arrow loosed after a drawing blink seek its target. */
class BlinkDrawTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillRanged.class));
    bench.player.holding(FakeItem.tool("bow", 384));
    bench.player.setHandRaised(true);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRunningBlinkLetsYouDrawAfterLanding() {
    bench.ability("rift", "ranged", AbilitySlot.SECOND, 3);
    bench.player.setHandRaised(false);
    bench.player.setSprinting(true);
    blink();
    bench.player.setHandRaised(true);
    FakeProjectile arrow = shoot();
    zombie.moveTo(new Loc(bench.world, 4.5D, SignatureBench.Y, 8.5D));
    bench.advance(1);
    assertThat(arrow.velocity().x()).isPositive();
  }

  @Test
  void theArrowLoosedAfterADrawingBlinkTurnsTowardTheLockedCreature() {
    bench.ability("rift", "ranged", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "ranged", AbilitySlot.SECOND, BlinkDraw.class)).isNotNull();
    blink();

    FakeProjectile arrow = shoot();
    zombie.moveTo(new Loc(bench.world, 4.5D, SignatureBench.Y, 8.5D));
    bench.advance(1);

    assertThat(arrow.velocity().x()).isPositive();
  }

  @Test
  void aCreatureBeyondTheLockRangeIsNotSought() {
    bench.ability("rift", "ranged", AbilitySlot.SECOND, 1);
    zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 16.5D));
    blink();

    FakeProjectile arrow = shoot();
    bench.advance(1);

    assertThat(arrow.velocity()).isEqualTo(new Vec3(0D, 0D, 3D));
  }

  @Test
  void aShotWithoutADrawingBlinkFliesStraight() {
    bench.ability("rift", "ranged", AbilitySlot.SECOND, 3);
    bench.player.setHandRaised(false);
    blink();
    bench.player.setHandRaised(true);

    FakeProjectile arrow = shoot();
    zombie.moveTo(new Loc(bench.world, 4.5D, SignatureBench.Y, 8.5D));
    bench.advance(1);

    assertThat(arrow.velocity()).isEqualTo(new Vec3(0D, 0D, 3D));
  }

  @Test
  void aPlayerWhoHasNotLearnedItShootsStraight() {
    bench.kit.mutate("rift", "ranged");
    blink();

    FakeProjectile arrow = shoot();
    zombie.moveTo(new Loc(bench.world, 4.5D, SignatureBench.Y, 8.5D));
    bench.advance(1);

    assertThat(arrow.velocity()).isEqualTo(new Vec3(0D, 0D, 3D));
  }

  private FakeProjectile shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 3D));
    bench.adapt.post(new EntityShootBowEvent(bench.player, bench.player.inventory().mainHand(), FakeItem.of("arrow"),
        arrow, Hand.MAIN_HAND, 1F, true));
    return arrow;
  }

  private void blink() {
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    RiftTeleports.phasing(bench.player, to);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
