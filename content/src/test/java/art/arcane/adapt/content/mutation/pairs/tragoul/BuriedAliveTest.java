package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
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

/** TragOul leading Excavation, second ability: Buried Alive sinks a saved player into soft ground for a moment. */
class BuriedAliveTest {
  private static final int Y = SignatureBench.Y;
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveOnDirtBuriesYouAndYouClimbOutAfterTwoSeconds() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "excavation", AbilitySlot.SECOND, BuriedAlive.class)).isNotNull();
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("dirt");

    RitesTestKit.lethal(bench);

    assertThat(bench.player.location().blockY()).isEqualTo(Y - 2);
    assertThat(bench.world.blockAt(0, Y, 0).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(0, Y - 1, 0).isAir()).isTrue();
    bench.advance(41);
    assertThat(bench.player.location().blockY()).isEqualTo(Y);
    assertThat(bench.world.blockAt(0, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y - 1, 0).type()).isEqualTo(DIRT);
  }

  @Test
  void theTopLevelKeepsYouDownForFourSeconds() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("sand");

    RitesTestKit.lethal(bench);
    bench.advance(61);

    assertThat(bench.player.location().blockY()).isEqualTo(Y - 2);
    bench.advance(20);
    assertThat(bench.player.location().blockY()).isEqualTo(Y);
  }

  @Test
  void aSaveOnStoneLeavesYouWhereYouStand() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("stone");

    RitesTestKit.lethal(bench);

    assertThat(bench.player.location().blockY()).isEqualTo(Y);
  }

  private void ground(String type) {
    bench.world.set(new BlockPos(0, Y - 1, 0), FakeBlockState.of(type));
    bench.world.set(new BlockPos(0, Y - 2, 0), FakeBlockState.of(type));
  }
}
