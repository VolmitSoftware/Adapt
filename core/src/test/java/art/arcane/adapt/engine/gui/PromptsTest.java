package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerChatEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PromptsTest extends AdaptTestBase {
  private PlayerRef viewer;
  private final List<Runnable> delayed = new ArrayList<>();
  private final List<String> answers = new ArrayList<>();
  private int cancels;
  private ChatPrompts chat;

  @BeforeEach
  void setUp() {
    viewer = mock(PlayerRef.class, Answers.RETURNS_DEFAULTS);
    lenient().when(viewer.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(viewer.isOnline()).thenReturn(true);
    AdaptScheduler scheduler = mock(AdaptScheduler.class, Answers.CALLS_REAL_METHODS);
    lenient().doAnswer(invocation -> {
      Runnable task = invocation.getArgument(1);
      if (invocation.<Long>getArgument(2) > 0L) {
        delayed.add(task);
      } else {
        task.run();
      }
      return true;
    }).when(scheduler).runEntity(any(EntityRef.class), any(Runnable.class), anyLong(), any());
    chat = new ChatPrompts(() -> scheduler);
  }

  @Test
  void nativeViewersNeverGetChatOrDialogsAndSeeTheirMenuAgain() {
    Dialogs dialogs = new Dialogs(true);
    Prompts prompts = new Prompts((PlayerRef player) -> true, () -> dialogs, chat);

    prompts.text(viewer, "Name", "", 16, answers::add, () -> cancels++);

    assertThat(cancels).isEqualTo(1);
    assertThat(dialogs.shown).isZero();
    verify(viewer, never()).sendMessage(anyString());
    verify(viewer, never()).closeInventory();
  }

  @Test
  void dialogsAnswerWhenTheServerHasThem() {
    Dialogs dialogs = new Dialogs(true);
    Prompts prompts = new Prompts((PlayerRef player) -> false, () -> dialogs, chat);

    prompts.text(viewer, "Name", "old", 16, answers::add, () -> cancels++);
    dialogs.typed.accept("Home");

    assertThat(answers).containsExactly("Home");
    assertThat(dialogs.current).isEqualTo("old");
    verify(viewer, never()).sendMessage(anyString());
    verify(viewer, never()).closeInventory();
  }

  @Test
  void dialogCancelRunsTheCancelOnly() {
    Dialogs dialogs = new Dialogs(true);
    Prompts prompts = new Prompts((PlayerRef player) -> false, () -> dialogs, chat);

    prompts.text(viewer, "Name", "", 16, answers::add, () -> cancels++);
    dialogs.cancel.run();

    assertThat(answers).isEmpty();
    assertThat(cancels).isEqualTo(1);
  }

  @Test
  void chatIsTheLastResortAndPutsTheMenuAway() {
    Prompts prompts = new Prompts((PlayerRef player) -> false, () -> null, chat);

    prompts.text(viewer, "Name", "", 4, answers::add, () -> cancels++);
    PlayerChatEvent typed = new PlayerChatEvent(viewer, "Harbour", true);
    chat.onChat(typed);

    assertThat(typed.isCancelled()).isTrue();
    assertThat(answers).containsExactly("Harb");
    verify(viewer).closeInventory();
    verify(viewer, org.mockito.Mockito.atLeastOnce()).sendMessage(anyString());
  }

  @Test
  void unavailableDialogsFallBackToChat() {
    Dialogs dialogs = new Dialogs(false);
    Prompts prompts = new Prompts((PlayerRef player) -> false, () -> dialogs, chat);

    prompts.text(viewer, "Name", "", 16, answers::add, () -> cancels++);
    chat.onChat(new PlayerChatEvent(viewer, "Camp", true));

    assertThat(dialogs.shown).isZero();
    assertThat(answers).containsExactly("Camp");
  }

  @Test
  void chatCancelAndTimeoutBothCancelOnce() {
    Prompts prompts = new Prompts((PlayerRef player) -> false, () -> null, chat);

    prompts.text(viewer, "Name", "", 16, answers::add, () -> cancels++);
    chat.onChat(new PlayerChatEvent(viewer, "cancel", true));
    delayed.forEach(Runnable::run);
    assertThat(cancels).isEqualTo(1);

    delayed.clear();
    prompts.text(viewer, "Name", "", 16, answers::add, () -> cancels++);
    delayed.forEach(Runnable::run);
    PlayerChatEvent late = new PlayerChatEvent(viewer, "too late", true);
    chat.onChat(late);
    assertThat(cancels).isEqualTo(2);
    assertThat(late.isCancelled()).isFalse();
    assertThat(answers).isEmpty();
  }

  @Test
  void chatNumbersRetryUntilTheyParse() {
    Prompts prompts = new Prompts((PlayerRef player) -> false, () -> null, chat);
    List<Double> numbers = new ArrayList<>();

    prompts.number(viewer, "Radius", 4, 1D, 10D, 1D, numbers::add, () -> cancels++);
    chat.onChat(new PlayerChatEvent(viewer, "lots", true));
    chat.onChat(new PlayerChatEvent(viewer, "40", true));

    assertThat(numbers).containsExactly(10D);
    assertThat(cancels).isZero();
  }

  @Test
  void otherPlayersChatPassesThrough() {
    Prompts prompts = new Prompts((PlayerRef player) -> false, () -> null, chat);
    PlayerRef other = mock(PlayerRef.class);
    lenient().when(other.uuid()).thenReturn(UUID.randomUUID());

    prompts.text(viewer, "Name", "", 16, answers::add, () -> cancels++);
    PlayerChatEvent said = new PlayerChatEvent(other, "hello", true);
    chat.onChat(said);

    assertThat(said.isCancelled()).isFalse();
    assertThat(answers).isEmpty();
  }

  @Test
  void withoutAnInstalledRoutineEveryPromptCancels() {
    MenuPrompts.current().text(viewer, "Name", "", 16, answers::add, () -> cancels++);

    assertThat(cancels).isEqualTo(1);
    verify(viewer, never()).sendMessage(anyString());
  }

  private static final class Dialogs implements MenuPrompts {
    private final boolean available;
    private int shown;
    private String current;
    private Consumer<String> typed;
    private Runnable cancel;

    private Dialogs(boolean available) {
      this.available = available;
    }

    @Override
    public boolean available(PlayerRef viewer) {
      return available;
    }

    @Override
    public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
      shown++;
      this.current = current;
      typed = answer;
      cancel = cancelled;
    }

    @Override
    public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                       DoubleConsumer answer, Runnable cancelled) {
      shown++;
    }

    @Override
    public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer,
                       Runnable cancelled) {
      shown++;
    }
  }
}
