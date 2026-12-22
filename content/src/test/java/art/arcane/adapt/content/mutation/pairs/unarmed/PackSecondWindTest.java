package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** Unarmed leading Taming, third ability: Pack Second Wind heals your pets on a kill. */
class PackSecondWindTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillTaming.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private PackSecondWind learn(int level) {
    bench.ability("unarmed", "taming", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "taming", AbilitySlot.THIRD, PackSecondWind.class);
  }

  private FakeLiving hurtWolf() {
    FakeLiving wolf = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    wolf.setTameOwner(bench.player.uuid());
    wolf.setHealth(5D);
    return wolf;
  }

  @Test
  void aBareHandKillHealsAPetFourAtTheFirstLevel() {
    learn(1);
    FakeLiving wolf = hurtWolf();

    moves.kill(zombie);

    assertThat(wolf.health()).isCloseTo(9D, within(1.0E-9D));
  }

  @Test
  void theTopLevelHealsEight() {
    learn(3);
    FakeLiving wolf = hurtWolf();

    moves.kill(zombie);

    assertThat(wolf.health()).isCloseTo(13D, within(1.0E-9D));
  }

  @Test
  void aKillWithASwordHealsNothing() {
    learn(3);
    FakeLiving wolf = hurtWolf();
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    moves.kill(zombie);

    assertThat(wolf.health()).isEqualTo(5D);
  }
}
