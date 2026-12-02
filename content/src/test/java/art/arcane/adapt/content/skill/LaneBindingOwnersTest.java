package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.input.Binding;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Every binding Architect, Brewing, Enchanting and Tragoul declare names the abilities it activates. */
class LaneBindingOwnersTest {
  @Test
  void everyBindingHasAnOwnerAndItsSkillsCategory() throws IllegalAccessException {
    for (Class<?> declarations : List.of(ArchitectDeclarations.class, BrewingDeclarations.class,
        EnchantingDeclarations.class, TragOulDeclarations.class)) {
      for (Field field : declarations.getDeclaredFields()) {
        if (field.getType() != Binding.class || !Modifier.isStatic(field.getModifiers())) {
          continue;
        }
        Binding binding = (Binding) field.get(null);
        assertThat(binding.owners()).as(binding.id().toString()).isNotEmpty();
        assertThat(binding.category().path()).as(binding.id().toString()).isEqualTo(binding.id().path().split("/")[0]);
      }
    }
  }
}
