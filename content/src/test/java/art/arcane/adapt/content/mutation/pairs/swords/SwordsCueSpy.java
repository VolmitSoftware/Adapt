package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/**
 * Records every Swords cue sent while open. One-shot cues still go out as they would without it; attached cues get a
 * live attachment that records its updates and its end, as on a server whose clients play cues.
 */
public final class SwordsCueSpy implements AutoCloseable {
  public record Sent(String name, FxArgs args, @Nullable Loc at, @Nullable EntityRef entity, @Nullable Attach attach,
                     @Nullable Consumer<FxEmitter> fallback) {
    /** The particle types the plain fallback emits, in order; empty for an attachment. */
    public List<Id> fallbackParticles() {
      List<Id> types = new ArrayList<>();
      if (fallback == null) {
        return types;
      }
      FxEmitter emitter = mock(FxEmitter.class, (InvocationOnMock call) -> {
        for (Object argument : call.getArguments()) {
          if (argument instanceof ParticleSpec spec) {
            types.add(spec.type());
          }
        }
        return call.getMethod().getReturnType() == FxEmitter.class ? call.getMock() : RETURNS_DEFAULTS.answer(call);
      });
      fallback.accept(emitter);
      return types;
    }
  }

  /** An attachment that stays active until ended and keeps every update. */
  public static final class Attach implements FxAttach {
    private final List<FxArgs> updates = new ArrayList<>();
    private int ends;

    @Override
    public synchronized void update(FxArgs args) {
      updates.add(args);
    }

    @Override
    public synchronized void end() {
      ends++;
    }

    @Override
    public synchronized boolean active() {
      return ends == 0;
    }

    public synchronized List<FxArgs> updates() {
      return List.copyOf(updates);
    }

    public synchronized boolean ended() {
      return ends > 0;
    }
  }

  private final MockedStatic<Fx> fx;
  private final List<Sent> sent = new ArrayList<>();

  public SwordsCueSpy() {
    fx = mockStatic(Fx.class, CALLS_REAL_METHODS);
    fx.when(() -> Fx.cue(any(ContentComponent.class), any(Loc.class), any(FxCue.class), any(FxPriority.class),
        any(FxKind.class), any(), any(Consumer.class))).thenAnswer(call -> {
          record(call.getArgument(2), call.getArgument(1), null, null, call.getArgument(6));
          return call.callRealMethod();
        });
    fx.when(() -> Fx.cue(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class), any(FxPriority.class),
        any(FxKind.class), any(), any(Consumer.class))).thenAnswer(call -> {
          record(call.getArgument(2), null, call.getArgument(1), null, call.getArgument(6));
          return call.callRealMethod();
        });
    fx.when(() -> Fx.attach(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class), any(FxKind.class),
        any())).thenAnswer(call -> {
          Attach attach = new Attach();
          record(call.getArgument(2), null, call.getArgument(1), attach, null);
          return attach;
        });
    fx.when(() -> Fx.attachOwn(any(ContentComponent.class), any(PlayerRef.class), any(FxCue.class), any(FxKind.class)))
        .thenAnswer(call -> {
          Attach attach = new Attach();
          record(call.getArgument(2), null, call.getArgument(1), attach, null);
          return attach;
        });
  }

  private synchronized void record(FxCue cue, @Nullable Loc at, @Nullable EntityRef entity, @Nullable Attach attach,
                                   @Nullable Consumer<FxEmitter> fallback) {
    String path = cue.id().path();
    sent.add(new Sent(path.startsWith("swords/") ? path.substring("swords/".length()) : path, cue.args(), at, entity,
        attach, fallback));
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

  @Override
  public void close() {
    fx.close();
  }
}
