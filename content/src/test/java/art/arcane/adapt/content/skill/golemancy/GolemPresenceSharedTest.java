package art.arcane.adapt.content.skill.golemancy;

import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GolemPresenceSharedTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id POISON = Id.minecraft("poison");

  @Test
  void onlyBeneficialNonAmbientEffectsAreSharedCappedByTheWindowAndTheOwnersTimeLeft() {
    RegistryLookup registries = mock(RegistryLookup.class);
    when(registries.effectCategory(SPEED)).thenReturn(EffectCategory.BENEFICIAL);
    when(registries.effectCategory(REGENERATION)).thenReturn(EffectCategory.BENEFICIAL);
    when(registries.effectCategory(POISON)).thenReturn(EffectCategory.HARMFUL);

    List<EffectInstance> shared = GolemPresence.shared(List.of(
        EffectInstance.of(SPEED, 1200, 1),
        EffectInstance.of(REGENERATION, 7, 0),
        EffectInstance.of(POISON, 600, 0),
        EffectInstance.of(Id.minecraft("haste"), 600, 0).withAmbient(true)), registries, 30);

    assertThat(shared).containsExactly(EffectInstance.of(SPEED, 30, 1), EffectInstance.of(REGENERATION, 7, 0));
  }

  @Test
  void anInfiniteEffectIsSharedForOneWindowAtATime() {
    RegistryLookup registries = mock(RegistryLookup.class);
    when(registries.effectCategory(SPEED)).thenReturn(EffectCategory.BENEFICIAL);

    assertThat(GolemPresence.shared(List.of(EffectInstance.of(SPEED, EffectInstance.INFINITE, 0)), registries, 30))
        .containsExactly(EffectInstance.of(SPEED, 30, 0));
  }
}
