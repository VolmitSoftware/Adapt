package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillTaming;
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

class ClodCallTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillTaming.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "taming", AbilitySlot.FIRST, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "taming", AbilitySlot.FIRST, ClodCall.class)).isNotNull();
    }
    return zombie;
  }

  @Test
  void aClodSendsYourTwoNearestPetsAtTheMobAndMarksIt() {
    FakeLiving zombie = learn(1);
    DigMob near = DigMob.pet(bench.platform, bench.player, 2.5D, 0.5D);
    DigMob far = DigMob.pet(bench.platform, bench.player, 8.5D, 0.5D);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(near.target()).isSameAs(zombie);
    assertThat(far.target()).isSameAs(zombie);
    assertThat(zombie.effect(Id.minecraft("glowing")).durationTicks()).isEqualTo(120);
    assertThat(zombie.isGlowing()).isFalse();
  }

  @Test
  void theTopLevelSendsThreePets() {
    FakeLiving zombie = learn(3);
    DigMob a = DigMob.pet(bench.platform, bench.player, 2.5D, 0.5D);
    DigMob b = DigMob.pet(bench.platform, bench.player, 3.5D, 0.5D);
    DigMob c = DigMob.pet(bench.platform, bench.player, 4.5D, 0.5D);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(List.of(a.target(), b.target(), c.target())).containsOnly(zombie);
  }

  @Test
  void anotherPlayersPetIsNotCalled() {
    FakeLiving zombie = learn(3);
    DigMob stray = DigMob.pet(bench.platform, bench.player, 2.5D, 0.5D);
    stray.setTameOwner(java.util.UUID.randomUUID());

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(stray.target()).isNull();
  }
}
