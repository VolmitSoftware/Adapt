package art.arcane.adapt.command;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code /adapt masterwork preview} runs as its hidden node; every other masterwork command keeps its words. */
class MasterworkPreviewRouteTest {
  @Test
  void masterworkPreviewRoutesToTheHiddenNodeWithItsArguments() {
    assertThat(AdaptCommands.previewRoute(new String[]{"masterwork", "Preview", "tragoul", "player=Smith"}))
        .containsExactly(AdaptCommands.MASTERWORK_PREVIEW, "tragoul", "player=Smith");
  }

  @Test
  void aPlainMasterworkKeepsItsWords() {
    String[] args = {"masterwork", "tragoul"};

    assertThat(AdaptCommands.previewRoute(args)).isSameAs(args);
    assertThat(AdaptCommands.previewRoute(new String[]{"preview"})).containsExactly("preview");
  }
}
