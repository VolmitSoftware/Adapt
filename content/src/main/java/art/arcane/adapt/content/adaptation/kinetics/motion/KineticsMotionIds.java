package art.arcane.adapt.content.adaptation.kinetics.motion;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;

/** Kinetics' kernel, binding, cue, layer and sound ids. */
public final class KineticsMotionIds {
  public static final Id SKILL = Id.adapt("kinetics");

  public static final Id KERNEL_MOON_HOP = Id.adapt("kinetics/moon_hop");
  public static final Id KERNEL_SKATE = Id.adapt("kinetics/skate");
  public static final Id KERNEL_MOUNT_LUNGE = Id.adapt("kinetics/mount_lunge");
  public static final Id KERNEL_METEOR = Id.adapt("kinetics/meteor");
  public static final Id KERNEL_LUNGE = Id.adapt("kinetics/lunge");
  public static final Id KERNEL_CHARGE_REPORT = Id.adapt("kinetics/charge_report");

  public static final Id CUE_MOON_HOP = Id.adapt("kinetics/moon_hop");
  public static final Id CUE_BOUNCE = Id.adapt("kinetics/bounce");
  public static final Id CUE_CUSHION = Id.adapt("kinetics/cushion");
  public static final Id CUE_SKATE = Id.adapt("kinetics/skate");
  public static final Id CUE_SKATE_BRAKE = Id.adapt("kinetics/skate_brake");
  public static final Id CUE_DIVE = Id.adapt("kinetics/dive");
  public static final Id CUE_HANG = Id.adapt("kinetics/hang");
  public static final Id CUE_MASS_SHIFT = Id.adapt("kinetics/mass_shift");
  public static final Id CUE_PLANTED = Id.adapt("kinetics/planted");
  public static final Id CUE_METEOR = Id.adapt("kinetics/meteor");
  public static final Id CUE_WINDBURST = Id.adapt("kinetics/windburst");
  public static final Id CUE_BRACE = Id.adapt("kinetics/brace");
  public static final Id CUE_SPRING = Id.adapt("kinetics/spring");
  public static final Id CUE_REACH_ARC = Id.adapt("kinetics/reach_arc");
  public static final Id CUE_CHARGE = Id.adapt("kinetics/charge");
  public static final Id CUE_LUNGE = Id.adapt("kinetics/lunge");
  public static final Id CUE_CONDUCTOR_SURGE = Id.adapt("kinetics/conductor_surge");
  public static final Id CUE_HOOF_IMPACT = Id.adapt("kinetics/hoof_impact");
  public static final Id CUE_DEAD_ZONE = Id.adapt("kinetics/dead_zone");
  public static final Id CUE_COMET = Id.adapt("kinetics/comet");
  public static final Id CUE_IMPACT = Id.adapt("kinetics/impact");
  public static final Id CUE_GLINT = Id.adapt("kinetics/glint");
  public static final Id CUE_RIPOSTE = Id.adapt("kinetics/riposte");
  public static final Id CUE_MOUNT_SURGE = Id.adapt("kinetics/mount_surge");
  public static final Id CUE_FRAME_SHOVE = Id.adapt("kinetics/frame_shove");
  public static final Id CUE_PIKEMAN_SHOVE = Id.adapt("kinetics/pikeman_shove");

  public static final Id CUE_SHRED = Id.adapt("kinetics/shred");

  public static final Id LAYER_SHRED = LayerLook.declare(Id.adapt("kinetics/shred"), LayerLook.ARMOR_CRACK);
  public static final Id LAYER_PIN = LayerLook.declare(Id.adapt("kinetics/pin"), LayerLook.NONE);
  public static final Id LAYER_SPRING = LayerLook.declare(Id.adapt("kinetics/spring"), LayerLook.NONE);
  public static final Id LAYER_COILS = LayerLook.declare(Id.adapt("kinetics/coils"), LayerLook.pips(0x9FE8FF));
  public static final Id LAYER_STONE_SKIN = LayerLook.declare(Id.adapt("kinetics/stone_skin"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0));

  public static final Id SOUND_WIND_LOOP = Id.adapt("kinetics.wind_loop");
  public static final Id SOUND_RUBBER_THUD = Id.adapt("kinetics.rubber_thud");
  public static final Id SOUND_CHAIN_TENSION = Id.adapt("kinetics.chain_tension");

  private KineticsMotionIds() {
  }
}
