package art.arcane.adapt.engine.gui;

import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.player.PlayerChatEvent;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PromptsInstallTest {
  @TempDir
  Path data;

  @Test
  void theCoreInstallsOnePromptRoutineWithItsChatFallbackForItsLifetime() {
    try (TestAdapt adapt = TestAdapt.start(TestPlatform.builder(data.resolve("plugin")).build(), List.of())) {
      assertThat(AdaptPorts.isInstalled(MenuPrompts.class)).isTrue();
      assertThat(MenuPrompts.current()).isInstanceOf(Prompts.class);
      assertThat(adapt.bus().hasListeners(PlayerChatEvent.class, EventPriority.LOWEST)).isTrue();
    }
    assertThat(AdaptPorts.isInstalled(MenuPrompts.class)).isFalse();
  }
}
