package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Unarmed, second ability: Wall Kick launches you off a wall with a punch. */
class WallKickTest {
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
  void punchingWhileLatchedKicksYouOff() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    latch();

    bench.kit.hit(bench.player, zombie, 3D, false);

    assertThat(AgilityMoves.latched(bench.player)).isFalse();
    assertThat(bench.player.velocity().y()).isCloseTo(0.54D, within(1.0E-9D));
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aPunchOffTheWallIsPlain() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);

    bench.kit.hit(bench.player, zombie, 3D, false);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void theHeldCreatureTakesOneSlamOnLanding() {
    learn(3);
    SeismicThrow thrower = AgilityParents.learn(bench, "unarmed", SeismicThrow.class, 3);
    AgilityMob victim = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    assertThat(thrower.grab(bench.player, victim, 80)).isTrue();
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.advance(2);
    assertThat(victim.damageTaken()).isZero();
    bench.player.setOnGround(true);
    bench.advance(3);
    assertThat(thrower.held(bench.player.uuid())).isNull();
    assertThat(victim.damageTaken()).isEqualTo(12D);
  }

  @Test
  void releasingBeforeLandingCancelsTheSlam() {
    learn(3);
    SeismicThrow thrower = AgilityParents.learn(bench, "unarmed", SeismicThrow.class, 3);
    AgilityMob victim = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    assertThat(thrower.grab(bench.player, victim, 80)).isTrue();
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    thrower.grab.forget(bench.player);
    bench.player.setOnGround(true);
    bench.advance(3);
    assertThat(victim.damageTaken()).isZero();
  }

  private void latch() {
    bench.world.set(1, SignatureBench.Y, 0, "stone");
    AgilityParents.sprintJump(bench);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void learn(int level) {
    bench.ability("agility", "unarmed", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
