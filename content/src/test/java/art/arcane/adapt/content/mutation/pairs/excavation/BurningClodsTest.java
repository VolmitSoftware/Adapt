package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BurningClodsTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillNether.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "nether", AbilitySlot.FIRST, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "nether", AbilitySlot.FIRST, BurningClods.class)).isNotNull();
    }
    return zombie;
  }


  @Test
  void aCrouchingThrowBurnsAndWeakensEvenWithOrdinaryDirt() {
    FakeLiving zombie = learn(3);
    bench.player.setSneaking(true);
    Ground.clodAt(bench, zombie, "dirt");
    assertThat(zombie.fireTicks()).isEqualTo(80);
    assertThat(zombie.effect(Id.minecraft("weakness"))).isNotNull();
  }

  @Test
  void aSoulSandClodSetsItsTargetAlight() {
    FakeLiving zombie = learn(1);

    Ground.clodAt(bench, zombie, "soul_sand");

    assertThat(zombie.fireTicks()).isEqualTo(40);
  }

  @Test
  void theTopLevelBurnsForFourSeconds() {
    FakeLiving zombie = learn(3);

    Ground.clodAt(bench, zombie, "soul_soil");

    assertThat(zombie.fireTicks()).isEqualTo(80);
  }

  @Test
  void aDirtClodDoesNotBurn() {
    FakeLiving zombie = learn(3);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.fireTicks()).isZero();
  }
}
