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
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Blocking, first ability: Shielded Decoy reflects arrows and builds counter stacks. */
class ShieldedDecoyTest {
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
  void anArrowHittingTheDecoyFliesBackAtItsShooter() {
    bench.ability("stealth", "blocking", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "blocking", AbilitySlot.FIRST, ShieldedDecoy.class)).isNotNull();
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob skeleton = StealthPairMob.at(bench.world, 8.5D, SignatureBench.Y, 0.5D, "skeleton");

    shoot(skeleton, decoy);
    shoot(skeleton, decoy);

    assertThat(skeleton.damageTaken()).as("one arrow per decoy at level 1").isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void twoMeleeHitsOnTheDecoyAddAStackYourNextHitSpends() {
    bench.ability("stealth", "blocking", AbilitySlot.FIRST, 1);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    double plain = bench.kit.hit(bench.player, mob, 4D, false).damage();

    PairTests.strike(bench, mob, decoy, 3D);
    PairTests.strike(bench, mob, decoy, 3D);

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isCloseTo(plain * 5.5D / 4D, within(1.0E-9D));
    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).as("spent").isCloseTo(plain, within(1.0E-9D));
  }

  private void shoot(StealthPairMob shooter, FakeLiving target) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 4.5D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(shooter);
    bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY));
  }
}
