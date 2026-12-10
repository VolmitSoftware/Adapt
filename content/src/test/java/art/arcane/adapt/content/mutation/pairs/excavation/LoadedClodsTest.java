package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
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

class LoadedClodsTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillRanged.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "ranged", AbilitySlot.FIRST, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "ranged", AbilitySlot.FIRST, LoadedClods.class)).isNotNull();
    }
    return zombie;
  }


  @Test
  void theFirstLevelHitsAQuarterHarder() {
    FakeLiving zombie = learn(1);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.damageTaken()).isCloseTo(PLAIN_CLOD * 1.25D, within(1.0E-6D));
    assertThat(zombie.effect(Id.minecraft("slowness"))).isNull();
  }

  @Test
  void theTopLevelPinsAndRicochetsOntoTheNextHostile() {
    FakeLiving zombie = learn(3);
    FakeLiving next = Ground.hostile(bench, hurler, 2.5D, 61D, 9.5D);

    Ground.clodAt(bench, zombie, "dirt");
    List<ProjectileRef> ricochet = Ground.balls(bench);
    assertThat(ricochet).hasSize(1);
    bench.adapt.post(new ProjectileHitEvent(ricochet.get(0), next, null, null));
    bench.advance(20);

    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
    assertThat(next.damageTaken()).isCloseTo(PLAIN_CLOD * 1.25D * 0.5D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityTheClodIsPlain() {
    FakeLiving zombie = learn(0);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.damageTaken()).isCloseTo(PLAIN_CLOD, within(1.0E-6D));
  }
}
