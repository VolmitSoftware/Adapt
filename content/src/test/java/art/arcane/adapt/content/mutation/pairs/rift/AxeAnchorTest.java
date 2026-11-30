package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Axes, second ability: Axe Anchor blinks you to your flying axe and ends its throw. */
class AxeAnchorTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlinkWhileYourAxeFliesLandsWhereItIsAndEndsTheThrow() {
    bench.ability("rift", "axes", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "axes", AbilitySlot.SECOND, AxeAnchor.class)).isNotNull();
    FakeProjectile axe = thrown("iron_axe", 8.5D);

    PlayerTeleportEvent e = blink();

    assertThat(e.to().z()).isCloseTo(8.5D, within(1.0E-9D));
    assertThat(e.to().y()).isCloseTo(SignatureBench.Y + 1D, within(1.0E-9D));
    assertThat(axe.isValid()).isFalse();
  }

  @Test
  void aFarAxeNeedsAHigherLevel() {
    bench.ability("rift", "axes", AbilitySlot.SECOND, 1);
    FakeProjectile axe = thrown("iron_axe", 15.5D);
    assertThat(blink().to().z()).as("level 1 reaches 12 blocks").isCloseTo(3.5D, within(1.0E-9D));

    bench.kit.learn("rift", "axes", AbilitySlot.SECOND, 3);
    assertThat(blink().to().z()).as("level 3 reaches 20 blocks").isCloseTo(15.5D, within(1.0E-9D));
    assertThat(axe.isValid()).isFalse();
  }

  @Test
  void aThrownSnowballThatIsNoAxeIsIgnored() {
    bench.ability("rift", "axes", AbilitySlot.SECOND, 3);
    FakeProjectile snowball = thrown("snowball", 8.5D);

    assertThat(blink().to().z()).isCloseTo(3.5D, within(1.0E-9D));
    assertThat(snowball.isValid()).isTrue();
  }

  @Test
  void aPlayerWhoHasNotLearnedItBlinksAsUsual() {
    bench.kit.mutate("rift", "axes");
    thrown("iron_axe", 8.5D);

    assertThat(blink().to().z()).isCloseTo(3.5D, within(1.0E-9D));
  }

  private FakeProjectile thrown(String item, double z) {
    FakeProjectile ball = bench.world.add(new FakeProjectile(Id.minecraft("snowball"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1.2D, z)));
    ball.setItem(FakeItem.tool(item, 250));
    ball.setShooter(bench.player);
    bench.adapt.post(new EntityWorldEvent(ball, EntityWorldEvent.Phase.ADD));
    return ball;
  }

  private PlayerTeleportEvent blink() {
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D);
    RiftTeleports.phasing(bench.player, to);
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
