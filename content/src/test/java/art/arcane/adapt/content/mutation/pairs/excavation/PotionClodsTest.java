package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillBrewing;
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

class PotionClodsTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBrewing.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "brewing", AbilitySlot.FIRST, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "brewing", AbilitySlot.FIRST, PotionClods.class)).isNotNull();
    }
    return zombie;
  }


  @Test
  void aSplashPotionInTheOffHandCoatsTheClodAtHalfLength() {
    FakeLiving zombie = learn(1);
    FakeItem potion = FakeItem.of("splash_potion");
    potion.setPotionContents(art.arcane.adapt.platform.item.PotionContents.of(Id.minecraft("poison")));
    bench.player.inventory().setOffHand(potion);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(450);
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void theTopLevelCoatsThreeClodsWithOnePotion() {
    FakeLiving zombie = learn(3);
    FakeItem potion = FakeItem.of("splash_potion");
    potion.setPotionContents(art.arcane.adapt.platform.item.PotionContents.of(Id.minecraft("slowness")));
    potion.setAmount(2);
    bench.player.inventory().setOffHand(potion);

    Ground.clodAt(bench, zombie, "dirt");
    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(1800);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void noPotionMeansAPlainClod() {
    FakeLiving zombie = learn(3);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effects()).isEmpty();
  }
}
