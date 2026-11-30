package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Axes, first ability: Breaching Trident strips armor with thrown trident hits. */
class BreachingTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aThrownHitStripsOneStackAtTheFirstLevel() {
    sea.ability(AbilitySlot.FIRST, 1, BreachingTrident.class);
    FakeLiving zombie = armored();

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.tridentHit(sea.throwTrident(), zombie, 4D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(8D);
  }

  @Test
  void theTopLevelStacksThreeTimes() {
    sea.ability(AbilitySlot.FIRST, 3, BreachingTrident.class);
    FakeLiving zombie = armored();

    for (int hit = 0; hit < 4; hit++) {
      sea.tridentHit(sea.throwTrident(), zombie, 4D);
    }

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(4D);
  }

  @Test
  void withoutTheAbilityArmorStays() {
    sea.mutateOnly();
    FakeLiving zombie = armored();

    sea.tridentHit(sea.throwTrident(), zombie, 4D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }

  private FakeLiving armored() {
    FakeLiving zombie = sea.zombie(3D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    return zombie;
  }
}
