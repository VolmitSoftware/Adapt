package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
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
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Golemancy, second ability: Golem Ricochet bounces arrows off your golems at their foe. */
class GolemRicochetTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;
  private GolemFixture golems;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillGolemancy.class));
    archery = new Archery(bench);
    golems = new GolemFixture(bench);
    zombie = MutationKit.zombie(bench.world, 8.5D, SignatureBench.Y, 6.5D);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void anArrowOffYourGolemFliesAtItsFoeAndHitsHarder() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    RangedMob golem = golems.golem(0.5D, 6.5D);
    golem.setTarget(zombie);
    FakeProjectile arrow = archery.loose();

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(arrow, golem, null, null));

    assertThat(hit.isCancelled()).isTrue();
    FakeProjectile bounced = flying(arrow);
    assertThat(bounced.velocity().x()).isGreaterThan(0D);
    assertThat(archery.hit(bounced, zombie, 10D).damage()).isCloseTo(11D, within(1.0E-9D));
  }

  @Test
  void aGolemWithNoFoeOnlyLetsTheArrowPass() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    RangedMob golem = golems.golem(0.5D, 6.5D);
    FakeProjectile arrow = archery.loose();

    bench.adapt.post(new ProjectileHitEvent(arrow, golem, null, null));

    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void aStrangersGolemIsAnOrdinaryTarget() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 3);
    RangedMob stranger = bench.world.add(new RangedMob(Id.minecraft("iron_golem"),
        zombie.location().add(-8D, 0D, 0D)));
    stranger.setTarget(zombie);

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(archery.loose(), stranger, null, null));

    assertThat(hit.isCancelled()).isFalse();
  }

  private FakeProjectile flying(FakeProjectile before) {
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof FakeProjectile arrow && arrow.isValid() && arrow != before) {
        return arrow;
      }
    }
    throw new AssertionError("no bounced arrow");
  }
}
