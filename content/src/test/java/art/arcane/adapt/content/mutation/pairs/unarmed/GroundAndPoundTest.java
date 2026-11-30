package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Hunter, first ability: Ground and Pound lands a mob with focus stacks. */
class GroundAndPoundTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillHunter.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private GroundAndPound learn(int level) {
    bench.ability("unarmed", "hunter", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "hunter", AbilitySlot.FIRST, GroundAndPound.class);
  }

  private void throwAndLand() {
    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.4D, 0D), false);
    moves.fly(zombie, new Vec3(0D, -0.2D, 0D), true);
  }

  @Test
  void theNextPunchAfterTheLandingHitsAtOneStackAtTheFirstLevel() {
    learn(1);
    throwAndLand();

    double punch = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    double plain = bench.kit.hit(bench.player, zombie, 10D, false).damage();

    assertThat(punch).isCloseTo(plain * 1.07D, within(0.01D));
    assertThat(zombie.hasEffect(Id.minecraft("glowing"))).isFalse();
  }

  @Test
  void theTopLevelCarriesThreeStacksAndATrail() {
    learn(3);
    throwAndLand();

    double punch = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    double plain = bench.kit.hit(bench.player, zombie, 10D, false).damage();

    assertThat(punch).isCloseTo(plain * 1.21D, within(0.01D));
    assertThat(zombie.hasEffect(Id.minecraft("glowing"))).isTrue();
  }

  @Test
  void aMobStillInTheAirCarriesNothing() {
    learn(3);
    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.4D, 0D), false);

    double punch = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    double plain = bench.kit.hit(bench.player, zombie, 10D, false).damage();

    assertThat(punch).isEqualTo(plain);
  }
}
