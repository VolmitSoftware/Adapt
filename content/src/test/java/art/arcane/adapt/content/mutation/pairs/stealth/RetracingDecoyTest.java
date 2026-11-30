package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Chronos, second ability: Retracing Decoy walks back along your path. */
class RetracingDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theDecoyWalksBackTheWayYouCame() {
    bench.ability("stealth", "chronos", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "chronos", AbilitySlot.SECOND, RetracingDecoy.class)).isNotNull();
    PairTests.move(bench, 0D);
    bench.player.moveTo(bench.player.location().add(4D, 0D, 0D));

    FakeLiving decoy = PairTests.decoy(bench);
    bench.advance(10);

    assertThat(decoy.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void withNoPathTheDecoyStaysPut() {
    bench.ability("stealth", "chronos", AbilitySlot.SECOND, 3);
    bench.player.moveTo(bench.player.location().add(4D, 0D, 0D));

    FakeLiving decoy = PairTests.decoy(bench);
    bench.advance(10);

    assertThat(decoy.location().x()).isCloseTo(4.5D, within(1.0E-9D));
  }
}
