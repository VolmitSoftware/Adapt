package art.arcane.adapt.content.mutation.pairs.agility;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHunter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Hunter, third ability: Quarry Pounce primes a hit by landing beside the quarry. */
class QuarryPounceTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
 
  @Test
  void landingBesideYourQuarryPrimesTheNextHit() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);

    sprintJumpAndLand();

    assertThat(bench.kit.hit(bench.player, zombie, 3D, false).damage()).isEqualTo(5D);
  }

  @Test
  void landingFarFromItPrimesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 6.5D, 6.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);

    sprintJumpAndLand();

    assertThat(bench.kit.hit(bench.player, zombie, 3D, false).damage()).isEqualTo(3D);
  }

  private void sprintJumpAndLand() {
    AgilityParents.sprintJump(bench);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "hunter", AbilitySlot.THIRD, level);
  }
}
