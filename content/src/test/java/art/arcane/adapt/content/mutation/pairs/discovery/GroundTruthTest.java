package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Swords, third ability: Ground Truth raises World Armor in a duel. */
class GroundTruthTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillSwords.class));
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"), 4D, AttributeOperation.ADD_VALUE));
    DiscoveryMob.zombie(bench, 2.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void oneFoeRaisesWorldArmorByHalf() {
    assertThat(armor(1)).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void theTopLevelDoublesIt() {
    assertThat(armor(3)).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void oneFoeRaisesTheArmorUnityPrimeRuns() {
    bench.player.removeModifier(Attributes.ARMOR, AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"));
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(UnityPrime.ID.toString(), "armor"), 4D, AttributeOperation.ADD_VALUE));

    assertThat(armor(1)).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void twoFoesAreNoDuel() {
    DiscoveryMob.zombie(bench, -2.5D, 0.5D);

    assertThat(armor(3)).isZero();
  }

  private double armor(int level) {
    bench.ability("discovery", "swords", AbilitySlot.THIRD, level);
    GroundTruth truth = bench.handler("discovery", "swords", AbilitySlot.THIRD, GroundTruth.class);
    truth.update(bench.player);
    bench.advance(1);
    AttributeMod mod = bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(truth.getId().toString(), "armor"));
    return mod == null ? 0D : mod.amount();
  }

  @Test
  void theDuelStartsWithOneGlintAndNoMotes() {
    List<AdaptEffectEvent> truths = DiscoveryBench.cues(bench, "ground_truth");
    List<AdaptEffectEvent> motes = DiscoveryBench.cues(bench, "armor_motes");
    bench.ability("discovery", "swords", AbilitySlot.THIRD, 3);
    GroundTruth truth = bench.handler("discovery", "swords", AbilitySlot.THIRD, GroundTruth.class);

    truth.update(bench.player);
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"), 8D, AttributeOperation.ADD_VALUE));
    truth.update(bench.player);
    bench.advance(1);

    assertThat(truths).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.args().entity("foe", null)).isNotNull());
    assertThat(motes).isEmpty();
  }
}
