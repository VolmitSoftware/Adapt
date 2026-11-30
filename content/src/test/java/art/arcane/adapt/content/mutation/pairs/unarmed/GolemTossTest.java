package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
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

/** Unarmed leading Golemancy, third ability: Golem Toss hurls your small golem. */
class GolemTossTest {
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

  private GolemToss learn(int level) {
    bench.ability("unarmed", "golemancy", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "golemancy", AbilitySlot.THIRD, GolemToss.class);
  }

  private void grab(GolemRig.Golem golem) {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, null));
  }

  @Test
  void aTossedCopperGolemHurtsTheFirstCreatureItReachesAtTheFirstLevel() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GUARDIAN, 0.5D, 1.5D);

      grab(golem);
      bench.advance(1);

      assertThat(golem.mob().velocity().z()).isPositive();
      assertThat(zombie.damageTaken()).isCloseTo(3D, within(1.0E-9D));
      assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
    }
  }

  @Test
  void theTopLevelHitsForFive() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.FROST, GolemCoreType.GUARDIAN, 0.5D, 1.5D);

      grab(golem);
      bench.advance(1);

      assertThat(zombie.damageTaken()).isCloseTo(5D, within(1.0E-9D));
    }
  }

  @Test
  void anIronGolemCannotBeTossed() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D);

      grab(golem);
      bench.advance(1);

      assertThat(zombie.damageTaken()).isZero();
    }
  }
}
