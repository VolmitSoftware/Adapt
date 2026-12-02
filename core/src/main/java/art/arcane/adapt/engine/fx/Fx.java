package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.engine.preference.AestheticEffects;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.FxHost;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.format.C;

import java.util.EnumMap;
import java.util.Map;

public final class Fx {
  static final Rgb WHITE = new Rgb(255, 255, 255);
  private static final Map<C, Rgb> SKILL_COLORS = buildSkillColors();

  private Fx() {
  }

  /** An emitter at {@code location}; one that draws nothing when a listener cancels its {@link AdaptEffectEvent}. */
  public static FxEmitter now(ContentComponent owner, Loc location, FxPriority priority, FxKind kind, PlayerRef cause) {
    if (owner == null || location == null || priority == null) {
      return WorldEmitter.NO_OP;
    }
    if (FxEvents.listening() && FxEvents.post(AdaptEffectEvent.emitter(owner, location, null, priority, kind, cause)).isCancelled()) {
      return WorldEmitter.NO_OP;
    }
    return open(owner, location, priority, kind, cause);
  }

  /** As {@link #now(ContentComponent, Loc, FxPriority, FxKind, PlayerRef)}, anchored at {@code entity}. */
  public static FxEmitter now(ContentComponent owner, EntityRef entity, FxPriority priority, FxKind kind, PlayerRef cause) {
    if (owner == null || entity == null || entity.world() == null || priority == null) {
      return WorldEmitter.NO_OP;
    }
    if (FxEvents.listening() && FxEvents.post(AdaptEffectEvent.emitter(owner, null, entity, priority, kind, cause)).isCancelled()) {
      return WorldEmitter.NO_OP;
    }
    return open(owner, entity.location(), priority, kind, cause);
  }

  /** An emitter at {@code location} without an {@link AdaptEffectEvent}, for an effect that already posted its own. */
  public static FxEmitter open(ContentComponent owner, Loc location, FxPriority priority, FxKind kind, PlayerRef cause) {
    if (owner == null || location == null || location.world() == null || priority == null) {
      return WorldEmitter.NO_OP;
    }
    FxEmitter emitter = emitter(particlesAllowed(owner, kind, cause), soundsAllowed(owner, kind, cause), color(owner), location.world(), location.x(), location.y(), location.z(), priority);
    return FxModes.apply(emitter, kind, cause);
  }

  /**
   * Whether an effect of {@code kind} that {@code owner} makes for {@code cause} may draw particles: always for a
   * functional one; for an aesthetic one while the server's switches, the owner's settings and the causing player's
   * aesthetic effects preference all allow it, and the effects mode has someone to show it to.
   */
  public static boolean particlesAllowed(ContentComponent owner, FxKind kind, PlayerRef cause) {
    if (kind == FxKind.FUNCTIONAL) {
      return true;
    }
    if (FxModes.quiet() || FxModes.ownerless(kind, cause)) {
      return false;
    }
    AdaptConfig.Effects effects = AdaptConfig.get().getEffects();
    return (effects == null || effects.isAestheticParticles()) && owner.areParticlesEnabled()
        && AestheticEffects.allows(cause);
  }

  /** As {@link #particlesAllowed}, for sounds. */
  public static boolean soundsAllowed(ContentComponent owner, FxKind kind, PlayerRef cause) {
    if (kind == FxKind.FUNCTIONAL) {
      return true;
    }
    if (FxModes.ownerless(kind, cause)) {
      return false;
    }
    AdaptConfig.Effects effects = AdaptConfig.get().getEffects();
    return (effects == null || effects.isAestheticSounds()) && owner.areSoundsEnabled()
        && AestheticEffects.allows(cause);
  }

  /** Aesthetic particles for {@code viewer} alone, caused by them, such as the XP sparkle at what they worked on. */
  public static void targeted(PlayerRef viewer, ParticleSpec particle, Loc location, int count, double spreadX, double spreadY, double spreadZ, double speed) {
    if (viewer == null || particle == null || location == null) {
      return;
    }
    AdaptConfig.Effects effects = AdaptConfig.get().getEffects();
    if ((effects != null && !effects.isAestheticParticles()) || !AestheticEffects.allows(viewer)) {
      return;
    }
    FxHost host = host();
    if (host == null) {
      return;
    }

    double x = location.x();
    double y = location.y();
    double z = location.z();
    FxDispatch.Emission emission = FxDispatch.emission(player -> host.particle(player, particle, x, y, z, count, spreadX, spreadY, spreadZ, speed, false), null);
    if (!FxViewers.dispatch(viewer, emission) && FxViewers.shouldFallback(viewer)) {
      FxDispatch.dispatch(viewer, emission);
    }
  }

  /**
   * Plays {@code sound} at {@code location} for {@code viewer} alone, wherever the viewer snapshot last placed them; for a
   * player who has just teleported, whom an emitter at their new location would still miss. The viewer is the cause.
   */
  public static void sound(ContentComponent owner, PlayerRef viewer, Loc location, Id sound, float volume, float pitch, FxKind kind) {
    if (owner == null || viewer == null || location == null || sound == null || !soundsAllowed(owner, kind, viewer)) {
      return;
    }
    if (FxEvents.listening() && FxEvents.post(AdaptEffectEvent.sound(owner, location, sound, volume, pitch, kind, viewer)).isCancelled()) {
      return;
    }
    if (FxBudget.densityScalar(FxPriority.TRANSITION) <= 0) {
      return;
    }
    FxDispatch.Emission emission = FxDispatch.emission(player -> player.playSound(location, sound, SoundCategory.MASTER, volume, pitch), null);
    if (!FxViewers.dispatch(viewer, emission) && FxViewers.shouldFallback(viewer)) {
      FxDispatch.dispatch(viewer, emission);
    }
  }

  static FxHost host() {
    AdaptCore core = AdaptCore.current();
    return core == null ? null : core.getPlatform().fx();
  }

  /** The colour a component's effects are tinted with: its skill's, an adaptation's skill's. */
  static Rgb color(ContentComponent owner) {
    if (owner instanceof Skill<?> skill) {
      return skillColor(skill);
    }
    if (owner instanceof Adaptation<?> adaptation) {
      Skill<?> skill = adaptation.getSkillId() == null ? null : skillOf(adaptation);
      return skillColor(skill);
    }
    return WHITE;
  }

  private static Skill<?> skillOf(Adaptation<?> adaptation) {
    try {
      return adaptation.getSkill();
    } catch (IllegalStateException unplaced) {
      return null;
    }
  }

  static Rgb skillColor(Skill<?> skill) {
    if (skill == null) {
      return WHITE;
    }
    return colorOf(SkillHost.legacyColor(skill.getColor()));
  }

  static Rgb colorOf(C color) {
    if (color == null) {
      return WHITE;
    }
    Rgb resolved = SKILL_COLORS.get(color);
    return resolved == null ? WHITE : resolved;
  }

  private static FxEmitter emitter(boolean particles, boolean sounds, Rgb color, WorldRef world, double x, double y, double z, FxPriority priority) {
    if (!particles && !sounds) {
      return WorldEmitter.NO_OP;
    }
    if (FxBudget.densityScalar(priority) <= 0) {
      return WorldEmitter.NO_OP;
    }
    return WorldEmitter.create(world, x, y, z, priority, FxViewers.DEFAULT_CULL_RADIUS, particles, sounds, color);
  }

  private static Map<C, Rgb> buildSkillColors() {
    EnumMap<C, Rgb> colors = new EnumMap<>(C.class);
    for (C candidate : C.values()) {
      if (!candidate.isColor()) {
        continue;
      }
      try {
        int rgb = Integer.decode(candidate.hex()) & 0xFFFFFF;
        colors.put(candidate, Rgb.of(rgb));
      } catch (Throwable ignored) {
        colors.put(candidate, WHITE);
      }
    }
    return colors;
  }
}
