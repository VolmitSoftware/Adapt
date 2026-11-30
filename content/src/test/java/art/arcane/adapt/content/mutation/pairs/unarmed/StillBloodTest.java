package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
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

/** Unarmed leading Tragoul, second ability: Still Blood stores blood while meditating. */
class StillBloodTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillTragOul.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private StillBlood learn(int level) {
    bench.ability("unarmed", "tragoul", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "tragoul", AbilitySlot.SECOND, StillBlood.class);
  }

  @Test
  void eachMeditationSecondStoresHalfAHeartAtTheFirstLevel() {
    StillBlood blood = learn(1);
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
    moves.meditate();

    blood.onTick();

    assertThat(tide.blood(bench.player)).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void theTopLevelStoresAHeartAndAHalf() {
    StillBlood blood = learn(3);
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
    moves.meditate();

    blood.onTick();

    assertThat(tide.blood(bench.player)).isCloseTo(3D, within(1.0E-6D));
  }

  @Test
  void standingStoresNothing() {
    StillBlood blood = learn(3);
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 1);

    blood.onTick();

    assertThat(tide.blood(bench.player)).isZero();
  }
}
