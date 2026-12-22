package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Kinetics, second ability: Duelist's Space shoves a crowding duel foe out and arms a bonus. */
class DuelistsSpaceTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFoeStrikingFromInsideYourSpaceIsShovedAndYourNextHitLandsHarder() {
    bench.ability("swords", "kinetics", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("swords", "kinetics", AbilitySlot.SECOND, DuelistsSpace.class)).isNotNull();
    DuelBenches.duelist(bench, 1);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);

    assertThat(DuelBenches.struck(bench, foe, 4D).isCancelled()).isTrue();
    bench.advance(1);
    double bonus = bench.kit.hit(bench.player, foe, 10D, false).damage();
    double plain = bench.kit.hit(bench.player, foe, 10D, false).damage();

    assertThat(foe.velocity().x()).isGreaterThan(0D);
    assertThat(bonus / plain).isCloseTo(1.2D, within(1.0E-6D));
  }

  @Test
  void aFoeOutsideYourSpaceIsLeftAlone() {
    bench.ability("swords", "kinetics", AbilitySlot.SECOND, 3);
    DuelBenches.duelist(bench, 1);
    DuelMob foe = DuelMob.monster(bench.world, 3.5D, 0.5D);

    DuelBenches.struck(bench, foe, 4D);
    bench.advance(1);

    assertThat(foe.velocity().lengthSquared()).isZero();
  }

  @Test
  void theShoveWaitsForItsCooldown() {
    bench.ability("swords", "kinetics", AbilitySlot.SECOND, 3);
    DuelBenches.duelist(bench, 1);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    DuelBenches.struck(bench, foe, 4D);
    bench.advance(1);
    bench.kit.hit(bench.player, foe, 10D, false);
    double plain = bench.kit.hit(bench.player, foe, 10D, false).damage();

    assertThat(DuelBenches.struck(bench, foe, 4D).isCancelled()).isFalse();

    assertThat(bench.kit.hit(bench.player, foe, 10D, false).damage()).isEqualTo(plain);
  }

  @Test
  void theShoveOutlastsTheSlowdownOfTheFoesOwnHit() {
    bench.ability("swords", "kinetics", AbilitySlot.SECOND, 1);
    DuelBenches.duelist(bench, 1);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);

    DuelBenches.struck(bench, foe, 4D);
    // A melee hit with knockback slows its attacker straight after the damage event, to 60% of its ground speed.
    Vec3 hitting = foe.velocity();
    foe.setVelocity(new Vec3(hitting.x() * 0.6D, hitting.y(), hitting.z() * 0.6D));
    bench.advance(1);

    assertThat(foe.velocity().x())
        .isCloseTo(bench.handler("swords", "kinetics", AbilitySlot.SECOND, DuelistsSpace.class).getConfig().shoveForce,
            within(1.0E-9D));
  }
}
