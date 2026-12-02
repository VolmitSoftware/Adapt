package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.platform.event.block.CrafterCraftEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy recipes pass Adapt's crafter gate, which refuses every other adaptation recipe. */
class GolemancyCrafterGateTest {
  private static final Id BLANK_CORE_KEY = Id.adapt("golemancy-blank-core");
  private static final Id GUARDIAN_CORE_KEY = Id.adapt("golemancy-guardian-core");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private BlockRef crafter;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    adapt.awaitTicks(registry::isRecipeRegistrationReady, 10_000L);
    assertThat(registry.getRequiredAdaptation(BLANK_CORE_KEY)).isNotNull();
    assertThat(registry.getRequiredAdaptation(GUARDIAN_CORE_KEY)).isNotNull();
    crafter = platform.world().blockAt(1, 61, 0);
    platform.world().blockInventory(crafter.pos(), new FakeInventory());
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aCrafterStillMakesTheBlankAnimusCoreAndARoleCore() {
    assertThat(adapt.post(new CrafterCraftEvent(crafter, BLANK_CORE_KEY, FakeItem.of("firework_star"))).isCancelled()).isFalse();
    assertThat(adapt.post(new CrafterCraftEvent(crafter, GUARDIAN_CORE_KEY, FakeItem.of("firework_star"))).isCancelled()).isFalse();
  }
}
