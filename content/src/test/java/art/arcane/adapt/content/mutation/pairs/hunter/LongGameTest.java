package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Ranged, third ability: Long Game carries a big game bonus to arrows. */
class LongGameTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "ranged", SkillRanged.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void anArrowInARavagerHitsAThirdHarder() {
    hunter.relearn(AbilitySlot.THIRD, 1);

    assertThat(shotAt("ravager")).isCloseTo(13D, within(1.0E-6D));
  }

  @Test
  void theTopLevelCarriesTheWholeBonus() {
    hunter.relearn(AbilitySlot.THIRD, 3);

    assertThat(shotAt("ravager")).isCloseTo(16D, within(1.0E-6D));
  }

  @Test
  void anArrowInAZombieStaysPlain() {
    hunter.relearn(AbilitySlot.THIRD, 3);

    assertThat(shotAt("zombie")).isCloseTo(10D, within(1.0E-6D));
  }

  private double shotAt(String type) {
    HunterMob target = hunter.mob(type, 0.5D, 8.5D, EntityTrait.MONSTER);
    return hunter.shoot(hunter.arrow(new Vec3(0D, 0D, 2D)), target, 10D).damage();
  }
}
