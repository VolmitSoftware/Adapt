package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TrenchCounterTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBlocking.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "blocking", AbilitySlot.FIRST, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "blocking", AbilitySlot.FIRST, TrenchCounter.class)).isNotNull();
    }
    return zombie;
  }

  @Test
  void eightBlocksDugWithAShieldBankAStackTheNextClodSpends() {
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    FakeLiving zombie = learn(1);
    zombie.teleport(new art.arcane.adapt.platform.value.Loc(bench.world, 0.5D, 61D, 80.5D),
        art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    for (int x = 2; x < 10; x++) {
      Ground.dig(bench, x, 60, 3, "dirt");
    }
    zombie.teleport(new art.arcane.adapt.platform.value.Loc(bench.world, 0.5D, 61D, 9.5D),
        art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    Ground.clodAt(bench, zombie, "dirt");
    double first = zombie.damageTaken();
    Ground.clodAt(bench, zombie, "dirt");

    assertThat(first).isCloseTo(PLAIN_CLOD + 1D, within(1.0E-6D));
    assertThat(zombie.damageTaken() - first).isCloseTo(PLAIN_CLOD, within(1.0E-6D));
  }

  @Test
  void withoutAShieldNothingIsBanked() {
    FakeLiving zombie = learn(3);
    zombie.teleport(new art.arcane.adapt.platform.value.Loc(bench.world, 0.5D, 61D, 80.5D),
        art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    for (int x = 2; x < 10; x++) {
      Ground.dig(bench, x, 60, 3, "dirt");
    }
    zombie.teleport(new art.arcane.adapt.platform.value.Loc(bench.world, 0.5D, 61D, 9.5D),
        art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.damageTaken()).isCloseTo(PLAIN_CLOD, within(1.0E-6D));
  }
}
