package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Pickaxe, third ability: Cave In seals a saved player in stone underground. */
class CaveInTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveUndergroundClosesStoneAroundYouAndOpensItAfterTwoSeconds() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "pickaxe", AbilitySlot.THIRD, CaveIn.class)).isNotNull();
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));

    assertThat(RitesTestKit.lethal(bench).isCancelled()).isTrue();

    assertThat(bench.world.blockAt(1, Y, 0).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(0, Y + 2, 0).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(0, Y, 0).isAir()).isTrue();
    bench.advance(41);
    assertThat(bench.world.blockAt(1, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y + 2, 0).isAir()).isTrue();
  }

  @Test
  void theTopLevelHoldsTheStoneForFourSeconds() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));

    RitesTestKit.lethal(bench);
    bench.advance(61);

    assertThat(bench.world.blockAt(-1, Y + 1, 0).type()).isEqualTo(STONE);
    bench.advance(20);
    assertThat(bench.world.blockAt(-1, Y + 1, 0).isAir()).isTrue();
  }

  @Test
  void aSaveUnderOpenSkySealsNothing() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", Deathless.class, 1);

    RitesTestKit.lethal(bench);

    assertThat(bench.world.blockAt(1, Y, 0).isAir()).isTrue();
  }

  @Test
  void aHitThatIsNotSavedSealsNothing() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));

    RitesTestKit.lethal(bench);

    assertThat(bench.world.blockAt(1, Y, 0).isAir()).isTrue();
  }
}
