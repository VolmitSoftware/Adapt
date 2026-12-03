package art.arcane.adapt.content.declare;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.content.adaptation.architect.ArchitectGravityShift;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GravityDeclarationsTest {
  @Test
  void everyGravityBindingBelongsToGravityShift() {
    assertThat(GravityDeclarations.BINDINGS).hasSize(4);
    for (Binding binding : GravityDeclarations.BINDINGS) {
      assertThat(binding.ownedBy(ArchitectGravityShift.ID)).as(binding.id().toString()).isTrue();
    }
  }
}
