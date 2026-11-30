package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillExcavation;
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

/** Excavation leading Enchanting, second ability: Enchanted Clods adds damage per Efficiency level to a clod. */
class EnchantedClodsTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillEnchanting.class));
    FakeItem shovel = Ground.shovel();
    shovel.setEnchantment(Id.minecraft("efficiency"), 4);
    bench.player.holding(shovel);
    hurler = Ground.learn(bench, ExcavationClodHurler.class, 5);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aClodFromAnEfficiencyFourShovelHitsTwoHarderAtTheFirstLevel() {
    bench.ability("excavation", "enchanting", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("excavation", "enchanting", AbilitySlot.SECOND, EnchantedClods.class)).isNotNull();

    assertThat(throwAtZombie().damageTaken()).isCloseTo(PLAIN_CLOD + 2D, within(1.0E-6D));
  }

  @Test
  void theTopLevelAddsAWholePointPerLevel() {
    bench.ability("excavation", "enchanting", AbilitySlot.SECOND, 3);

    assertThat(throwAtZombie().damageTaken()).isCloseTo(PLAIN_CLOD + 4D, within(1.0E-6D));
  }

  @Test
  void aPlainShovelThrowsAPlainClod() {
    bench.ability("excavation", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.holding(Ground.shovel());

    assertThat(throwAtZombie().damageTaken()).isCloseTo(PLAIN_CLOD, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityTheClodIsPlain() {
    bench.kit.mutate("excavation", "enchanting");

    assertThat(throwAtZombie().damageTaken()).isCloseTo(PLAIN_CLOD, within(1.0E-6D));
  }

  private FakeLiving throwAtZombie() {
    FakeLiving zombie = Ground.hostile(bench, hurler, 0.5D, 61D, 9.5D);
    Ground.dig(bench, 0, 60, 1, "dirt");
    bench.adapt.post(new ProjectileHitEvent(Ground.onlyBall(bench), zombie, null, null));
    bench.advance(20);
    return zombie;
  }
}
