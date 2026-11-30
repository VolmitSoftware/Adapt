package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Loc;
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

/** Unarmed leading Golemancy, first ability: Tag Team has your golem slam a thrown mob. */
class TagTeamTest {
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

  private TagTeam learn(int level) {
    bench.ability("unarmed", "golemancy", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "golemancy", AbilitySlot.FIRST, TagTeam.class);
  }

  @Test
  void aCreatureThrownPastYourIronGolemIsSlammedAtTheFirstLevel() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 4D);

      moves.hurl(zombie);
      zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 3.5D));
      moves.fly(zombie, new Vec3(0D, 0.2D, 0.6D), false);

      assertThat(zombie.damageTaken()).isCloseTo(5D, within(1.0E-9D));
    }
  }

  @Test
  void theTopLevelSlamsAtTheGolemsFullAttack() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 4D);

      moves.hurl(zombie);
      zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 3.5D));
      moves.fly(zombie, new Vec3(0D, 0.2D, 0.6D), false);

      assertThat(zombie.damageTaken()).isCloseTo(10D, within(1.0E-9D));
    }
  }

  @Test
  void aCopperGolemDoesNotCatch() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.COPPER, GolemCoreType.GUARDIAN, 0.5D, 4D);

      moves.hurl(zombie);
      zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 3.5D));
      moves.fly(zombie, new Vec3(0D, 0.2D, 0.6D), false);

      assertThat(zombie.damageTaken()).isZero();
    }
  }
}
