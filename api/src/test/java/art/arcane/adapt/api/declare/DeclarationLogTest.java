package art.arcane.adapt.api.declare;

import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeclarationLogTest {
  @Test
  void anAddonDeclaresOnceAndChangesTheFingerprint() {
    String before = DeclarationLog.snapshot().fingerprint();
    Counting addon = new Counting("declared_once", "declared_once");

    DeclarationLog.declare(addon);
    DeclarationLog.declare(addon);
    DeclarationSet after = DeclarationLog.snapshot();

    assertThat(addon.calls).isEqualTo(1);
    assertThat(after.cues()).containsKey(Id.of("declared_once", "spark"));
    assertThat(after.fingerprint()).hasSize(16).isNotEqualTo(before);
    assertThat(DeclarationLog.snapshot().fingerprint()).isEqualTo(after.fingerprint());
  }

  @Test
  void anIdOutsideTheAddonsNamespaceIsRefused() {
    assertThatThrownBy(() -> DeclarationLog.declare(new Counting("declares_wrong", "someone_else")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("someone_else:spark");
  }

  @Test
  void aBindingMarksOnlyItsOwnersAsBound() {
    Id owner = Id.of("bound_owner", "skill/ability");
    DeclarationLog.declare(new AdaptAddon() {
      @Override
      public String namespace() {
        return "bound_owner";
      }

      @Override
      public void register(ContentRegistrar registrar) {
      }

      @Override
      public void declare(Declarations declarations) {
        declarations.binding(Binding.builder(Id.of("bound_owner", "press"), VanillaAction.SNEAK).owner(owner).build());
      }
    });

    assertThat(DeclarationLog.bound(owner)).isTrue();
    assertThat(DeclarationLog.bound(Id.of("bound_owner", "skill/other"))).isFalse();
  }

  private static final class Counting implements AdaptAddon {
    private final String namespace;
    private final String cueNamespace;
    private int calls;

    private Counting(String namespace, String cueNamespace) {
      this.namespace = namespace;
      this.cueNamespace = cueNamespace;
    }

    @Override
    public String namespace() {
      return namespace;
    }

    @Override
    public void register(ContentRegistrar registrar) {
    }

    @Override
    public void declare(Declarations declarations) {
      calls++;
      declarations.cue(Id.of(cueNamespace, "spark"), CueSource.data());
    }
  }
}
