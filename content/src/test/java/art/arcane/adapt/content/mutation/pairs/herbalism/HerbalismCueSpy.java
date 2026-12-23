package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Records every Herbalism cue sent while open; the cues still go out as they would without it. */
public final class HerbalismCueSpy implements AutoCloseable {
  /** {@code ownOnly} marks a cue that goes to the followed player's own client alone. */
  public record Sent(String name, FxArgs args, @Nullable Loc at, @Nullable EntityRef entity, boolean attached,
                     boolean ownOnly) {
  }

  private final MockedStatic<Fx> fx;
  private final List<Sent> sent = new ArrayList<>();
  private volatile @Nullable FxAttach attachReply;

  public HerbalismCueSpy() {
    fx = mockStatic(Fx.class, CALLS_REAL_METHODS);
    fx.when(() -> Fx.cue(any(ContentComponent.class), any(Loc.class), any(FxCue.class), any(FxPriority.class),
        any(FxKind.class), any(), any(Consumer.class))).thenAnswer(call -> {
          record(call.getArgument(2), call.getArgument(1), null, false, false);
          return call.callRealMethod();
        });
    fx.when(() -> Fx.cue(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class), any(FxPriority.class),
        any(FxKind.class), any(), any(Consumer.class))).thenAnswer(call -> {
          record(call.getArgument(2), null, call.getArgument(1), false, false);
          return call.callRealMethod();
        });
    fx.when(() -> Fx.attach(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class), any(FxKind.class),
        any())).thenAnswer(call -> {
          record(call.getArgument(2), null, call.getArgument(1), true, false);
          FxAttach reply = attachReply;
          return reply == null ? call.callRealMethod() : reply;
        });
    fx.when(() -> Fx.attachForClients(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class),
        any(FxKind.class), any())).thenAnswer(call -> {
          record(call.getArgument(2), null, call.getArgument(1), true, false);
          FxAttach reply = attachReply;
          return reply == null ? call.callRealMethod() : reply;
        });
    fx.when(() -> Fx.attachOwn(any(ContentComponent.class), any(PlayerRef.class), any(FxCue.class), any(FxKind.class)))
        .thenAnswer(call -> {
          record(call.getArgument(2), null, call.getArgument(1), true, true);
          FxAttach reply = attachReply;
          return reply == null ? call.callRealMethod() : reply;
        });
  }

  private synchronized void record(FxCue cue, @Nullable Loc at, @Nullable EntityRef entity, boolean attached,
                                   boolean ownOnly) {
    String path = cue.id().path();
    sent.add(new Sent(path.startsWith("herbalism/") ? path.substring("herbalism/".length()) : path, cue.args(), at,
        entity, attached, ownOnly));
  }

  /** Answers every attach with {@code reply}, as a client that plays it would. */
  public void attachWith(FxAttach reply) {
    attachReply = reply;
  }

  public synchronized List<Sent> all() {
    return List.copyOf(sent);
  }

  public synchronized List<Sent> named(String name) {
    List<Sent> out = new ArrayList<>();
    for (Sent s : sent) {
      if (s.name().equals(name)) {
        out.add(s);
      }
    }
    return out;
  }

  public synchronized boolean sent(String name) {
    return !named(name).isEmpty();
  }

  @Override
  public void close() {
    fx.close();
  }
}
