package art.arcane.adapt.engine.fx;

import art.arcane.adapt.api.fx.FxEmitter;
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
  private final boolean particlesOn;
  private final boolean soundsOn;
  private final Rgb color;
  private final FxViewers.Snapshot viewersSnapshot;
  private final int[] viewerIndices;
  private final int viewerCount;
  private final Consumer<Throwable> failureHandler;
  private int emittedParticles;
  private boolean restrictedAudience;
  private boolean forced;
  private boolean simple;
  private Id skill;
  private Id partner;
  private Predicate<PlayerRef> skipped;

  private WorldEmitter() {
    this.host = null;
    this.world = null;
    this.x = 0;
    this.y = 0;
    this.z = 0;
    this.priority = FxPriority.AMBIENT;
    this.particlesOn = false;
    this.soundsOn = false;
    this.color = Fx.WHITE;
    this.viewersSnapshot = null;
    this.viewerIndices = new int[0];
    this.viewerCount = 0;
    this.failureHandler = null;
  }

  private WorldEmitter(FxHost host, WorldRef world, double x, double y, double z, FxPriority priority, boolean particlesOn, boolean soundsOn, Rgb color, FxViewers.Snapshot viewersSnapshot, int[] viewerIndices, int viewerCount, Consumer<Throwable> failureHandler) {
    this.host = host;
    this.world = world;
    this.x = x;
    this.y = y;
    this.z = z;
    this.priority = priority;
    this.particlesOn = particlesOn;
    this.soundsOn = soundsOn;
    this.color = color;
    this.viewersSnapshot = viewersSnapshot;
    this.viewerIndices = viewerIndices;
    this.viewerCount = viewerCount;
    this.failureHandler = failureHandler;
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
    FxDispatch.Emission cue = world.emission((PlayerRef player) -> {
      if (plays.test(player)) {
        play.accept(player);
      }
    });
    for (int position = 0; position < world.viewerCount; position++) {
      world.viewersSnapshot.dispatch(world.viewerIndices[position], cue);
    }
    WorldEmitter rest = new WorldEmitter(world.host, world.world, world.x, world.y, world.z, world.priority,
        world.particlesOn, world.soundsOn, world.color, world.viewersSnapshot, world.viewerIndices, world.viewerCount,
        world.failureHandler);
    rest.emittedParticles = world.emittedParticles;
    rest.restrictedAudience = world.restrictedAudience;
    rest.forced = world.forced;
    rest.simple = world.simple;
    rest.skill = world.skill;
    rest.partner = world.partner;
    rest.skipped = world.skipped == null ? plays : world.skipped.or(plays);
    return rest;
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
    int count = current.countViewers(world, x, y, z, radius);
    if (count <= 0) {
      return NO_OP;
    }

    int[] indices = new int[count];
    int filled = current.fillViewerIndices(world, x, y, z, radius, indices);
    if (filled <= 0) {
      return NO_OP;
    }

    WorldEmitter created = new WorldEmitter(host, world, x, y, z, priority, particles, sounds, color == null ? Fx.WHITE : color, current, indices, filled, failureHandler);
    created.skipped = skip;
    return created;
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
    dispatch(emission(shaped(new FxShape.Point(spec, count, ox, oy, oz, spread, speed),
        player -> host.particle(player, spec, px, py, pz, allowed, spread, spread, spread, speed, forced))));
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
    dispatch(emission(shaped(new FxShape.Ring(spec, radius, points, yOffset), player -> {
      for (int k = 0; k < allowed; k++) {
        int i = (int) (((long) k * total) / allowed);
        host.particle(player, spec, x + (lut[i << 1] * radius), py, z + (lut[(i << 1) + 1] * radius), 1, 0, 0, 0, 0, forced);
      }
    })));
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
    dispatch(emission(shaped(new FxShape.Arc(spec, radius, points, yawRadians, spanRadians, yOffset), player -> {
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
    })));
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
    dispatch(emission(shaped(new FxShape.Helix(spec, radius, height, points, phaseRadians), player -> {
      for (int k = 0; k < allowed; k++) {
        double t = allowed == 1 ? 0.5D : (double) k / (allowed - 1);
        int i = (int) (((long) k * total * HELIX_REVOLUTIONS) / allowed) % total;
        double lx = CIRCLE_32[i << 1] * radius;
        double lz = CIRCLE_32[(i << 1) + 1] * radius;
        host.particle(player, spec, x + ((cosPhase * lx) - (sinPhase * lz)), y + (t * height), z + ((sinPhase * lx) + (cosPhase * lz)), 1, 0, 0, 0, 0, forced);
      }
    })));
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
    dispatch(emission(shaped(new FxShape.Orbit(spec, arms, radius, angleRadians, yOffset), player -> {
      double armCos = startCos;
      double armSin = startSin;
      for (int k = 0; k < allowed; k++) {
        host.particle(player, spec, x + (armCos * radius), py, z + (armSin * radius), 1, 0, 0, 0, 0, forced);
        double nextCos = (armCos * stepCos) - (armSin * stepSin);
        armSin = (armSin * stepCos) + (armCos * stepSin);
        armCos = nextCos;
      }
    })));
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
    dispatch(emission(shaped(new FxShape.Line(spec, dx, dy, dz, points), player -> {
      for (int k = 0; k < allowed; k++) {
        double t = allowed == 1 ? 0.5D : (double) k / (allowed - 1);
        host.particle(player, spec, x + (dx * t), y + (dy * t), z + (dz * t), 1, 0, 0, 0, 0, forced);
      }
    })));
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
    dispatch(emission(shaped(new FxShape.Burst(spec, count, spread),
        player -> host.particle(player, spec, x, y, z, allowed, spread, spread, spread, 0, forced))));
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
    dispatch(emission(shaped(new FxShape.Column(spec, count, height), player -> {
      for (int k = 0; k < allowed; k++) {
        double t = allowed == 1 ? 0.5D : (double) k / (allowed - 1);
        host.particle(player, spec, x, y + (t * height), z, 1, 0, 0, 0, 0, forced);
      }
    })));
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
    dispatch(emission(shaped(new FxShape.Dome(spec, radius, points), player -> {
      for (int k = 0; k < allowed; k++) {
        int base = ((int) (((long) k * total) / allowed)) * 3;
        host.particle(player, spec, x + (DOME_48[base] * radius), y + (DOME_48[base + 1] * radius), z + (DOME_48[base + 2] * radius), 1, 0, 0, 0, 0, forced);
      }
    })));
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
    dispatch(emission(shaped(new FxShape.Trail(spec, dirX, dirY, dirZ, length, points), player -> {
      for (int k = 0; k < allowed; k++) {
        double t = (double) (k + 1) / allowed;
        host.particle(player, spec, x + (sx * t), y + (sy * t), z + (sz * t), 1, 0, 0, 0, 0, forced);
      }
    })));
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
    if (soundShed()) {
      return this;
    }
    emitSound(sound, volume, pitch);
    return this;
  }

  @Override
  public FxEmitter chord(Id a, float va, float pa, Id b, float vb, float pb) {
    if (soundShed()) {
      return this;
    }
    emitSound(a, va, pa);
    emitSound(b, vb, pb);
    return this;
  }

  @Override
  public FxEmitter chord(Id a, float va, float pa, Id b, float vb, float pb, Id c, float vc, float pc) {
    if (soundShed()) {
      return this;
    }
    emitSound(a, va, pa);
    emitSound(b, vb, pb);
    emitSound(c, vc, pc);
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

  private void emitSound(Id sound, float volume, float pitch) {
    if (sound == null) {
      return;
    }

    double radius = soundRadius(volume);
    Loc location = new Loc(world, x, y, z);
    if (restrictedAudience) {
      FxDispatch.Emission soundEmission = emission(player -> player.playSound(location, sound, SoundCategory.MASTER, volume, pitch));
      for (int viewerIndex : viewerIndices) {
        if (viewersSnapshot.withinRange(viewerIndex, x, y, z, radius)) {
          viewersSnapshot.dispatch(viewerIndex, soundEmission);
        }
      }
      return;
    }
    viewersSnapshot.dispatch(world, x, y, z, radius, emission(player -> player.playSound(location, sound, SoundCategory.MASTER, volume, pitch)));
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
    return viewerCount;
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
    if (viewer == null || viewersSnapshot == null || viewerCount == 0) {
      return NO_OP;
    }
    int index = viewersSnapshot.indexOf(viewer);
    for (int position = 0; position < viewerCount; position++) {
      if (viewerIndices[position] == index) {
        WorldEmitter filtered = new WorldEmitter(host, world, x, y, z, priority, particlesOn, soundsOn, color,
            viewersSnapshot, new int[]{index}, 1, failureHandler);
        filtered.emittedParticles = emittedParticles;
        filtered.restrictedAudience = true;
        filtered.forced = forced;
        filtered.simple = simple;
        filtered.skill = skill;
        filtered.partner = partner;
        filtered.skipped = skipped;
        return filtered;
      }
    }
    return NO_OP;
  }

  @Override
  public FxEmitter except(PlayerRef viewer) {
    if (viewer == null || viewersSnapshot == null || viewerCount == 0) {
      return this;
    }
    int excluded = viewersSnapshot.indexOf(viewer);
    int removed = -1;
    for (int position = 0; position < viewerCount; position++) {
      if (viewerIndices[position] == excluded) {
        removed = position;
        break;
      }
    }
    if (removed < 0) {
      WorldEmitter filtered = new WorldEmitter(host, world, x, y, z, priority, particlesOn, soundsOn, color,
          viewersSnapshot, viewerIndices, viewerCount, failureHandler);
      filtered.emittedParticles = emittedParticles;
      filtered.restrictedAudience = true;
      filtered.forced = forced;
      filtered.simple = simple;
      filtered.skill = skill;
      filtered.partner = partner;
      filtered.skipped = skipped;
      return filtered;
    }
    if (viewerCount == 1) {
      return NO_OP;
    }
    int[] indices = new int[viewerCount - 1];
    System.arraycopy(viewerIndices, 0, indices, 0, removed);
    System.arraycopy(viewerIndices, removed + 1, indices, removed, viewerCount - removed - 1);
    WorldEmitter filtered = new WorldEmitter(host, world, x, y, z, priority, particlesOn, soundsOn, color,
        viewersSnapshot, indices, indices.length, failureHandler);
    filtered.emittedParticles = emittedParticles;
    filtered.restrictedAudience = true;
    filtered.forced = forced;
    filtered.simple = simple;
    filtered.skill = skill;
    filtered.partner = partner;
    filtered.skipped = skipped;
    return filtered;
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

  private FxDispatch.Emission emission(FxDispatch.Command command) {
    Predicate<PlayerRef> skip = skipped;
    if (skip != null) {
      return FxDispatch.emission((PlayerRef player) -> {
        if (!skip.test(player)) {
          command.emit(player);
        }
      }, failureHandler);
    }
    return FxDispatch.emission(command, failureHandler);
  }

  private void dispatch(FxDispatch.Emission emission) {
    for (int v = 0; v < viewerCount; v++) {
      int viewerIndex = viewerIndices[v];
      if (viewersSnapshot.tryEmit(viewerIndex)) {
        viewersSnapshot.dispatch(viewerIndex, emission);
      }
    }
  }

  private int budget(int count) {
    if (!particlesOn || viewerCount <= 0 || count <= 0) {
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
    int grantedPackets = FxBudget.tryConsume(priority, scaled * viewerCount);
    int allowed = grantedPackets / viewerCount;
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
}
