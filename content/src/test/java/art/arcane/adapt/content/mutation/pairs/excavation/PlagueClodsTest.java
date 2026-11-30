package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillTragOul;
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

class PlagueClodsTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillTragOul.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "tragoul", AbilitySlot.SECOND, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "tragoul", AbilitySlot.SECOND, PlagueClods.class)).isNotNull();
    }
    return zombie;
  }


  @Test
  void aClodPoisonsAndThePoisonJumpsWhenTheMobDies() {
    FakeLiving zombie = learn(1);
    FakeLiving next = Ground.hostile(bench, hurler, 2.5D, 61D, 9.5D);

    Ground.clodAt(bench, zombie, "dirt");
    bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDeathEvent(zombie, bench.player, bench.player,
        bench.player, art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, new java.util.ArrayList<>(), 0));

    assertThat(zombie.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(40);
    assertThat(next.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(40);
  }

  @Test
  void theTopLevelPoisonsForFourSeconds() {
    FakeLiving zombie = learn(3);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(80);
  }

  @Test
  void withoutTheAbilityNothingIsPoisoned() {
    FakeLiving zombie = learn(0);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("poison"))).isNull();
  }
}
