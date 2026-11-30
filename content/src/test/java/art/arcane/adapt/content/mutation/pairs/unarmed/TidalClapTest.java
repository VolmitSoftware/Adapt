package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Unarmed leading Seaborne, second ability: Tidal Clap pushes a wave underwater. */
class TidalClapTest {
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

  private TidalClap learn(int level) {
    bench.ability("unarmed", "seaborne", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "seaborne", AbilitySlot.SECOND, TidalClap.class);
  }

  @Test
  void anUnderwaterClapWashesLooseItemsBack() {
    learn(1);
    bench.player.setInWater(true);
    bench.world.dropItem(new Vec3(0.5D, SignatureBench.Y, 4.5D), FakeItem.of("cod"));

    moves.clap();

    assertThat(bench.world.items().get(0).velocity().z()).isNegative();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelPushesHarderThanTheFirst() {
    learn(3);
    bench.player.setInWater(true);

    moves.clap();
    bench.advance(3);

    assertThat(zombie.velocity().z()).isGreaterThan(1.6D + 0.9D);
  }

  @Test
  void aClapOnLandDoesNothing() {
    learn(3);
    bench.world.dropItem(new Vec3(0.5D, SignatureBench.Y, 4.5D), FakeItem.of("cod"));

    moves.clap();

    assertThat(bench.world.items().get(0).velocity().z()).isZero();
  }
}
