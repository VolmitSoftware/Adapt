package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Blocking, second ability: Smoke Wall cuts projectiles through your smoke. */
class SmokeWallTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowThroughTheCloudLosesHalfItsDamageAtTheFirstLevel() {
    bench.ability("stealth", "blocking", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "blocking", AbilitySlot.SECOND, SmokeWall.class)).isNotNull();
    PairTests.throwPellet(bench, "gunpowder");

    assertThat(arrow(0.5D, 8.5D)).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void withNoCloudTheArrowIsWhole() {
    bench.ability("stealth", "blocking", AbilitySlot.SECOND, 3);
    PairTests.throwPellet(bench, "dirt");

    assertThat(arrow(0.5D, 8.5D)).isCloseTo(6D, within(1.0E-9D));
  }

  private double arrow(double x, double z) {
    StealthPairMob skeleton = StealthPairMob.at(bench.world, x, SignatureBench.Y, z, "skeleton");
    FakeProjectile shot = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 0.5D)));
    shot.setShooter(skeleton);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, shot, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY)).damage();
  }
}
