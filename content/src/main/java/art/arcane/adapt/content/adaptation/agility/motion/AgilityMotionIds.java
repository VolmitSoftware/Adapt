package art.arcane.adapt.content.adaptation.agility.motion;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;

/** Agility's kernel, binding, cue, layer and sound ids. */
public final class AgilityMotionIds {
  public static final Id SKILL = Id.adapt("agility");

  public static final Id KERNEL_WALL_JUMP = Id.adapt("agility/wall_jump");
  public static final Id KERNEL_AIR_DASH = Id.adapt("agility/air_dash");
  public static final Id KERNEL_SLIDE = Id.adapt("agility/slide");
  public static final Id KERNEL_LADDER_SLIDE = Id.adapt("agility/ladder_slide");
  public static final Id KERNEL_VAULT = Id.adapt("agility/vault");
  public static final Id KERNEL_KIP_UP = Id.adapt("agility/kip_up");
  public static final Id KERNEL_ROLL = Id.adapt("agility/roll");
  public static final Id KERNEL_SIDESTEP = Id.adapt("agility/sidestep");
  public static final Id KERNEL_SKYRUNNER = Id.adapt("agility/skyrunner");
  public static final Id KERNEL_GRAPPLE = Id.adapt("agility/grapple");
  public static final Id KERNEL_PUSH = Id.adapt("agility/push");
  public static final Id KERNEL_MOUNT_LEAP = Id.adapt("agility/mount_leap");
  public static final Id KERNEL_HANG = Id.adapt("agility/hang");
  public static final Id KERNEL_RUNE_GLIDE = Id.adapt("agility/rune_glide");
  public static final Id KERNEL_WATER_RUN = Id.adapt("agility/water_run");
  public static final Id KERNEL_DRIFT = Id.adapt("agility/drift");
  public static final Id KERNEL_USE_SPEED = Id.adapt("agility/use_speed");
  public static final Id KERNEL_BRIDGE = Id.adapt("agility/bridge");

  public static final Id BIND_WALL_JUMP = Id.adapt("agility/wall_jump");
  public static final Id BIND_SUPER_JUMP = Id.adapt("agility/super_jump");
  public static final Id BIND_AIR_DASH = Id.adapt("agility/air_dash");
  public static final Id BIND_SLIDE = Id.adapt("agility/slide");
  public static final Id BIND_ROLL = Id.adapt("agility/roll");

  public static final Id CUE_WALL_LATCH = Id.adapt("agility/wall_latch");
  public static final Id CUE_WALL_KICK = Id.adapt("agility/wall_kick");
  public static final Id CUE_SUPER_JUMP_CHARGE = Id.adapt("agility/super_jump_charge");
  public static final Id CUE_SUPER_JUMP = Id.adapt("agility/super_jump");
  public static final Id CUE_DASH = Id.adapt("agility/dash");
  public static final Id CUE_SLIDE = Id.adapt("agility/slide");
  public static final Id CUE_LADDER_SLIDE = Id.adapt("agility/ladder_slide");
  public static final Id CUE_VAULT = Id.adapt("agility/vault");
  public static final Id CUE_KIP_UP = Id.adapt("agility/kip_up");
  public static final Id CUE_ROLL = Id.adapt("agility/roll");
  public static final Id CUE_WIND_UP = Id.adapt("agility/wind_up");
  public static final Id CUE_DODGE = Id.adapt("agility/dodge");
  public static final Id CUE_FOOTFALL = Id.adapt("agility/footfall");
  public static final Id CUE_SKY_FOLD = Id.adapt("agility/sky_fold");
  public static final Id CUE_SKY_BEAT = Id.adapt("agility/sky_beat");
  public static final Id CUE_AIR_JUMP = Id.adapt("agility/air_jump");
  public static final Id CUE_GRAPPLE_FIRE = Id.adapt("agility/grapple_fire");
  public static final Id CUE_GRAPPLE_RELEASE = Id.adapt("agility/grapple_release");
  public static final Id CUE_PLATES_SHED = Id.adapt("agility/plates_shed");
  public static final Id CUE_FEARLESS_ROLL = Id.adapt("agility/fearless_roll");
  public static final Id CUE_WIND_IGNITE = Id.adapt("agility/wind_ignite");
  public static final Id CUE_WIND_DOWN = Id.adapt("agility/wind_down");
  public static final Id CUE_WIND_STRAPS = Id.adapt("agility/wind_straps");

  public static final Id LAYER_WIND_PLATES = LayerLook.declare(Id.adapt("agility/wind_plates"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0));
  public static final Id LAYER_LIMP = LayerLook.declare(Id.adapt("agility/limp"), LayerLook.NONE);
  public static final Id LAYER_SHRED = LayerLook.declare(Id.adapt("agility/shred"), LayerLook.NONE);
  public static final Id LAYER_BACK_SHIELD = LayerLook.declare(Id.adapt("agility/back_shield"), LayerLook.item(LayerLook.Anchor.BACK));

  public static final Id SOUND_HOOK_FIRE = Id.adapt("agility.hook_fire");
  public static final Id SOUND_HOOK_REEL = Id.adapt("agility.hook_reel");
  public static final Id SOUND_SLIDE = Id.adapt("agility.slide");

  private AgilityMotionIds() {
  }
}
