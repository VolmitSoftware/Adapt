package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.ArrowPickup;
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

/** Swords leading Ranged, third ability: Pulled Shafts returns your arrows from an executed body. */
class PulledShaftsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillRanged.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id ARROW = Id.minecraft("arrow");

  @Test
  void anExecutionPullsBackTwoArrowsAtTheFirstLevel() {
    learn(1);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    shoot(zombie, 3);

    Kills.execute(bench, zombie);

    assertThat(bench.count(ARROW)).isEqualTo(2);
  }

  @Test
  void theTopLevelCanPullBackSeveralArrows() {
    learn(3);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    shoot(zombie, 2);

    Kills.execute(bench, zombie);

    assertThat(bench.count(ARROW)).isEqualTo(2);
  }

  @Test
  void aPlainKillPullsNothing() {
    learn(3);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    shoot(zombie, 3);

    Kills.kill(bench, zombie);

    assertThat(bench.count(ARROW)).isZero();
  }

  @Test
  void arrowsThatCouldNotBePickedUpPullBackNothing() {
    learn(3);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    for (int i = 0; i < 3; i++) {
      FakeProjectile arrow = new FakeProjectile(ARROW, new Loc(bench.world, 1.5D, SignatureBench.Y + 1D, 0.5D));
      arrow.setShooter(bench.player);
      arrow.setPickupRule(ArrowPickup.CREATIVE_ONLY);
      bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, bench.player, DamageCause.PROJECTILE, ARROW, 1D,
          false, FinalDamage.IDENTITY));
    }

    Kills.execute(bench, zombie);

    assertThat(bench.count(ARROW)).isZero();
  }

  @Test
  void oneArrowCannotBePulledTwiceOrPickedUpAfterward() {
    learn(3);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    FakeProjectile arrow = new FakeProjectile(ARROW, zombie.location());
    arrow.setShooter(bench.player);
    for (int i = 0; i < 2; i++) {
      bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, bench.player, DamageCause.PROJECTILE, ARROW, 1D,
          false, FinalDamage.IDENTITY));
    }

    Kills.execute(bench, zombie);
    assertThat(bench.count(ARROW)).isOne();
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
  }

  @Test
  void arrowsPassingThroughAndFullyBlockedHitsAreNotEmbedded() {
    learn(3);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    FakeProjectile arrow = new FakeProjectile(ARROW, zombie.location());
    arrow.setShooter(bench.player);
    arrow.setPierceLevel(2);
    bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, bench.player, DamageCause.PROJECTILE, ARROW, 1D,
        false, FinalDamage.IDENTITY));
    arrow.setPierceLevel(0);
    bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, bench.player, DamageCause.PROJECTILE, ARROW, 0D,
        false, FinalDamage.IDENTITY));

    Kills.execute(bench, zombie);
    assertThat(bench.count(ARROW)).isZero();
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.ALLOWED);
  }

  private void learn(int level) {
    bench.ability("swords", "ranged", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "ranged", AbilitySlot.THIRD, PulledShafts.class)).isNotNull();
    Kills.verdict(bench);
  }

  private void shoot(FakeLiving target, int arrows) {
    for (int i = 0; i < arrows; i++) {
      FakeProjectile arrow = new FakeProjectile(ARROW, new Loc(bench.world, 1.5D, SignatureBench.Y + 1D, 0.5D));
      arrow.setShooter(bench.player);
      bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE, ARROW, 1D,
          false, FinalDamage.IDENTITY));
    }
  }
}
