package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

final class InfusionVisuals {
  private static final int HUM_INTERVAL_TICKS = 20;
  private static final int SWELL_INTERVAL_TICKS = 6;
  private static final int SHIMMER_INTERVAL_TICKS = 3;
  private static final int RIG_SPARE_TICKS = 60;
  private static final double CORE_PULL = 0.4D;
  private static final int WAVE_PANELS = 20;

  private final Supplier<PlinthHost> host;
  private final Map<String, InfusionRig> rigs = new ConcurrentHashMap<>();

  InfusionVisuals(Supplier<PlinthHost> host) {
    this.host = Objects.requireNonNull(host);
  }

  void swirl(Loc center, InfusionRitual ritual) {
    PlinthHost active = host.get();
    if (active == null) {
      return;
    }
    int elapsed = ritual.elapsed();
    int duration = ritual.infusion().durationTicks();
    double progress = InfusionVortex.progress(elapsed, duration);
    InfusionVortex.Phase phase = InfusionVortex.phase(progress);
    InfusionTint tint = ritual.tint();
    FxArgs.Builder args = FxArgs.builder().number("progress", progress).integer("phase", phase.ordinal())
        .number("radius", InfusionVortex.radius(progress)).number("angle", InfusionVortex.angle(elapsed, duration))
        .number("height", InfusionVortex.height(progress)).number("trail", InfusionVortex.angle(elapsed - 1D, duration))
        .color("tint", tint.color());
    Hum hum = hum(phase, elapsed, progress);
    if (hum != null) {
      args.id("hum", hum.sound()).number("volume", hum.volume()).number("pitch", hum.pitch());
    }
    active.cue(center, new FxCue(GolemancyDeclarations.CUE_INFUSION_SWIRL, args.build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, ritual.player(), (FxEmitter fx) -> swirlFallback(active, fx, center, ritual, elapsed, duration, progress, hum));
  }

  private void swirlFallback(PlinthHost active, FxEmitter fx, Loc center, InfusionRitual ritual, int elapsed, int duration,
                             double progress, @Nullable Hum hum) {
    if (fx.viewerCount() <= 0) {
      return;
    }
    InfusionRig rig = rig(active, center, ritual.tint(), duration, ritual.player());
    if (rig != null) {
      rig.swirl(elapsed, duration);
    }
    int core = InfusionVortex.coreParticles(progress);
    if (core > 0 && elapsed % 2 == 0) {
      fx.particle(Particles.ENCHANT, Math.max(1, core / 4), 0D, InfusionVortex.CORE_HEIGHT, 0D, 0D, CORE_PULL);
    }
    if (hum != null) {
      fx.sound(hum.sound(), hum.volume(), hum.pitch());
    }
  }

  void collide(Loc center, InfusionTint tint, PlayerRef cause) {
    PlinthHost active = host.get();
    if (active == null) {
      return;
    }
    InfusionRig rig = rigs.remove(key(center));
    AtomicBoolean shown = new AtomicBoolean();
    active.cue(center, new FxCue(GolemancyDeclarations.CUE_INFUSION_BURST, FxArgs.builder().color("tint", tint.color()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, cause, (FxEmitter fx) -> {
          if (fx.viewerCount() <= 0) {
            return;
          }
          if (rig != null) {
            shown.set(true);
            rig.fuse();
          }
          ContentComponent owner = active.component();
          if (owner != null) {
            GolemRigs.wave(owner, center, InfusionVortex.PLINTH_HEIGHT, InfusionRig.glass(tint.color()), WAVE_PANELS,
                0.4D, 3.4D, InfusionVortex.RING_TICKS, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
          }
          fx.particle(Particles.END_ROD, 6, 0D, InfusionVortex.CORE_HEIGHT, 0D, 0.1D, 0.08D)
              .chord(Sounds.BLOCK_BEACON_POWER_SELECT, 0.6F, 1.4F, Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.9F, 1.1F,
                  Sounds.ENTITY_PLAYER_LEVELUP, 0.3F, 1.6F);
        });
    if (rig != null && !shown.get()) {
      rig.close();
    }
  }

  void fizzle(Loc center, InfusionRitual ritual) {
    PlinthHost active = host.get();
    if (active == null) {
      return;
    }
    int duration = ritual.infusion().durationTicks();
    double progress = InfusionVortex.progress(ritual.elapsed(), duration);
    InfusionRig rig = rigs.remove(key(center));
    AtomicBoolean shown = new AtomicBoolean();
    active.cue(center, new FxCue(GolemancyDeclarations.CUE_INFUSION_FIZZLE, FxArgs.builder()
            .number("radius", InfusionVortex.radius(progress)).number("angle", InfusionVortex.angle(ritual.elapsed(), duration))
            .number("height", InfusionVortex.height(progress)).color("tint", ritual.tint().color()).build()),
        FxPriority.TRANSITION, FxKind.FUNCTIONAL, ritual.player(), (FxEmitter fx) -> {
          if (fx.viewerCount() <= 0) {
            return;
          }
          if (rig != null) {
            shown.set(true);
            rig.fizzle(ritual.elapsed(), duration);
          }
          fx.particle(Particles.SMOKE, 4, 0D, InfusionVortex.CORE_HEIGHT, 0D, 0.3D, 0.01D)
              .chord(Sounds.BLOCK_BEACON_DEACTIVATE, 0.5F, 0.7F, Sounds.BLOCK_FIRE_EXTINGUISH, 0.35F, 0.6F);
        });
    if (rig != null && !shown.get()) {
      rig.close();
    }
  }

  /** The ritual's live rig at {@code center}, opened on its first fallback frame. */
  private @Nullable InfusionRig rig(PlinthHost active, Loc center, InfusionTint tint, int duration, PlayerRef cause) {
    String key = key(center);
    InfusionRig live = rigs.get(key);
    if (live != null && !live.closed()) {
      return live;
    }
    rigs.values().removeIf(InfusionRig::closed);
    ContentComponent owner = active.component();
    DisplayRig display = owner == null ? null : DisplayRig.open(owner, center, 48D,
        duration + RIG_SPARE_TICKS, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
    InfusionRig opened = display == null ? null : InfusionRig.open(display, tint);
    if (opened != null) {
      rigs.put(key, opened);
    }
    return opened;
  }

  private static String key(Loc center) {
    return (center.world() == null ? "" : String.valueOf(center.world().uid())) + ':' + center.blockX() + ':' + center.blockY()
        + ':' + center.blockZ();
  }

  private static @Nullable Hum hum(InfusionVortex.Phase phase, int elapsed, double progress) {
    return switch (phase) {
      case LIFT -> elapsed % HUM_INTERVAL_TICKS == 1 ? new Hum(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 0.8F) : null;
      case SWIRL -> elapsed % SWELL_INTERVAL_TICKS == 0
          ? new Hum(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, InfusionVortex.swellVolume(progress), InfusionVortex.swellPitch(progress))
          : null;
      case COLLIDE -> elapsed % SHIMMER_INTERVAL_TICKS == 0 ? new Hum(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.8F, 2F) : null;
    };
  }

  private record Hum(Id sound, float volume, float pitch) {
  }
}
