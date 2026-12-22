package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/**
 * Records every Unarmed cue and attachment sent while open. Plain cues still go out as they would without it;
 * attachments answer with a live attachment whose end is recorded, as a client that plays them would.
 */
public final class UnarmedCueSpy implements AutoCloseable {
  public record Sent(String name, FxArgs args, @Nullable Loc at, @Nullable EntityRef entity, boolean attached,
                     AtomicBoolean ended, @Nullable Consumer<?> fallback) {
    public boolean live() {
      return attached && !ended.get();
    }
  }

  private final MockedStatic<Fx> fx;
  private final List<Sent> sent = new ArrayList<>();

  public UnarmedCueSpy() {
    fx = mockStatic(Fx.class, CALLS_REAL_METHODS);
    fx.when(() -> Fx.cue(any(ContentComponent.class), any(Loc.class), any(FxCue.class), any(FxPriority.class),
        any(FxKind.class), any(), any(Consumer.class))).thenAnswer(call -> {
          record(call.getArgument(2), call.getArgument(1), null, false, call.getArgument(6));
          return call.callRealMethod();
        });
    fx.when(() -> Fx.cue(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class), any(FxPriority.class),
        any(FxKind.class), any(), any(Consumer.class))).thenAnswer(call -> {
          record(call.getArgument(2), null, call.getArgument(1), false, call.getArgument(6));
          return call.callRealMethod();
        });
    fx.when(() -> Fx.attach(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class), any(FxKind.class),
        any())).thenAnswer(call -> live(record(call.getArgument(2), null, call.getArgument(1), true, null)));
    fx.when(() -> Fx.attachForClients(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class),
        any(FxKind.class), any())).thenAnswer(call -> live(record(call.getArgument(2), null, call.getArgument(1), true,
        null)));
  }

  private synchronized Sent record(FxCue cue, @Nullable Loc at, @Nullable EntityRef entity, boolean attached,
                                   @Nullable Consumer<?> fallback) {
    String path = cue.id().path();
    Sent one = new Sent(path.startsWith("unarmed/") ? path.substring("unarmed/".length()) : path, cue.args(), at, entity,
        attached, new AtomicBoolean(false), fallback);
    sent.add(one);
    return one;
  }

  private static FxAttach live(Sent one) {
    return new FxAttach() {
      @Override
      public void update(FxArgs args) {
      }

      @Override
      public void end() {
        one.ended().set(true);
      }

      @Override
      public boolean active() {
        return !one.ended().get();
      }
    };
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
