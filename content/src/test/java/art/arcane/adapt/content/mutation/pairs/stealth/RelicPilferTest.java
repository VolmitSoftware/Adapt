package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Discovery, second ability: Relic Pilfer lifts a relic from an unseen target. */
class RelicPilferTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenHitLiftsOneRelicPerMob() {
    bench.ability("stealth", "discovery", AbilitySlot.SECOND, 1);
    bench.handler("stealth", "discovery", AbilitySlot.SECOND, RelicPilfer.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);

    bench.kit.hit(bench.player, mob, 1D, false);
    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(bench.player.inventory().contents().stream().filter(item -> item != null && !item.isEmpty()).count())
        .isEqualTo(1L);
  }

  @Test
  void aSeenHitLiftsNothing() {
    bench.ability("stealth", "discovery", AbilitySlot.SECOND, 3);
    bench.handler("stealth", "discovery", AbilitySlot.SECOND, RelicPilfer.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};

    bench.kit.hit(bench.player, PairTests.mob(bench), 1D, false);

    assertThat(bench.player.inventory().contents().stream().filter(item -> item != null && !item.isEmpty()).count())
        .isZero();
  }
}
