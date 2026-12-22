package art.arcane.adapt.content;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.engine.ComponentRegistrar;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every built-in skill, adaptation, upgrade and signature starts without a handler the component registrar refuses
 * for declaring {@code @Handle(ignoreCancelled = false)} without {@code @ReceiveCancelledEvents}.
 */
class BuiltInCancelledFlagTest {
  @TempDir
  Path data;

  @Test
  void noBuiltInComponentIsLeftOutForTheCancelledFlag() {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
      registry.refreshSignatures();
      List<Object> components = new ArrayList<>();
      for (Skill<?> skill : registry.getSkills()) {
        components.add(skill);
        components.addAll(SkillHost.ownedAdaptations(skill));
      }
      List<MutationSlot> offered = new ArrayList<>();
      for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
        for (Signature<?> signature : mutated.getSignatures()) {
          offered.add(signature.getSlot());
        }
        components.addAll(mutated.builtParts());
      }
      List<String> refused = new ArrayList<>();
      for (Object component : components) {
        String misuse = ComponentRegistrar.cancelledFlagMisuse(component.getClass());
        if (misuse != null) {
          refused.add(misuse);
        }
      }

      // The registrar retires a rejected signature before builtParts() can expose it.
      assertThat(offered).containsExactlyInAnyOrderElementsOf(registry.getPairRegistry().signatureSlots());
      assertThat(components).hasSizeGreaterThan(300);
      assertThat(refused).isEmpty();
      assertThat(platform.log().warnings()).noneMatch(line -> line.contains("ignoreCancelled = false"));
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }
}
