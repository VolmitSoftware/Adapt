package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeItemTags;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.golem.node.NodeTagLookup;
import art.arcane.adapt.engine.gui.Prompts;
import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class NodeTagPromptTest extends AdaptTestBase {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
  private static final NodeKey KEY = new NodeKey(UUID.fromString("00000000-0000-0000-0000-0000000000c1"), 3, 64, 3, BlockFace.UP);
  private static final NodeTagLookup TAGS = new NodeTagLookup() {
    @Override
    public boolean exists(String tag) {
      return Set.of("#minecraft:logs").contains(tag);
    }

    @Override
    public boolean tagged(String tag, Id material) {
      return false;
    }
  };

  private final Dialogs dialogs = new Dialogs();
  private final AtomicReference<UnaryOperator<NodeRecord>> applied = new AtomicReference<>();
  private MockedStatic<NodeGui> gui;
  private MockedStatic<GolemGuiSupport> messages;
  private PlayerRef player;
  private int level = 5;
  private final NodeAreaSelector areas = new NodeAreaSelector();
  private NodeTagPrompt prompt;

  @BeforeEach
  void setUp() {
    player = mock(PlayerRef.class);
    lenient().when(player.uuid()).thenReturn(OWNER);
    lenient().when(player.isOnline()).thenReturn(true);
    gui = mockStatic(NodeGui.class);
    gui.when(() -> NodeGui.level(player)).thenAnswer(invocation -> level);
    gui.when(() -> NodeGui.filterSlots(anyInt())).thenReturn(3);
    gui.when(() -> NodeGui.openAfter(eq(player), eq(KEY), any(NodeTagPrompt.class), any(NodeAreaSelector.class), any())).thenAnswer(invocation -> {
      applied.set(invocation.getArgument(4));
      return null;
    });
    messages = mockStatic(GolemGuiSupport.class);
    prompt = new NodeTagPrompt(TAGS, areas);
    AdaptPorts.install(MenuPrompts.class, new Prompts((PlayerRef viewer) -> false, () -> dialogs, null));
  }

  @AfterEach
  void tearDown() {
    AdaptPorts.uninstall(MenuPrompts.class);
    messages.close();
    gui.close();
  }

  @Test
  void aValidTagFromThePromptIsAddedToTheFilter() {
    prompt.begin(player, KEY);
    dialogs.answer(" #Logs ");

    verify(player, never()).closeInventory();
    assertThat(applied.get()).isNotNull();
    NodeRecord record = applied.get().apply(NodeRecord.builder(OWNER, NodeType.COLLECTION, BlockFace.UP).build());
    assertThat(record.filterTags()).containsExactly("#minecraft:logs");
  }

  @Test
  void anUnknownTagAsksAgain() {
    prompt.begin(player, KEY);

    dialogs.answer("#not_a_tag");
    assertThat(dialogs.shown).isEqualTo(2);
    dialogs.answer("logs");

    assertThat(applied.get()).isNotNull();
    messages.verify(() -> GolemGuiSupport.message(eq(player), contains("#not_a_tag is not an item tag")));
  }

  @Test
  void cancelReopensTheMenuWithoutChanges() {
    prompt.begin(player, KEY);

    dialogs.cancel();

    gui.verify(() -> NodeGui.open(player, KEY, prompt, areas));
    assertThat(applied.get()).isNull();
  }

  @Test
  void aPlayerBelowLevelFiveOnlyGetsTheMenuBack() {
    level = 4;
    prompt.begin(player, KEY);

    dialogs.answer("#logs");

    gui.verify(() -> NodeGui.open(player, KEY, prompt, areas));
    assertThat(applied.get()).isNull();
  }

  @Test
  void aNativeClientGetsItsMenuBackWithoutAPromptOrChat() {
    AdaptPorts.install(MenuPrompts.class, new Prompts((PlayerRef viewer) -> true, () -> dialogs, null));

    prompt.begin(player, KEY);

    assertThat(dialogs.shown).isZero();
    gui.verify(() -> NodeGui.open(player, KEY, prompt, areas));
    messages.verify(() -> GolemGuiSupport.message(eq(player), anyString()), never());
    verify(player, never()).sendMessage(anyString());
  }

  @Test
  void unknownTagsTypedIntoThePromptAreNeverCached() {
    NodeItemTags.shared().clear();
    Id unknown = Id.minecraft("not_a_tag");
    RegistryLookup registries = mock(RegistryLookup.class);
    lenient().when(AdaptCore.platform().host().registries()).thenReturn(registries);
    try {
      NodeTagPrompt shared = new NodeTagPrompt(NodeItemTags.shared(), areas);
      shared.begin(player, KEY);

      dialogs.answer("#not_a_tag");
      dialogs.answer("#not_a_tag");

      verify(registries, times(2)).tagValues(RegistryKind.ITEM, unknown);
      assertThat(applied.get()).isNull();
    } finally {
      NodeItemTags.shared().clear();
    }
  }

  @Test
  void aTagTypedIntoTheMenuIsAddedWithoutAChatPrompt() {
    prompt.input(KEY).input(new MenuClick(player, null, 12, ClickKind.OTHER), " #Logs ");

    assertThat(applied.get()).isNotNull();
    NodeRecord record = applied.get().apply(NodeRecord.builder(OWNER, NodeType.COLLECTION, BlockFace.UP).build());
    assertThat(record.filterTags()).containsExactly("#minecraft:logs");
    verify(player, never()).closeInventory();
    messages.verify(() -> GolemGuiSupport.message(eq(player), anyString()), never());
  }

  @Test
  void anUnknownTagTypedIntoTheMenuIsRefusedAndTheMenuStaysOpen() {
    prompt.input(KEY).input(new MenuClick(player, null, 12, ClickKind.OTHER), "#not_a_tag");

    assertThat(applied.get()).isNull();
    gui.verify(() -> NodeGui.open(any(PlayerRef.class), any(NodeKey.class), any(NodeTagPrompt.class), any(NodeAreaSelector.class)), never());
    verify(player, never()).closeInventory();
    messages.verify(() -> GolemGuiSupport.message(eq(player), contains("#not_a_tag is not an item tag")));
    messages.verify(() -> GolemGuiSupport.message(eq(player), anyString()), times(1));
  }

  @Test
  void aTagTypedIntoTheMenuBelowLevelFiveOnlyRedrawsTheMenu() {
    level = 4;

    prompt.input(KEY).input(new MenuClick(player, null, 12, ClickKind.OTHER), "#logs");

    gui.verify(() -> NodeGui.open(player, KEY, prompt, areas));
    assertThat(applied.get()).isNull();
  }

  /** Dialog prompts that hold the last question until the test answers it. */
  private static final class Dialogs implements MenuPrompts {
    private int shown;
    private Consumer<String> answer;
    private Runnable cancelled;

    @Override
    public boolean available(PlayerRef viewer) {
      return true;
    }

    @Override
    public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
      shown++;
      this.answer = answer;
      this.cancelled = cancelled;
    }

    @Override
    public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                       DoubleConsumer answer, Runnable cancelled) {
      throw new AssertionError("no number prompts");
    }

    @Override
    public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer,
                       Runnable cancelled) {
      throw new AssertionError("no choice prompts");
    }

    void answer(String typed) {
      answer.accept(typed);
    }

    void cancel() {
      cancelled.run();
    }
  }
}
