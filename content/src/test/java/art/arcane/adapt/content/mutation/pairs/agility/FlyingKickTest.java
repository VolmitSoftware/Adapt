package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Vec3;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Unarmed, first ability: Flying Kick hits harder right after a dash. */
class FlyingKickTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPunchRightAfterADashHitsHarder() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.kit.hit(bench.player, zombie, 3D, false).damage()).isGreaterThanOrEqualTo(5D);
    assertThat(zombie.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void aPunchLongAfterTheDashIsPlain() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.advance(40);

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(bench.kit.hit(bench.player, zombie, 3D, false).damage()).isLessThan(5D);
  }

  @Test
  void aStopAtTheWallDealsOneExtraHit() {
    learn(3);
    AgilityMob victim = AgilityMob.at(bench, "zombie", 0.5D, 2.7D);
    bench.world.set(0, SignatureBench.Y, 3, "stone");
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.player.setVelocity(new Vec3(0D, 0D, 2D));
    assertThat(bench.kit.hit(bench.player, victim, 1D, false).damage()).isEqualTo(16D);
    double before = victim.damageTaken();
    victim.setVelocity(Vec3.ZERO);
    bench.advance(22);
    assertThat(victim.damageTaken() - before).isEqualTo(4D);
  }

  @Test
  void aSecondPunchAndAStopOnOpenGroundGetNoBonus() {
    learn(3);
    AgilityMob victim = AgilityMob.at(bench, "zombie", 0.5D, 2.7D);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.kit.hit(bench.player, victim, 1D, false);
    victim.setVelocity(Vec3.ZERO);
    double before = victim.damageTaken();
    bench.advance(22);
    assertThat(victim.damageTaken()).isEqualTo(before);
    assertThat(bench.kit.hit(bench.player, victim, 1D, false).damage()).isEqualTo(1D);
  }

  private void learn(int level) {
    bench.ability("agility", "unarmed", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
