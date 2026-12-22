package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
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

/** Unarmed leading Excavation, second ability: Six Feet Under buries a wounded creature a throw lands on natural ground. */
class SixFeetUnderTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private UnarmedCueSpy cues;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillExcavation.class));
    moves = new UnarmedMoves(bench);
    cues = new UnarmedCueSpy();
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    cues.close();
    moves.close();
    bench.close();
  }

  private void learn(int level) {
    bench.ability("unarmed", "excavation", AbilitySlot.SECOND, level);
    bench.handler("unarmed", "excavation", AbilitySlot.SECOND, SixFeetUnder.class);
  }

  private void throwOnto(FakeLiving target, String ground) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 2), FakeBlockState.of(ground));
    land(target);
  }

  private void land(FakeLiving target) {
    moves.hurl(target);
    moves.fly(target, new Vec3(0D, 0.4D, 0D), false);
    moves.fly(target, new Vec3(0D, -0.2D, 0D), true);
  }

  @Test
  void aCreatureAtAFifthOfItsHealthIsBuriedAtTheFirstLevel() {
    learn(1);
    zombie.setHealth(4D);

    throwOnto(zombie, "grass_block");

    assertThat(zombie.health()).isLessThanOrEqualTo(0D);
    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(4D);
    assertThat(cues.sent("six_feet_under")).isTrue();
  }

  @Test
  void aSlightlyHealthierCreatureIsOnlyStuckAtTheFirstLevel() {
    learn(1);
    zombie.setHealth(5D);

    throwOnto(zombie, "grass_block");

    assertThat(zombie.health()).isGreaterThan(0D);
    assertThat(Roots.rooted(zombie)).isTrue();
  }

  @Test
  void theThresholdRisesWithTheLevel() {
    learn(2);
    zombie.setHealth(6D);
    FakeLiving healthier = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    healthier.setHealth(7D);

    throwOnto(zombie, "dirt");

    assertThat(zombie.health()).isLessThanOrEqualTo(0D);
    land(healthier);
    assertThat(healthier.health()).isGreaterThan(0D);
  }

  @Test
  void theTopLevelBuriesBelowFortyPercent() {
    learn(3);
    zombie.setHealth(8D);

    throwOnto(zombie, "stone");

    assertThat(zombie.health()).isLessThanOrEqualTo(0D);
  }

  @Test
  void aBossIsNeitherBuriedNorHeld() {
    learn(3);
    FakeLiving warden = new FakeLiving(Id.minecraft("warden"), new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D));
    bench.world.add(warden);
    warden.setHealth(10D);

    throwOnto(warden, "dirt");

    assertThat(warden.health()).isEqualTo(10D);
    assertThat(Roots.rooted(warden)).isFalse();
  }

  @Test
  void placedGroundDoesNothing() {
    learn(3);
    zombie.setHealth(2D);
    moves.place(0, SignatureBench.Y - 1, 2, "dirt");

    land(zombie);

    assertThat(zombie.health()).isEqualTo(2D);
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void thinAirUnderTheLandingDoesNothing() {
    learn(3);
    zombie.setHealth(2D);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 2), FakeBlockState.of("air"));

    land(zombie);

    assertThat(zombie.health()).isEqualTo(2D);
  }

  @Test
  void theGroundItselfIsNotChanged() {
    learn(3);
    zombie.setHealth(2D);

    throwOnto(zombie, "grass_block");

    assertThat(bench.world.blockAt(0, SignatureBench.Y - 1, 2).type()).isEqualTo(Id.minecraft("grass_block"));
  }
}
