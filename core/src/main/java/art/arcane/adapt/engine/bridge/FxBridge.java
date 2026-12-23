package art.arcane.adapt.engine.bridge;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.internal.FxRuntime;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.api.viewer.Concealment;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.ServerTier;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.fx.Fx;
import art.arcane.adapt.engine.fx.FxEvents;
import art.arcane.adapt.engine.fx.FxModes;
import art.arcane.adapt.engine.fx.FxTimeline;
import art.arcane.adapt.engine.fx.WorldEmitter;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * {@link FxRuntime} over the engine's {@link Fx} and {@link FxTimeline}. Emitters carry their owner's skills so a
 * capable client draws shapes in the skill's palette; cues go whole to every viewer whose client plays them. Every
 * call runs through {@link Presentation}, so an effect that fails is logged and skipped and its caller carries on.
 */
public final class FxBridge implements FxRuntime {
  private static final String MUTATED = "mutated/";
  private static final AtomicInteger HANDLES = new AtomicInteger();

  @Override
  public FxEmitter now(ContentComponent owner, Loc location, FxPriority priority, FxKind kind, PlayerRef cause) {
    return Presentation.get(named(owner), () -> WorldEmitter.owned(Fx.now(owner, location, priority, kind, cause),
        skill(owner), partner(owner)), WorldEmitter.NO_OP);
  }

  @Override
  public FxEmitter now(ContentComponent owner, EntityRef entity, FxPriority priority, FxKind kind, PlayerRef cause) {
    return Presentation.get(named(owner), () -> WorldEmitter.owned(Fx.now(owner, entity, priority, kind, cause),
        skill(owner), partner(owner)), WorldEmitter.NO_OP);
  }

  @Override
  public art.arcane.adapt.api.fx.FxTimeline at(ContentComponent owner, Loc location, FxKind kind, PlayerRef cause) {
    return Presentation.get(named(owner), () -> FxTimeline.at(owner, location, kind, cause), FxTimeline.dead());
  }

  @Override
  public art.arcane.adapt.api.fx.FxTimeline follow(ContentComponent owner, EntityRef entity, FxKind kind, PlayerRef cause) {
    return Presentation.get(named(owner), () -> FxTimeline.follow(owner, entity, kind, cause), FxTimeline.dead());
  }

  @Override
  public void cue(ContentComponent owner, Loc location, FxCue cue, FxPriority priority, FxKind kind, PlayerRef cause,
                  Consumer<FxEmitter> fallback) {
    Presentation.run(named(cue), () -> sendCue(owner, location, cue, priority, kind, cause, fallback));
  }

  @Override
  public void cue(ContentComponent owner, EntityRef entity, FxCue cue, FxPriority priority, FxKind kind,
                  PlayerRef cause, Consumer<FxEmitter> fallback) {
    Presentation.run(named(cue), () -> sendCue(owner, entity, cue, priority, kind, cause, fallback));
  }

  private static void sendCue(ContentComponent owner, Loc location, FxCue cue, FxPriority priority, FxKind kind,
                              PlayerRef cause, Consumer<FxEmitter> fallback) {
    FxArgs args = cue.args();
    if (owner != null && FxEvents.listening()) {
      AdaptEffectEvent event = FxEvents.post(AdaptEffectEvent.cue(owner, location, null, cue, priority, kind, cause));
      if (event.isCancelled()) {
        return;
      }
      args = event.args();
    }
    if (FxModes.degraded(kind)) {
      degrade(owner, location, args, priority, kind, cause, fallback);
      return;
    }
    FxEmitter emitter = WorldEmitter.unscoped(() -> open(owner, location, priority, kind, cause));
    if (location == null) {
      fallback.accept(emitter);
      return;
    }
    FxFrame.Cue frame = new FxFrame.Cue(cue.id(), skill(owner), new Vec3(location.x(), location.y(), location.z()),
        FxFrame.NO_ENTITY, aimed(args, cause));
    play(emitter, frame, priority, fallback, (PlayerRef viewer) -> false);
  }

  private static void sendCue(ContentComponent owner, EntityRef entity, FxCue cue, FxPriority priority, FxKind kind,
                              PlayerRef cause, Consumer<FxEmitter> fallback) {
    FxArgs args = cue.args();
    if (owner != null && entity != null && FxEvents.listening()) {
      AdaptEffectEvent event = FxEvents.post(AdaptEffectEvent.cue(owner, null, entity, cue, priority, kind, cause));
      if (event.isCancelled()) {
        return;
      }
      args = event.args();
    }
    Loc location = entity == null || entity.world() == null ? null : entity.location();
    if (FxModes.degraded(kind)) {
      degrade(owner, location, args, priority, kind, cause, fallback);
      return;
    }
    FxEmitter emitter = WorldEmitter.unscoped(() -> open(owner, location, priority, kind, cause));
    if (location == null) {
      fallback.accept(emitter);
      return;
    }
    FxFrame.Cue frame = new FxFrame.Cue(cue.id(), skill(owner), new Vec3(location.x(), location.y(), location.z()),
        entity.entityId(), args);
    play(emitter, frame, priority, fallback, hidden(entity));
  }

  /** A position has no look of its own, so the cue carries the look of {@code cause} for a client that needs one. */
  private static FxArgs aimed(FxArgs args, PlayerRef cause) {
    Loc from = cause == null ? null : cause.location();
    if (from == null || args.names().size() >= FxArgs.MAX_ENTRIES) {
      return args;
    }
    return FxArgs.builder(args).vector(FxFrame.CAUSE_LOOK, from.direction()).build();
  }

  /** The viewers a cue on {@code entity} must not reach: everyone but the entity while it is concealed. */
  private static Predicate<PlayerRef> hidden(EntityRef entity) {
    if (!Concealment.concealed(entity)) {
      return (PlayerRef viewer) -> false;
    }
    UUID self = entity.uuid();
    return (PlayerRef viewer) -> !viewer.uuid().equals(self);
  }

  /**
   * Live on a modded server, and on a plugin server while every client that would see it plays cues; elsewhere some
   * viewer could not, so the caller keeps its own timeline. Posted on every server, so a cancelled attachment stops that
   * timeline too.
   */
  @Override
  public FxAttach attach(ContentComponent owner, EntityRef entity, FxCue cue, FxKind kind, PlayerRef cause) {
    return Presentation.get(named(cue), () -> attach(owner, entity, cue, kind, cause, Audience.ALL), FxAttach.NONE);
  }

  @Override
  public FxAttach attachOwn(ContentComponent owner, PlayerRef player, FxCue cue, FxKind kind) {
    return Presentation.get(named(cue), () -> attach(owner, player, cue, kind, player, Audience.SELF), FxAttach.NONE);
  }

  private enum Audience { ALL, SELF, COMPATIBLE }

  @Override
  public FxAttach attachForClients(ContentComponent owner, EntityRef entity, FxCue cue, FxKind kind, PlayerRef cause) {
    return Presentation.get(named(cue), () -> attach(owner, entity, cue, kind, cause, Audience.COMPATIBLE), FxAttach.NONE);
  }

  private FxAttach attach(ContentComponent owner, EntityRef entity, FxCue cue, FxKind kind, PlayerRef cause,
                          Audience audience) {
    if (owner == null || entity == null || cue == null) {
      return FxAttach.NONE;
    }
    FxArgs args = cue.args();
    if (FxEvents.listening()) {
      AdaptEffectEvent event = FxEvents.post(AdaptEffectEvent.attach(owner, entity, cue, kind, cause));
      if (event.isCancelled()) {
        return new Cancelled(entity);
      }
      args = event.args();
    }
    if (FxModes.degraded(kind) || !sendable(cue.id())
        || !(particlesAllowed(owner, kind, cause) || soundsAllowed(owner, kind, cause))) {
      return FxAttach.NONE;
    }
    WorldRef world = entity.world();
    if (world == null) {
      return FxAttach.NONE;
    }
    boolean modded = ClientUiService.tier() == ServerTier.MODDED;
    List<UUID> viewers = new ArrayList<>();
    Predicate<PlayerRef> hidden = hidden(entity);
    for (PlayerRef player : audience == Audience.SELF ? List.of(cause) : world.players()) {
      if (hidden.test(player)) {
        continue;
      }
      if (FidelityChannels.has(player.uuid(), FidelityProtocol.FX_CUES)) {
        viewers.add(player.uuid());
      } else if (!modded && audience != Audience.COMPATIBLE) {
        return FxAttach.NONE;
      }
    }
    if (viewers.isEmpty() && (!modded || audience == Audience.COMPATIBLE)) {
      return FxAttach.NONE;
    }
    int handle = HANDLES.incrementAndGet();
    FxFrame.CueAttach frame = new FxFrame.CueAttach(handle, cue.id(), skill(owner), entity.entityId(), args);
    for (UUID viewer : viewers) {
      FidelityChannels.send(viewer, frame, FxPriority.GAMEPLAY);
    }
    return new Attached(handle, cue.id(), entity, List.copyOf(viewers));
  }

  /** False outside FULL for aesthetic effects too: particles sent straight to the platform cannot follow the mode. */
  @Override
  public boolean particlesAllowed(ContentComponent owner, FxKind kind, PlayerRef cause) {
    return Presentation.get(named(owner),
        () -> owner != null && !FxModes.degraded(kind) && Fx.particlesAllowed(owner, kind, cause), false);
  }

  @Override
  public boolean soundsAllowed(ContentComponent owner, FxKind kind, PlayerRef cause) {
    return Presentation.get(named(owner), () -> owner != null && Fx.soundsAllowed(owner, kind, cause), false);
  }

  @Override
  public void sound(ContentComponent owner, PlayerRef viewer, Loc location, Id sound,
                    float volume, float pitch, FxKind kind) {
    Presentation.run(String.valueOf(sound), () -> Fx.sound(owner, viewer, location, sound, volume, pitch, kind));
  }

  @Override
  public boolean displaysAllowed(FxKind kind) {
    return Presentation.get("display mode", () -> !FxModes.degraded(kind), false);
  }

  @Override
  public void standIn(ContentComponent owner, Loc anchor, FxKind kind, PlayerRef cause) {
    Presentation.run(named(owner), () -> FxModes.standIn(now(owner, anchor, FxPriority.TRANSITION, kind, cause),
        FxModes.defaultRadius()));
  }

  @Override
  public boolean scaleTween(EntityRef entity, float[] scales) {
    return Presentation.get("scale tween", () -> sendTween(entity, scales), false);
  }

  private static boolean sendTween(EntityRef entity, float[] scales) {
    WorldRef world = entity == null ? null : entity.world();
    ClientUiService service = ClientUiService.current();
    if (world == null || scales == null || scales.length == 0 || scales.length > FxFrame.EntityTween.MAX_SCALES) {
      return false;
    }
    List<Float> values = new ArrayList<>(scales.length);
    for (float scale : scales) {
      values.add(scale);
    }
    FxFrame.EntityTween frame = new FxFrame.EntityTween(entity.entityId(), values);
    boolean everyone = true;
    for (PlayerRef player : world.players()) {
      UUID viewer = player.uuid();
      if (service != null && service.speaks(viewer, ClientProtocol.ENTITY_TWEEN_VERSION)
          && FidelityChannels.has(viewer, FidelityProtocol.FX_CUES)) {
        FidelityChannels.send(viewer, frame, FxPriority.GAMEPLAY);
      } else {
        everyone = false;
      }
    }
    return everyone;
  }

  /**
   * A cue under an effects mode that draws no cues: a short stand-in shape at {@code location} on the mode's emitter,
   * then {@code fallback} with aesthetic particles off, so only its sounds and functional parts play.
   */
  private static void degrade(ContentComponent owner, Loc location, FxArgs args, FxPriority priority, FxKind kind,
                              PlayerRef cause, Consumer<FxEmitter> fallback) {
    FxModes.standIn(WorldEmitter.unscoped(() -> open(owner, location, priority, kind, cause)), FxModes.radius(args));
    FxModes.quietly(() -> fallback.accept(WorldEmitter.unscoped(() -> open(owner, location, priority, kind, cause))));
  }

  /** An emitter whose cue already posted its {@link AdaptEffectEvent}. */
  private static FxEmitter open(ContentComponent owner, Loc location, FxPriority priority, FxKind kind, PlayerRef cause) {
    return WorldEmitter.owned(Fx.open(owner, location, priority, kind, cause), skill(owner), partner(owner));
  }

  /**
   * Sends the cue to every viewer of {@code emitter} that can play it and runs {@code fallback} for the rest: on the
   * emitter it is handed and on any emitter or timeline it opens itself. A {@code hidden} viewer gets neither.
   */
  private static void play(FxEmitter emitter, FxFrame.Cue frame, FxPriority priority, Consumer<FxEmitter> fallback,
                           Predicate<PlayerRef> hidden) {
    boolean sendable = sendable(frame.cue());
    Predicate<PlayerRef> plays = (PlayerRef viewer) -> sendable && FidelityChannels.has(viewer.uuid(), FidelityProtocol.FX_CUES);
    Predicate<PlayerRef> skipped = hidden.or(plays);
    FxEmitter rest = WorldEmitter.split(emitter, skipped, (PlayerRef viewer) -> {
      if (!hidden.test(viewer)) {
        FidelityChannels.send(viewer.uuid(), frame, priority);
      }
    });
    WorldEmitter.fallback(skipped, () -> fallback.accept(rest));
  }

  /** False for a cue that needs registered content on a server without it; its fallback plays instead. */
  static boolean sendable(Id cue) {
    CueSource source = DeclarationLog.cue(cue);
    return source == null || !source.needsRegisteredContent() || ClientUiService.tier() == ServerTier.MODDED;
  }

  private static String named(ContentComponent owner) {
    return owner == null ? "without an owner" : String.valueOf(owner.getId());
  }

  private static String named(FxCue cue) {
    return cue == null ? "without a cue" : cue.id().toString();
  }

  /** The skill whose palette colours {@code owner}'s effects: its own, its adaptation's, or a pair's lead. */
  public static Id skill(ContentComponent owner) {
    Id id = owner == null ? null : owner.getId();
    if (mutated(id)) {
      String[] segments = id.path().split("/");
      return segments.length > 1 ? Id.tryParse(id.namespace() + ":" + segments[1]) : null;
    }
    if (owner instanceof Skill<?>) {
      return id;
    }
    if (owner instanceof Adaptation<?> adaptation) {
      return adaptation.getSkillId();
    }
    return null;
  }

  /** The partner skill of a pair ability, or null. */
  public static Id partner(ContentComponent owner) {
    Id id = owner == null ? null : owner.getId();
    if (!mutated(id)) {
      return null;
    }
    String[] segments = id.path().split("/");
    return segments.length > 3 ? Id.tryParse(segments[2] + ":" + segments[3]) : null;
  }

  private static boolean mutated(Id id) {
    return id != null && id.path() != null && id.path().startsWith(MUTATED);
  }

  /** An attachment a listener cancelled: draws nothing and stays active until ended, so no fallback runs. */
  private static final class Cancelled implements FxAttach {
    private final EntityRef entity;
    private volatile boolean ended;

    private Cancelled(EntityRef entity) {
      this.entity = entity;
    }

    @Override
    public void update(FxArgs args) {
    }

    @Override
    public void end() {
      ended = true;
    }

    @Override
    public boolean active() {
      return !ended && entity.isValid();
    }

    @Override
    public boolean cancelled() {
      return true;
    }
  }

  private static final class Attached implements FxAttach {
    private final int handle;
    private final Id cue;
    private final EntityRef entity;
    private final List<UUID> viewers;
    private volatile boolean ended;

    private Attached(int handle, Id cue, EntityRef entity, List<UUID> viewers) {
      this.handle = handle;
      this.cue = cue;
      this.entity = entity;
      this.viewers = viewers;
    }

    @Override
    public void update(FxArgs args) {
      Presentation.run(cue.toString(), () -> {
        if (!active() || args == null) {
          return;
        }
        FxFrame.CueUpdate frame = new FxFrame.CueUpdate(handle, args);
        for (UUID viewer : viewers) {
          FidelityChannels.send(viewer, frame, FxPriority.GAMEPLAY);
        }
      });
    }

    @Override
    public void end() {
      if (ended) {
        return;
      }
      ended = true;
      FxFrame.CueEnd frame = new FxFrame.CueEnd(handle);
      Presentation.run(cue.toString(), () -> {
        for (UUID viewer : viewers) {
          FidelityChannels.send(viewer, frame, FxPriority.GAMEPLAY);
        }
      });
    }

    @Override
    public boolean active() {
      return Presentation.get(cue.toString(), () -> !ended && entity.isValid(), false);
    }
  }
}
