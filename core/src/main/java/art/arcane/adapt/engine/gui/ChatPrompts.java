package art.arcane.adapt.engine.gui;

import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.ConfigMessages;
import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.pack.surface.PromptValues;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChatEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.util.common.inventorygui.GuiCloseSuppression;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * Prompts answered in chat, the last resort where the server shows no dialogs. The open menu is put away without its
 * close handler while the player types; a prompt left unanswered for {@link #TIMEOUT_TICKS} cancels.
 */
public final class ChatPrompts implements MenuPrompts {
  public static final long TIMEOUT_TICKS = 1200L;

  private final Supplier<AdaptScheduler> scheduler;
  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

  public ChatPrompts(Supplier<AdaptScheduler> scheduler) {
    this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
  }

  @Override
  public boolean available(PlayerRef viewer) {
    return viewer != null && viewer.isOnline();
  }

  @Override
  public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
    begin(viewer, title, List.of(), (String typed) -> {
      answer.accept(PromptValues.clip(typed, maxLength));
      return true;
    }, cancelled);
  }

  @Override
  public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                     DoubleConsumer answer, Runnable cancelled) {
    begin(viewer, title, List.of(), (String typed) -> {
      Double value = PromptValues.number(typed, min, max);
      if (value == null) {
        return false;
      }
      answer.accept(value);
      return true;
    }, cancelled);
  }

  @Override
  public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer,
                     Runnable cancelled) {
    begin(viewer, title, options, (String typed) -> {
      int index = PromptValues.choice(typed, options);
      if (index < 0) {
        return false;
      }
      answer.accept(index);
      return true;
    }, cancelled);
  }

  private void begin(PlayerRef viewer, String title, List<String> options, Predicate<String> accept, Runnable cancelled) {
    Pending waiting = new Pending(accept, cancelled);
    pending.put(viewer.uuid(), waiting);
    GuiCloseSuppression.suppress(viewer);
    viewer.closeInventory();
    viewer.sendMessage(AdaptLanguage.text(ConfigMessages.ENTER_VALUE, untrusted("label", title)));
    for (int index = 0; index < options.size(); index++) {
      viewer.sendMessage(TextFormat.GRAY + Integer.toString(index + 1) + ". " + TextFormat.WHITE + options.get(index));
    }
    viewer.sendMessage(AdaptLanguage.text(ConfigMessages.TYPE_CANCEL));
    scheduler.get().runEntity(viewer, () -> expire(viewer, waiting), TIMEOUT_TICKS, () -> pending.remove(viewer.uuid(), waiting));
  }

  /** Chat typed while a prompt waits answers it and never reaches other players. */
  @Handle(priority = EventPriority.LOWEST)
  public void onChat(PlayerChatEvent event) {
    PlayerRef viewer = event.player();
    Pending waiting = pending.get(viewer.uuid());
    if (waiting == null) {
      return;
    }
    event.setCancelled(true);
    String typed = event.message();
    if (!scheduler.get().runEntity(viewer, () -> answer(viewer, waiting, typed))) {
      pending.remove(viewer.uuid(), waiting);
    }
  }

  @Handle
  public void onQuit(PlayerQuitEvent event) {
    pending.remove(event.player().uuid());
  }

  private void answer(PlayerRef viewer, Pending waiting, String typed) {
    if (pending.get(viewer.uuid()) != waiting || !viewer.isOnline()) {
      return;
    }
    if (PromptValues.cancels(typed)) {
      pending.remove(viewer.uuid(), waiting);
      waiting.cancelled().run();
      return;
    }
    pending.remove(viewer.uuid(), waiting);
    if (!waiting.accept().test(typed)) {
      pending.putIfAbsent(viewer.uuid(), waiting);
      viewer.sendMessage(AdaptLanguage.text(ConfigMessages.TRY_AGAIN_OR_CANCEL));
    }
  }

  private void expire(PlayerRef viewer, Pending waiting) {
    if (pending.remove(viewer.uuid(), waiting) && viewer.isOnline()) {
      viewer.sendMessage(TextFormat.RED + AdaptLanguage.text(ConfigMessages.INPUT_TIMED_OUT));
      waiting.cancelled().run();
    }
  }

  private record Pending(Predicate<String> accept, Runnable cancelled) {
  }
}
