package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillAxes;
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

class BarbedClodsTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAxes.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "axes", AbilitySlot.THIRD, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "axes", AbilitySlot.THIRD, BarbedClods.class)).isNotNull();
    }
    return zombie;
  }


  @Test
  void twoClodsMakeOneSunderStackAtTheFirstLevel() {
    FakeLiving zombie = learn(1);
    zombie.setAttributeBase(art.arcane.adapt.api.attribute.Attributes.ARMOR, 10D);

    Ground.clodAt(bench, zombie, "dirt");
    double afterOne = zombie.attributeValue(art.arcane.adapt.api.attribute.Attributes.ARMOR);
    Ground.clodAt(bench, zombie, "dirt");

    assertThat(afterOne).isEqualTo(10D);
    assertThat(zombie.attributeValue(art.arcane.adapt.api.attribute.Attributes.ARMOR)).isLessThan(10D);
  }

  @Test
  void withoutTheAbilityArmorStays() {
    FakeLiving zombie = learn(0);
    zombie.setAttributeBase(art.arcane.adapt.api.attribute.Attributes.ARMOR, 10D);

    Ground.clodAt(bench, zombie, "dirt");
    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.attributeValue(art.arcane.adapt.api.attribute.Attributes.ARMOR)).isEqualTo(10D);
  }
}
