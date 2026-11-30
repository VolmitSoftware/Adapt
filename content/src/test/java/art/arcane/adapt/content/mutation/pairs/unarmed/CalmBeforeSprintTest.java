package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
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

/** Unarmed leading Agility, third ability: Calm Before Sprint primes a sprint after Meditation. */
class CalmBeforeSprintTest {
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

  private CalmBeforeSprint learn(int level) {
    bench.ability("unarmed", "agility", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "agility", AbilitySlot.THIRD, CalmBeforeSprint.class);
  }

  private void sitAndRise(CalmBeforeSprint calm, double gained) {
    moves.meditate();
    calm.onTick();
    bench.player.setAbsorption(bench.player.absorption() + gained);
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    calm.onTick();
  }

  private double speedBonus() {
    double total = 0D;
    for (art.arcane.adapt.platform.entity.AttributeMod modifier : bench.player.modifiers(Attributes.MOVEMENT_SPEED)) {
      total += modifier.amount();
    }
    return total;
  }

  @Test
  void risingAfterThreeAbsorptionStartsTheSprintWithSomeWindUpAtTheFirstLevel() {
    CalmBeforeSprint calm = learn(1);
    sitAndRise(calm, 3D);

    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));

    assertThat(speedBonus()).isCloseTo(0.12D, within(1.0E-9D));
  }

  @Test
  void theTopLevelNeedsOneAbsorptionAndGivesTheFullWindUp() {
    CalmBeforeSprint calm = learn(3);
    sitAndRise(calm, 1D);

    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));

    assertThat(speedBonus()).isCloseTo(0.3D, within(1.0E-9D));
  }

  @Test
  void tooLittleAbsorptionPrimesNothing() {
    CalmBeforeSprint calm = learn(1);
    sitAndRise(calm, 1D);

    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));

    assertThat(speedBonus()).isZero();
  }
}
