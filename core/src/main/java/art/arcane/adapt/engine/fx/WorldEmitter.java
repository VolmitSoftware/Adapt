package art.arcane.adapt.engine.fx;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityCodec;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.FxHost;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The engine's {@link FxEmitter}: culls to nearby viewers, spends the fx budget and dispatches to the platform. A
 * viewer whose client negotiated shapes gets each shape as one {@link FxFrame.Shape} instead of its particles.
 */
public final class WorldEmitter implements FxEmitter {
  /** Draws nothing. */
  public static final WorldEmitter NO_OP = new WorldEmitter();
  /** The viewers a running cue fallback must not reach, since the cue already plays for them; null outside one. */
  private static final ThreadLocal<Predicate<PlayerRef>> FALLBACK = new ThreadLocal<>();
  private static final double[] CIRCLE_8 = buildCircle(8);
  private static final double[] CIRCLE_12 = buildCircle(12);
  private static final double[] CIRCLE_16 = buildCircle(16);
  private static final double[] CIRCLE_24 = buildCircle(24);
  private static final double[] CIRCLE_32 = buildCircle(32);
  private static final double[] DOME_48 = buildDome(48);
  private static final int HELIX_REVOLUTIONS = 2;
  private static final double TWO_PI = Math.PI * 2.0D;
  private static final float DEFAULT_DUST_SIZE = 1.0F;
  private static final Id DUST = Id.minecraft("dust");
  private static final Id DUST_COLOR_TRANSITION = Id.minecraft("dust_color_transition");
  private static final Id ENTITY_EFFECT = Id.minecraft("entity_effect");
  private static final Id FLASH = Id.minecraft("flash");
  private static final Id TINTED_LEAVES = Id.minecraft("tinted_leaves");
  private static final float SIMPLE_DUST_SIZE = 0.8F;
  private static final int SIMPLE_CAP = 8;

  private final FxHost host;
  private final WorldRef world;
  private final double x;
  private final double y;
  private final double z;
  private final FxPriority priority;
  private final double cullRadius;
  private final boolean particlesOn;
  private final boolean soundsOn;
  private final Rgb color;
  private final FxViewers.Snapshot viewersSnapshot;
  private final int[] viewerIndices;
  private final Predicate<PlayerRef> skipped;
  /** The viewers {@link #skipped} leaves, which is who particles are budgeted for and sent to. */
  private final int[] receivers;
  private final Consumer<Throwable> failureHandler;
  private int emittedParticles;
  /** What the budget granted for the shape being sent, so packets its viewers refuse can be refunded. */
  private long grant;
  private boolean restrictedAudience;
  private boolean forced;
  private boolean simple;
  private boolean functional;
  private PlayerRef cause;
  private Id skill;
  private Id partner;

  private WorldEmitter() {
    this.host = null;
    this.world = null;
    this.x = 0;
    this.y = 0;
    this.z = 0;
    this.priority = FxPriority.AMBIENT;
    this.cullRadius = 0D;
    this.particlesOn = false;
    this.soundsOn = false;
    this.color = Fx.WHITE;
    this.viewersSnapshot = null;
    this.viewerIndices = new int[0];
    this.skipped = null;
    this.receivers = viewerIndices;
    this.failureHandler = null;
  }

  private WorldEmitter(FxHost host, WorldRef world, double x, double y, double z, FxPriority priority, double cullRadius, boolean particlesOn, boolean soundsOn, Rgb color, FxViewers.Snapshot viewersSnapshot, int[] viewerIndices, Predicate<PlayerRef> skipped, Consumer<Throwable> failureHandler) {
    this.host = host;
    this.world = world;
    this.x = x;
    this.y = y;
    this.z = z;
    this.priority = priority;
    this.cullRadius = cullRadius;
    this.particlesOn = particlesOn;
    this.soundsOn = soundsOn;
    this.color = color;
    this.viewersSnapshot = viewersSnapshot;
    this.viewerIndices = viewerIndices;
    this.skipped = skipped;
    this.receivers = skipped == null ? viewerIndices
        : Arrays.stream(viewerIndices).filter((int index) -> !skipped.test(viewersSnapshot.player(index))).toArray();
    this.failureHandler = failureHandler;
  }

  /** This emitter for {@code indices} of its viewers, less those {@code skipped} accepts. */
  private WorldEmitter narrowed(int[] indices, Predicate<PlayerRef> skipped) {
    WorldEmitter narrowed = new WorldEmitter(host, world, x, y, z, priority, cullRadius, particlesOn, soundsOn, color,
        viewersSnapshot, indices, skipped, failureHandler);
    narrowed.emittedParticles = emittedParticles;
    narrowed.restrictedAudience = restrictedAudience;
    narrowed.forced = forced;
    narrowed.simple = simple;
    narrowed.functional = functional;
    narrowed.cause = cause;
    narrowed.skill = skill;
    narrowed.partner = partner;
    return narrowed;
  }

  /** As {@link #narrowed}, keeping its sounds to those viewers too. */
  private WorldEmitter restricted(int[] indices) {
    WorldEmitter restricted = narrowed(indices, skipped);
    restricted.restrictedAudience = true;
    return restricted;
  }

  /**
   * Notes what the effect is for and who made it. In a crowd a functional effect keeps its full share of the budgets,
   * and the player who made an effect hears all of it.
   */
  WorldEmitter caused(FxKind kind, PlayerRef cause) {
    if (this != NO_OP) {
      functional = kind == FxKind.FUNCTIONAL;
      this.cause = cause;
    }
    return this;
  }

  /** Names the skills whose palette a capable client draws {@code emitter}'s shapes with; other emitters pass through. */
  public static FxEmitter owned(FxEmitter emitter, Id skill, Id partner) {
    if (emitter instanceof WorldEmitter world && world != NO_OP) {
      world.skill = skill;
      world.partner = partner;
    }
    return emitter;
  }

  /**
   * Runs {@code play} for each viewer of {@code emitter} that {@code plays} accepts, and returns an emitter that reaches
   * only the other viewers, for a cue's fallback. Anything but a live engine emitter comes back unchanged.
   */
  public static FxEmitter split(FxEmitter emitter, Predicate<PlayerRef> plays, Consumer<PlayerRef> play) {
    if (!(emitter instanceof WorldEmitter world) || world == NO_OP) {
      return emitter;
    }
    FxDispatch.Emission cue = FxDispatch.emission(play::accept, world.failureHandler, world.gameplay());
    for (int index : world.receivers) {
      if (plays.test(world.viewersSnapshot.player(index))) {
        world.viewersSnapshot.dispatch(index, cue);
      }
    }
    return world.narrowed(world.viewerIndices, world.skipped == null ? plays : world.skipped.or(plays));
  }

  /**
   * Runs a cue's {@code fallback} so that every emitter and timeline it starts, not only the one it was handed, skips
   * the viewers {@code played} accepts. Helpers that open their own emitter then stay off cue-capable clients.
   */
  public static void fallback(Predicate<PlayerRef> played, Runnable fallback) {
    Predicate<PlayerRef> outer = FALLBACK.get();
    FALLBACK.set(outer == null ? played : outer.or(played));
    try {
      fallback.run();
    } finally {
      if (outer == null) {
        FALLBACK.remove();
      } else {
        FALLBACK.set(outer);
      }
    }
  }

  /**
   * {@code open} run as if outside any cue fallback, for a cue started inside another cue's fallback: the inner cue
   * still reaches the clients that play cues.
   */
  public static <T> T unscoped(Supplier<T> open) {
    Predicate<PlayerRef> outer = FALLBACK.get();
    if (outer == null) {
      return open.get();
    }
    FALLBACK.remove();
    try {
      return open.get();
    } finally {
      FALLBACK.set(outer);
    }
  }

  /** The viewers the running cue fallback skips, or null outside one. */
  static Predicate<PlayerRef> fallbackSkip() {
    return FALLBACK.get();
  }

  static WorldEmitter create(WorldRef world, double x, double y, double z, FxPriority priority, double cullRadius, boolean particles, boolean sounds, Rgb color) {
    return create(world, x, y, z, priority, cullRadius, particles, sounds, color, null, FALLBACK.get());
  }

  static WorldEmitter create(WorldRef world, double x, double y, double z, FxPriority priority, double cullRadius, boolean particles, boolean sounds, Rgb color, Consumer<Throwable> failureHandler, Predicate<PlayerRef> skip) {
    if (world == null || priority == null || (!particles && !sounds)) {
      return NO_OP;
    }
    FxHost host = Fx.host();
    if (host == null) {
      return NO_OP;
    }

    double radius = Math.min(FxViewers.MAX_CULL_RADIUS, Math.max(1.0D, cullRadius));
    FxViewers.Snapshot current = FxViewers.current();
    int[] viewers = current.viewers(world, x, y, z, radius);
    if (viewers.length == 0) {
      return NO_OP;
    }

    return new WorldEmitter(host, world, x, y, z, priority, radius, particles, sounds, color == null ? Fx.WHITE : color, current, viewers, skip, failureHandler);
  }

  @Override
  public FxEmitter particle(ParticleSpec particle, int count, double ox, double oy, double oz, double spread, double speed) {
    return particle(particle, count, ox, oy, oz, spread, speed, null);
  }

  @Override
  public FxEmitter particle(ParticleSpec particle, int count, double ox, double oy, double oz, double spread, double speed, ParticleData data) {
    if (particle == null) {
      return this;
    }

    int allowed = budget(count);
    if (allowed <= 0) {
      return this;
    }

    double px = x + ox;
    double py = y + oy;
    double pz = z + oz;
    ParticleSpec spec = spec(particle, data);
    dispatch(allowed, shaped(new FxShape.Point(spec, count, ox, oy, oz, spread, speed),
        player -> host.particle(player, spec, px, py, pz, allowed, spread, spread, spread, speed, forced)));
    return this;
  }

  @Override
  public FxEmitter ring(ParticleSpec particle, double radius, int points, double yOffset) {
    return ring(particle, radius, points, yOffset, null);
  }

  @Override
  public FxEmitter ring(ParticleSpec particle, double radius, int points, double yOffset, ParticleData data) {
    if (particle == null) {
      return this;
    }

    double[] lut = circleLut(points);
    int total = lut.length >> 1;
    int allowed = budget(Math.min(Math.max(1, points), total));
    if (allowed <= 0) {
      return this;
    }

    double py = y + yOffset;
    ParticleSpec spec = spec(particle, data);
    dispatch(allowed, shaped(new FxShape.Ring(spec, radius, points, yOffset), player -> {
      for (int k = 0; k < allowed; k++) {
        int i = (int) (((long) k * total) / allowed);
        host.particle(player, spec, x + (lut[i << 1] * radius), py, z + (lut[(i << 1) + 1] * radius), 1, 0, 0, 0, 0, forced);
      }
    }));
    return this;
  }

  @Override
  public FxEmitter arc(ParticleSpec particle, double radius, int points, double yawRadians, double spanRadians, double yOffset) {
    if (particle == null || spanRadians == 0) {
      return this;
    }

    int allowed = budget(Math.max(1, points));
    if (allowed <= 0) {
      return this;
    }

    int total = CIRCLE_32.length >> 1;
    double cosYaw = Math.cos(yawRadians);
    double sinYaw = Math.sin(yawRadians);
    double py = y + yOffset;
    ParticleSpec spec = spec(particle, null);
    dispatch(allowed, shaped(new FxShape.Arc(spec, radius, points, yawRadians, spanRadians, yOffset), player -> {
      int last = -1;
      for (int k = 0; k < allowed; k++) {
        double fraction = allowed == 1 ? 0.5D : (double) k / (allowed - 1);
        int i = Math.floorMod((int) Math.round((fraction * spanRadians / TWO_PI) * total), total);
        if (i == last) {
          continue;
        }
        last = i;
        double lx = CIRCLE_32[i << 1] * radius;
        double lz = CIRCLE_32[(i << 1) + 1] * radius;
        host.particle(player, spec, x + ((cosYaw * lx) - (sinYaw * lz)), py, z + ((sinYaw * lx) + (cosYaw * lz)), 1, 0, 0, 0, 0, forced);
      }
    }));
    return this;
  }

  @Override
  public FxEmitter helix(ParticleSpec particle, double radius, double height, int points, double phaseRadians) {
    return helix(particle, radius, height, points, phaseRadians, null);
  }

  @Override
  public FxEmitter helix(ParticleSpec particle, double radius, double height, int points, double phaseRadians, ParticleData data) {
    if (particle == null) {
      return this;
    }

    int allowed = budget(Math.max(1, points));
    if (allowed <= 0) {
      return this;
    }

    int total = CIRCLE_32.length >> 1;
    double cosPhase = Math.cos(phaseRadians);
    double sinPhase = Math.sin(phaseRadians);
    ParticleSpec spec = spec(particle, data);
    dispatch(allowed, shaped(new FxShape.Helix(spec, radius, height, points, phaseRadians), player -> {
      for (int k = 0; k < allowed; k++) {
        double t = allowed == 1 ? 0.5D : (double) k / (allowed - 1);
        int i = (int) (((long) k * total * HELIX_REVOLUTIONS) / allowed) % total;
        double lx = CIRCLE_32[i << 1] * radius;
        double lz = CIRCLE_32[(i << 1) + 1] * radius;
        host.particle(player, spec, x + ((cosPhase * lx) - (sinPhase * lz)), y + (t * height), z + ((sinPhase * lx) + (cosPhase * lz)), 1, 0, 0, 0, 0, forced);
      }
    }));
    return this;
  }

  @Override
  public FxEmitter orbit(ParticleSpec particle, int arms, double radius, double angleRadians, double yOffset, ParticleData data) {
    if (particle == null || arms <= 0) {
      return this;
    }

    int allowed = budget(arms);
    if (allowed <= 0) {
      return this;
    }

    double startCos = Math.cos(angleRadians);
    double startSin = Math.sin(angleRadians);
    double stepCos = Math.cos(TWO_PI / arms);
    double stepSin = Math.sin(TWO_PI / arms);
    double py = y + yOffset;
    ParticleSpec spec = spec(particle, data);
    dispatch(allowed, shaped(new FxShape.Orbit(spec, arms, radius, angleRadians, yOffset), player -> {
      double armCos = startCos;
      double armSin = startSin;
      for (int k = 0; k < allowed; k++) {
        host.particle(player, spec, x + (armCos * radius), py, z + (armSin * radius), 1, 0, 0, 0, 0, forced);
        double nextCos = (armCos * stepCos) - (armSin * stepSin);
        armSin = (armSin * stepCos) + (armCos * stepSin);
        armCos = nextCos;
      }
    }));
    return this;
  }

  @Override
  public FxEmitter line(ParticleSpec particle, double tx, double ty, double tz, int points) {
    if (particle == null) {
      return this;
    }

    int allowed = budget(Math.max(1, points));
    if (allowed <= 0) {
      return this;
    }

    double dx = tx - x;
    double dy = ty - y;
    double dz = tz - z;
    ParticleSpec spec = spec(particle, null);
    dispatch(allowed, shaped(new FxShape.Line(spec, dx, dy, dz, points), player -> {
      for (int k = 0; k < allowed; k++) {
        double t = allowed == 1 ? 0.5D : (double) k / (allowed - 1);
        host.particle(player, spec, x + (dx * t), y + (dy * t), z + (dz * t), 1, 0, 0, 0, 0, forced);
      }
    }));
    return this;
  }

  @Override
  public FxEmitter burst(ParticleSpec particle, int count, double spread) {
    if (particle == null) {
      return this;
    }

    int allowed = budget(count);
    if (allowed <= 0) {
      return this;
    }

    ParticleSpec spec = spec(particle, null);
    dispatch(allowed, shaped(new FxShape.Burst(spec, count, spread),
        player -> host.particle(player, spec, x, y, z, allowed, spread, spread, spread, 0, forced)));
    return this;
  }

  @Override
  public FxEmitter column(ParticleSpec particle, int count, double height) {
    if (particle == null) {
      return this;
    }

    int allowed = budget(count);
    if (allowed <= 0) {
      return this;
    }

    ParticleSpec spec = spec(particle, null);
    dispatch(allowed, shaped(new FxShape.Column(spec, count, height), player -> {
      for (int k = 0; k < allowed; k++) {
        double t = allowed == 1 ? 0.5D : (double) k / (allowed - 1);
        host.particle(player, spec, x, y + (t * height), z, 1, 0, 0, 0, 0, forced);
      }
    }));
    return this;
  }

  @Override
  public FxEmitter dome(ParticleSpec particle, double radius, int points) {
    if (particle == null) {
      return this;
    }

    int total = DOME_48.length / 3;
    int allowed = budget(Math.min(Math.max(1, points), total));
    if (allowed <= 0) {
      return this;
    }

    ParticleSpec spec = spec(particle, null);
    dispatch(allowed, shaped(new FxShape.Dome(spec, radius, points), player -> {
      for (int k = 0; k < allowed; k++) {
        int base = ((int) (((long) k * total) / allowed)) * 3;
        host.particle(player, spec, x + (DOME_48[base] * radius), y + (DOME_48[base + 1] * radius), z + (DOME_48[base + 2] * radius), 1, 0, 0, 0, 0, forced);
      }
    }));
    return this;
  }

  @Override
  public FxEmitter trail(ParticleSpec particle, double dirX, double dirY, double dirZ, double length, int points) {
    if (particle == null) {
      return this;
    }

    double lengthSq = (dirX * dirX) + (dirY * dirY) + (dirZ * dirZ);
    if (lengthSq < 1.0E-9D) {
      return this;
    }

    int allowed = budget(Math.max(1, points));
    if (allowed <= 0) {
      return this;
    }

    double scale = length / Math.sqrt(lengthSq);
    double sx = dirX * scale;
    double sy = dirY * scale;
    double sz = dirZ * scale;
    ParticleSpec spec = spec(particle, null);
    dispatch(allowed, shaped(new FxShape.Trail(spec, dirX, dirY, dirZ, length, points), player -> {
      for (int k = 0; k < allowed; k++) {
        double t = (double) (k + 1) / allowed;
        host.particle(player, spec, x + (sx * t), y + (sy * t), z + (sz * t), 1, 0, 0, 0, 0, forced);
      }
    }));
    return this;
  }

  @Override
  public FxEmitter dustRing(double radius, int points, float size) {
    return dustRing(color, radius, points, size);
  }

  @Override
  public FxEmitter dustRing(Rgb customColor, double radius, int points, float size) {
    if (!particlesOn) {
      return this;
    }
    return ring(Particles.DUST, radius, points, 0, new ParticleData.Dust(customColor == null ? color : customColor, size));
  }

  @Override
  public FxEmitter dustBurst(int count, double spread, float size) {
    return dustBurst(color, count, spread, size);
  }

  @Override
  public FxEmitter dustBurst(Rgb customColor, int count, double spread, float size) {
    if (!particlesOn) {
      return this;
    }
    return particle(Particles.DUST, count, 0, 0, 0, spread, 0, new ParticleData.Dust(customColor == null ? color : customColor, size));
  }

  @Override
  public FxEmitter dustHelix(double radius, double height, int points, double phaseRadians, float size) {
    return dustHelix(color, radius, height, points, phaseRadians, size);
  }

  @Override
  public FxEmitter dustHelix(Rgb customColor, double radius, double height, int points, double phaseRadians, float size) {
    if (!particlesOn) {
      return this;
    }
    return helix(Particles.DUST, radius, height, points, phaseRadians, new ParticleData.Dust(customColor == null ? color : customColor, size));
  }

  @Override
  public FxEmitter sound(Id sound, float volume, float pitch) {
    play(new Note(sound, volume, pitch));
    return this;
  }

  @Override
  public FxEmitter chord(Id a, float va, float pa, Id b, float vb, float pb) {
    play(new Note(a, va, pa), new Note(b, vb, pb));
    return this;
  }

  @Override
  public FxEmitter chord(Id a, float va, float pa, Id b, float vb, float pb, Id c, float vc, float pc) {
    play(new Note(a, va, pa), new Note(b, vb, pb), new Note(c, vc, pc));
    return this;
  }

  private boolean soundShed() {
    if (!soundsOn || world == null) {
      return true;
    }
    if (priority == FxPriority.GAMEPLAY) {
      return false;
    }

    double scalar = FxBudget.densityScalar(priority);
    return scalar <= 0.0D || (scalar < 1.0D && ThreadLocalRandom.current().nextDouble() >= scalar);
  }

  /** Plays {@code notes} as one: a listener in range of several hears all of them or none. */
  private void play(Note... notes) {
    if (soundShed()) {
      return;
    }

    double reach = 0D;
    Loc at = new Loc(world, x, y, z);
    FxDispatch.Emission[] emissions = new FxDispatch.Emission[notes.length];
    for (int i = 0; i < notes.length; i++) {
      Note note = notes[i];
      if (note.sound() == null) {
        continue;
      }
      reach = Math.max(reach, soundRadius(note.volume()));
      emissions[i] = FxDispatch.emission((PlayerRef player) ->
          player.playSound(at, note.sound(), SoundCategory.MASTER, note.volume(), note.pitch()), failureHandler, gameplay());
    }
    if (reach <= 0D) {
      return;
    }

    int[] listeners = listeners(reach);
    boolean metered = listeners.length > FxBudget.CROWD && !gameplay();
    int maker = metered ? maker() : -1;
    for (int listener : listeners) {
      double distance = viewersSnapshot.distance(listener, x, y, z);
      if (metered && listener != maker && !viewersSnapshot.tryHear(listener, audible(notes, distance),
          FxBudget.soundCeiling(priority, distance / reach))) {
        continue;
      }
      for (int i = 0; i < notes.length; i++) {
        if (emissions[i] != null && distance <= soundRadius(notes[i].volume())) {
          viewersSnapshot.dispatch(listener, emissions[i]);
        }
      }
    }
  }

  private static int audible(Note[] notes, double distance) {
    int audible = 0;
    for (Note note : notes) {
      if (note.sound() != null && distance <= soundRadius(note.volume())) {
        audible++;
      }
    }
    return audible;
  }

  /** Who hears a sound here that carries {@code reach} blocks. */
  private int[] listeners(double reach) {
    if (restrictedAudience || reach <= cullRadius) {
      return Arrays.stream(receivers).filter((int index) -> viewersSnapshot.distance(index, x, y, z) <= reach).toArray();
    }
    int[] near = viewersSnapshot.viewers(world, x, y, z, reach);
    return skipped == null ? near
        : Arrays.stream(near).filter((int index) -> !skipped.test(viewersSnapshot.player(index))).toArray();
  }

  /** The causing player's index; -1 when there is none or they are not indexed. */
  private int maker() {
    return cause == null ? -1 : viewersSnapshot.indexOf(cause);
  }

  /** The priority the budgets rank this effect by. */
  private FxPriority rank() {
    return functional ? FxPriority.GAMEPLAY : priority;
  }

  private boolean gameplay() {
    return rank() == FxPriority.GAMEPLAY;
  }

  static double soundRadius(float volume) {
    return Math.min(FxViewers.MAX_CULL_RADIUS, Math.max(16.0D, 16.0D * volume));
  }

  @Override
  public Rgb color() {
    return color;
  }

  @Override
  public int viewerCount() {
    return viewerIndices.length;
  }

  /** Sends this emitter's particles forced: shown whatever a viewer's particle setting and from far away. */
  @Override
  public FxEmitter forced() {
    if (this != NO_OP) {
      forced = true;
    }
    return this;
  }

  @Override
  public FxEmitter only(PlayerRef viewer) {
    if (viewer == null || viewersSnapshot == null) {
      return NO_OP;
    }
    int only = viewersSnapshot.indexOf(viewer);
    for (int index : viewerIndices) {
      if (index == only) {
        return restricted(new int[]{only});
      }
    }
    return NO_OP;
  }

  @Override
  public FxEmitter except(PlayerRef viewer) {
    if (viewer == null || viewersSnapshot == null) {
      return this;
    }
    int excluded = viewersSnapshot.indexOf(viewer);
    int[] others = Arrays.stream(viewerIndices).filter((int index) -> index != excluded).toArray();
    return others.length == 0 ? NO_OP : restricted(others);
  }

  /** Draws every later shape as a few small dust particles in its colour, sent flat to every client. */
  void simplify() {
    if (this != NO_OP) {
      simple = true;
    }
  }

  private ParticleSpec spec(ParticleSpec particle, ParticleData data) {
    ParticleSpec resolved = resolve(particle, data, color);
    return simple ? new ParticleSpec(DUST, new ParticleData.Dust(tint(resolved.data()), SIMPLE_DUST_SIZE)) : resolved;
  }

  private Rgb tint(ParticleData data) {
    if (data instanceof ParticleData.Dust dust) {
      return dust.color();
    }
    if (data instanceof ParticleData.DustTransition transition) {
      return transition.from();
    }
    if (data instanceof ParticleData.Color tinted) {
      return tinted.color();
    }
    return color;
  }

  private static ParticleSpec resolve(ParticleSpec particle, ParticleData data, Rgb fallbackColor) {
    if (data != null) {
      return new ParticleSpec(particle.type(), data);
    }
    if (!(particle.data() instanceof ParticleData.None)) {
      return particle;
    }
    Id type = particle.type();
    Rgb color = fallbackColor == null ? Fx.WHITE : fallbackColor;
    if (type.equals(DUST)) {
      return new ParticleSpec(type, new ParticleData.Dust(color, DEFAULT_DUST_SIZE));
    }
    if (type.equals(DUST_COLOR_TRANSITION)) {
      return new ParticleSpec(type, new ParticleData.DustTransition(color, color, DEFAULT_DUST_SIZE));
    }
    if (type.equals(ENTITY_EFFECT) || type.equals(FLASH) || type.equals(TINTED_LEAVES)) {
      return new ParticleSpec(type, new ParticleData.Color(color));
    }
    return particle;
  }

  /** Sends {@code shape} whole to a viewer whose client expands shapes, and runs {@code flat} for every other viewer. */
  private FxDispatch.Command shaped(FxShape shape, FxDispatch.Command flat) {
    if (simple || !FidelityCodec.encodable(shape.particle())) {
      return flat;
    }
    return (PlayerRef player) -> {
      if (FidelityChannels.has(player.uuid(), FidelityProtocol.FX_SHAPES)) {
        FidelityChannels.send(player.uuid(), new FxFrame.Shape(skill, partner, new Vec3(x, y, z), shape,
            color.packed(), forced), priority);
      } else {
        flat.emit(player);
      }
    };
  }

  /** Sends {@code command} to each receiver with room this tick, and returns the packets the others did not take. */
  private void dispatch(int allowed, FxDispatch.Command command) {
    boolean gameplay = gameplay();
    FxDispatch.Emission emission = FxDispatch.emission(command, failureHandler, gameplay);
    boolean metered = receivers.length > FxBudget.CROWD;
    int ceiling = metered ? FxBudget.emissionCeiling(priority) : FxBudget.PER_VIEWER_EMISSION_CAP;
    int maker = metered ? maker() : -1;
    int refused = 0;
    for (int receiver : receivers) {
      if (gameplay ? viewersSnapshot.tryEmitGameplay(receiver)
          : viewersSnapshot.tryEmit(receiver, receiver == maker ? FxBudget.PER_VIEWER_EMISSION_CAP : ceiling)) {
        viewersSnapshot.dispatch(receiver, emission);
      } else {
        refused++;
      }
    }
    FxBudget.refund(grant, refused * allowed);
  }

  private int budget(int count) {
    if (!particlesOn || receivers.length == 0 || count <= 0) {
      return 0;
    }
    if (simple) {
      count = Math.min(count, SIMPLE_CAP);
    }

    double scalar = FxBudget.densityScalar(priority);
    double exact = count * scalar;
    int scaled = (int) exact;
    double frac = exact - scaled;
    if (frac > 0.0D && ThreadLocalRandom.current().nextDouble() < frac) {
      scaled++;
    }
    if (scaled <= 0) {
      if (priority != FxPriority.GAMEPLAY) {
        return 0;
      }
      scaled = 1;
    }

    int headroom = FxBudget.PER_EMITTER_PARTICLE_CAP - emittedParticles;
    if (headroom <= 0) {
      return 0;
    }

    scaled = Math.min(scaled, headroom);
    grant = FxBudget.grant(rank(), scaled * receivers.length);
    int grantedPackets = FxBudget.granted(grant);
    int allowed = grantedPackets / receivers.length;
    FxBudget.refund(grant, grantedPackets - (allowed * receivers.length));
    if (allowed <= 0) {
      return 0;
    }

    emittedParticles += allowed;
    return allowed;
  }

  private static double[] circleLut(int points) {
    if (points <= 8) {
      return CIRCLE_8;
    }
    if (points <= 12) {
      return CIRCLE_12;
    }
    if (points <= 16) {
      return CIRCLE_16;
    }
    if (points <= 24) {
      return CIRCLE_24;
    }
    return CIRCLE_32;
  }

  private static double[] buildCircle(int points) {
    double[] lut = new double[points * 2];
    for (int i = 0; i < points; i++) {
      double angle = (TWO_PI * i) / points;
      lut[i << 1] = Math.cos(angle);
      lut[(i << 1) + 1] = Math.sin(angle);
    }
    return lut;
  }

  private static double[] buildDome(int points) {
    double[] lut = new double[points * 3];
    double golden = Math.PI * (3.0D - Math.sqrt(5.0D));
    for (int i = 0; i < points; i++) {
      double vertical = points == 1 ? 1.0D : (double) i / (points - 1);
      double ringRadius = Math.sqrt(Math.max(0.0D, 1.0D - (vertical * vertical)));
      double angle = golden * i;
      lut[i * 3] = Math.cos(angle) * ringRadius;
      lut[(i * 3) + 1] = vertical;
      lut[(i * 3) + 2] = Math.sin(angle) * ringRadius;
    }
    return lut;
  }

  private record Note(Id sound, float volume, float pitch) {
  }
}
