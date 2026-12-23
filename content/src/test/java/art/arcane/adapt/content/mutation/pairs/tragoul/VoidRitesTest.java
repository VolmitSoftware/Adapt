package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Rift, first ability: Void Rites blinks a saved player away and drains the hunters. */
class VoidRitesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillRift.class));
    for (int x = -14; x <= 14; x++) {
      for (int z = -14; z <= 14; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("stone"));
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveBlinksYouAwayAndDrainsEachHunterAtTheFirstLevel() {
    bench.ability("tragoul", "rift", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "rift", AbilitySlot.FIRST, VoidRites.class)).isNotNull();
    bench.upgrade("tragoul", Deathless.class, 1);
    RitesTestKit.Hunter hunter = RitesTestKit.hunter(bench, 2.5D, 0.5D);

    RitesTestKit.lethal(bench);
    bench.advance(2);

    assertThat(hunter.damageTaken()).isCloseTo(1D, within(1.0E-9D));
    assertThat(bench.player.health()).isCloseTo(2D, within(1.0E-9D));
    double moved = Math.sqrt(Math.pow(bench.player.location().x() - 0.5D, 2) + Math.pow(bench.player.location().z() - 0.5D, 2));
    assertThat(moved).isBetween(3D, 6.6D);
  }

  @Test
  void theBloodRunsFromTheHunterToWhereYouLand() {
    bench.ability("tragoul", "rift", AbilitySlot.FIRST, 1);
    bench.upgrade("tragoul", Deathless.class, 1);
    RitesTestKit.Hunter hunter = RitesTestKit.hunter(bench, 2.5D, 0.5D);

    try (TragoulCueSpy cues = new TragoulCueSpy()) {
      RitesTestKit.lethal(bench);
      bench.advance(2);

      assertThat(cues.named("drain")).singleElement().satisfies((TragoulCueSpy.Sent sent) -> {
        assertThat(sent.at().distance(bench.player.location())).isLessThan(1.0E-6D);
        Vec3 from = sent.args().vector("from", Vec3.ZERO);
        assertThat(from.x()).isCloseTo(hunter.location().x(), within(1.0E-4D));
        assertThat(from.z()).isCloseTo(hunter.location().z(), within(1.0E-4D));
      });
    }
  }

  @Test
  void theTopLevelDrainsThreeAndBlinksFurther() {
    bench.ability("tragoul", "rift", AbilitySlot.FIRST, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    RitesTestKit.Hunter hunter = RitesTestKit.hunter(bench, 2.5D, 0.5D);

    RitesTestKit.lethal(bench);
    bench.advance(2);

    assertThat(hunter.damageTaken()).isCloseTo(3D, within(1.0E-9D));
    double moved = Math.sqrt(Math.pow(bench.player.location().x() - 0.5D, 2) + Math.pow(bench.player.location().z() - 0.5D, 2));
    assertThat(moved).isGreaterThan(9D);
  }

  @Test
  void withoutASaveNothingHappens() {
    bench.ability("tragoul", "rift", AbilitySlot.FIRST, 3);
    RitesTestKit.Hunter hunter = RitesTestKit.hunter(bench, 2.5D, 0.5D);

    RitesTestKit.lethal(bench);
    bench.advance(2);

    assertThat(hunter.damageTaken()).isZero();
  }
}
