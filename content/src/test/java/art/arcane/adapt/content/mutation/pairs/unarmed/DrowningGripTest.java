package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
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

/** Unarmed leading Seaborne, first ability: Drowning Grip drags a grabbed creature under. */
class DrowningGripTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillSeaborne.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private DrowningGrip learn(int level) {
    bench.ability("unarmed", "seaborne", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "seaborne", AbilitySlot.FIRST, DrowningGrip.class);
  }

  private void grabInWater() {
    bench.upgrade("unarmed", SeismicThrow.class, 3);
    bench.player.setInWater(true);
    zombie.setInWater(true);
    zombie.setRemainingAir(300);
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, zombie, 1D, false);
  }

  @Test
  void aGrabStealsOnlyAvailableAirAndStopsWhenTheVictimSurfaces() {
    learn(3);
    grabInWater();
    bench.player.setRemainingAir(100);
    zombie.setRemainingAir(40);
    bench.advance(21);
    assertThat(bench.player.remainingAir()).isEqualTo(140);
    zombie.setInWater(false);
    zombie.setRemainingAir(300);
    bench.advance(21);
    assertThat(zombie.remainingAir()).isEqualTo(300);
    assertThat(bench.player.remainingAir()).isEqualTo(140);
  }

  @Test
  void aGrabInWaterDrainsABubbleASecondAtTheFirstLevel() {
    learn(1);
    grabInWater();

    bench.advance(20);

    assertThat(zombie.remainingAir()).isEqualTo(270);
    assertThat(zombie.velocity().y()).isNegative();
  }

  @Test
  void theTopLevelDrainsThreeBubblesASecond() {
    learn(3);
    grabInWater();

    bench.advance(20);

    assertThat(zombie.remainingAir()).isEqualTo(210);
  }

  @Test
  void aGrabOnLandDrainsNothing() {
    learn(3);
    bench.upgrade("unarmed", SeismicThrow.class, 3);
    zombie.setRemainingAir(300);
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, zombie, 1D, false);

    bench.advance(20);

    assertThat(zombie.remainingAir()).isEqualTo(300);
  }
}
