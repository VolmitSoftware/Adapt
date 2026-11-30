package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Brewing, second ability: Potion Pawn drinks a potion to cheapen a save. */
class PotionPawnTest {
  private static final Id POTION = Id.minecraft("potion");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBrewing.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHealingPotionIsDrunkAndTheSaveCostsOneLevelLess() {
    bench.ability("discovery", "brewing", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("discovery", "brewing", AbilitySlot.SECOND, PotionPawn.class)).isNotNull();
    bench.player.inventory().addItem(potion("healing"));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(21);
    assertThat(bench.count(POTION)).isZero();
    assertThat(bench.count(Id.minecraft("glass_bottle"))).isEqualTo(1);
  }

  @Test
  void theTopLevelTakesThreeLevelsOff() {
    bench.ability("discovery", "brewing", AbilitySlot.SECOND, 3);
    bench.player.inventory().addItem(potion("regeneration"));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(23);
    assertThat(bench.player.hasEffect(Id.minecraft("regeneration"))).isTrue();
  }

  @Test
  void otherPotionsAreLeftAlone() {
    bench.ability("discovery", "brewing", AbilitySlot.SECOND, 3);
    bench.player.inventory().addItem(potion("swiftness"));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(20);
    assertThat(bench.count(POTION)).isEqualTo(1);
  }

  private static FakeItem potion(String type) {
    FakeItem potion = new FakeItem(POTION, 1);
    potion.setPotionContents(PotionContents.of(Id.minecraft(type)));
    return potion;
  }
}
