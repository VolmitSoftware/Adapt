package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

class TamingStableHandTest {
  @Test
  void biasGrowsWithLevelAndFavorsHigherLevels() {
    assertThat(TamingStableHand.bias(0.0, 0.1, 0.2, 0.3)).isCloseTo(0.1, offset(1.0E-9));
    assertThat(TamingStableHand.bias(0.5, 0.1, 0.2, 0.3)).isCloseTo(0.2, offset(1.0E-9));
    assertThat(TamingStableHand.bias(1.0, 0.1, 0.2, 0.3)).isCloseTo(0.3, offset(1.0E-9));
  }

  @Test
  void biasIsClampedToTheConfiguredMaximum() {
    assertThat(TamingStableHand.bias(1.0, 0.2, 0.5, 0.4)).isCloseTo(0.4, offset(1.0E-9));
  }

  @Test
  void fallBonusScalesTenBlocksPerFullBias() {
    assertThat(TamingStableHand.fallBonusBlocks(0.1)).isCloseTo(1.0, offset(1.0E-9));
    assertThat(TamingStableHand.fallBonusBlocks(0.2)).isCloseTo(2.0, offset(1.0E-9));
    assertThat(TamingStableHand.fallBonusBlocks(0.3)).isCloseTo(3.0, offset(1.0E-9));
  }

  @Test
  void successfulShapingConfirmsWithOneLeadTie() {
    assertThat(TamingStableHand.CONFIRMATION).isEqualTo(Id.minecraft("item.lead.tied"));
  }

  @Test
  void contentSoundFitsTheSpecies() {
    assertThat(TamingStableHand.contentSound(Id.minecraft("horse"))).contains(Id.minecraft("entity.horse.breathe"));
    assertThat(TamingStableHand.contentSound(Id.minecraft("cat"))).contains(Id.minecraft("entity.cat.purr"));
    assertThat(TamingStableHand.contentSound(Id.minecraft("wolf"))).contains(Id.minecraft("entity.wolf.ambient"));
    assertThat(TamingStableHand.contentSound(Id.minecraft("parrot"))).contains(Id.minecraft("entity.parrot.ambient"));
  }

  @Test
  void stableHandStateRecognizesAnyAppliedAttributeModifier() {
    AttributeMod speed = new AttributeMod(Id.of("adapt", "tame-stable-speed"), 0.1D, AttributeOperation.ADD_MULTIPLIED_BASE);

    assertThat(TamingStableHand.hasAppliedBias(speed, null, null)).isTrue();
    assertThat(TamingStableHand.hasAppliedBias(null, null, null)).isFalse();
  }
}
