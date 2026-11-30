package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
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

/** Unarmed leading Golemancy, second ability: Shared Calm heals golems while meditating. */
class SharedCalmTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillGolemancy.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private SharedCalm learn(int level) {
    bench.ability("unarmed", "golemancy", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "golemancy", AbilitySlot.SECOND, SharedCalm.class);
  }

  @Test
  void meditatingHealsANearbyGolemOneAtTheFirstLevel() {
    SharedCalm calm = learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
      golem.mob().setHealth(50D);
      moves.meditate();

      calm.onTick();

      assertThat(golem.mob().health()).isCloseTo(51D, within(1.0E-9D));
    }
  }

  @Test
  void theTopLevelHealsThree() {
    SharedCalm calm = learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
      golem.mob().setHealth(50D);
      moves.meditate();

      calm.onTick();

      assertThat(golem.mob().health()).isCloseTo(53D, within(1.0E-9D));
    }
  }

  @Test
  void standingHealsNothing() {
    SharedCalm calm = learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
      golem.mob().setHealth(50D);

      calm.onTick();

      assertThat(golem.mob().health()).isEqualTo(50D);
    }
  }
}
