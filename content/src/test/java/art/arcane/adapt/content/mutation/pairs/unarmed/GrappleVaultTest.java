package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Unarmed leading Agility, second ability: Grapple Vault pushes off a thrown body. */
class GrappleVaultTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAgility.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private GrappleVault learn(int level) {
    bench.ability("unarmed", "agility", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "agility", AbilitySlot.SECOND, GrappleVault.class);
  }

  @Test
  void hurlingInTheAirLaunchesYouBackAtTheFirstLevel() {
    learn(1);
    bench.player.setOnGround(false);

    moves.hurl(zombie);

    assertThat(bench.player.velocity().z()).isCloseTo(-0.48D, within(1.0E-6D));
    assertThat(bench.player.velocity().y()).isCloseTo(0.42D, within(1.0E-6D));
  }

  @Test
  void theTopLevelGivesAFullWallLaunch() {
    learn(3);
    bench.player.setOnGround(false);

    moves.hurl(zombie);

    assertThat(bench.player.velocity().y()).isCloseTo(0.7D, within(1.0E-6D));
  }

  @Test
  void hurlingOnTheGroundLaunchesNothing() {
    learn(3);

    moves.hurl(zombie);

    assertThat(bench.player.velocity().y()).isZero();
  }
}
