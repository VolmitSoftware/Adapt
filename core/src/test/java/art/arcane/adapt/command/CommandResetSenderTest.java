package art.arcane.adapt.command;

import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** A reset is confirmed only by the sender that saw the warning, including when neither sender is a player. */
class CommandResetSenderTest {
  private static final String WARNING = "This will permanently delete ALL Adapt data for";

  @TempDir
  Path data;

  private TestAdapt adapt;
  private KnownPlayer bob;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer target = platform.player("Bob", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    adapt.join(target);
    bob = KnownPlayer.of(target);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void twoDifferentNonPlayerSendersEachSeeTheWarning() {
    CommandReset reset = new CommandReset();
    Server console = new Server("CONSOLE");
    Server rcon = new Server("Rcon");

    reset.confirm(console, bob);
    reset.confirm(rcon, bob);

    assertThat(console.messages).anySatisfy(line -> assertThat(line).contains(WARNING));
    assertThat(rcon.messages).anySatisfy(line -> assertThat(line).contains(WARNING));
  }

  @Test
  void theSameNonPlayerSenderConfirmsWithoutASecondWarning() {
    CommandReset reset = new CommandReset();
    Server console = new Server("CONSOLE");

    reset.confirm(console, bob);
    int afterWarning = console.messages.size();
    reset.confirm(console, bob);

    assertThat(console.messages.subList(afterWarning, console.messages.size()))
        .noneSatisfy(line -> assertThat(line).contains(WARNING));
  }

  private static final class Server implements CommandSource {
    private final String name;
    private final List<String> messages = new ArrayList<>();

    private Server(String name) {
      this.name = name;
    }

    @Override
    public String name() {
      return name;
    }

    @Override
    public Optional<PlayerRef> player() {
      return Optional.empty();
    }

    @Override
    public boolean hasPermission(String node) {
      return true;
    }

    @Override
    public boolean isOp() {
      return true;
    }

    @Override
    public void sendSection(String sectionText) {
      messages.add(sectionText);
    }

    @Override
    public void sendLiteral(String plainText) {
      messages.add(plainText);
    }

    @Override
    public void sendMarkup(String markup) {
      messages.add(markup);
    }
  }
}
