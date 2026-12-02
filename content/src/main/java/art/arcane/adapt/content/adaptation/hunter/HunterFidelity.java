package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.client.AdaptClientApi;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Hunter's cue, kernel, layer and block ids, and the port calls its abilities share on a modded server. */
public final class HunterFidelity {
  public static final Id SKILL = Id.adapt("hunter");
  public static final String MARKS = "adapt:hunter";
  public static final Rgb BLOOD = new Rgb(150, 20, 24);
  public static final Rgb FOCUS = new Rgb(230, 70, 40);

  public static final Id CUE_ADRENALINE = cue("adrenaline");
  public static final Id CUE_REGEN = cue("regen");
  public static final Id CUE_JUMP_BOOST = cue("jump_boost");
  public static final Id CUE_LUCK = cue("luck");
  public static final Id CUE_RESISTANCE = cue("resistance");
  public static final Id CUE_SPEED_BURST = cue("speed_burst");
  public static final Id CUE_TROPHY_POP = cue("trophy_pop");
  public static final Id CUE_BIG_GAME = cue("big_game");
  public static final Id CUE_BLOOD_DECAL = cue("blood_decal");
  public static final Id CUE_SNARE_SNAP = cue("snare_snap");
  public static final Id CUE_STARTLE_LEAP = cue("startle_leap");
  public static final Id CUE_SHARK_BURST = cue("shark_burst");
  public static final Id CUE_TRAIL_LUNGE = cue("trail_lunge");
  public static final Id CUE_BLEEDING_KIN = cue("bleeding_kin");
  public static final Id CUE_BLOOD_IN_THE_WATER = cue("blood_in_the_water");
  public static final Id CUE_CORNERED_QUARRY = cue("cornered_quarry");
  public static final Id CUE_PEARL_SNARE = cue("pearl_snare");
  public static final Id CUE_REFLEX_SWIG = cue("reflex_swig");
  public static final Id CUE_SWARM_CALL = cue("swarm_call");
  public static final Id CUE_TROPHY_TREATS = cue("trophy_treats");
  public static final Id CUE_CALLED_SHOT = cue("called_shot");
  public static final Id CUE_PACK_HUNT = cue("pack_hunt");
  public static final Id CUE_ADRENALINE_PULSE = cue("adrenaline_pulse");
  public static final Id CUE_VEIL = cue("veil");
  public static final Id CUE_LUCK_CHARM = cue("luck_charm");
  public static final Id CUE_STRENGTH = cue("strength");
  public static final Id CUE_FRENZY = cue("frenzy");
  public static final Id CUE_FOCUS_LOCK = cue("focus_lock");
  public static final Id CUE_APEX_KILL = cue("apex_kill");
  public static final Id CUE_DROP_CATCH = cue("drop_catch");
  public static final Id CUE_ADRENALINE_KILL = cue("adrenaline_kill");
  public static final Id CUE_BIG_GAME_FALL = cue("big_game_fall");
  public static final Id CUE_DROP_HAUL = cue("drop_haul");
  public static final Id CUE_PRECISE_MARK = cue("precise_mark");
  public static final Id CUE_HEAD_TROPHY = cue("head_trophy");
  public static final Id CUE_SNARE_SET = cue("snare_set");
  public static final Id CUE_SNARE_BIND = cue("snare_bind");
  public static final Id CUE_SNARE_BREAK = cue("snare_break");

  public static final Id KERNEL_SPEED_BURST = Id.adapt("hunter/speed_burst");
  public static final Id KERNEL_STARTLE_LEAP = Id.adapt("hunter/startle_leap");
  public static final Id KERNEL_SHARK_BURST = Id.adapt("hunter/shark_burst");
  public static final Id KERNEL_TRAIL_LUNGE = Id.adapt("hunter/trail_lunge");

  public static final Id LAYER_EMBER_AURA = LayerLook.declare(layer("ember_aura"), LayerLook.aura(0xFF7A2A));
  public static final Id LAYER_PACK_AURA = LayerLook.declare(layer("pack_aura"), LayerLook.aura(0xB01818));
  public static final Id LAYER_INSTINCT_AURA = LayerLook.declare(layer("instinct_aura"), LayerLook.aura(0x7FFFD4));
  public static final Id LAYER_SCENT = LayerLook.declare(layer("scent"), LayerLook.aura(0x8CBE5A));
  public static final Id LAYER_STONE_FLECKS = LayerLook.declare(layer("stone_flecks"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0));
  public static final Id LAYER_BLEED = LayerLook.declare(layer("bleed"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id LAYER_SNARE_CAGE = LayerLook.declare(layer("snare_cage"), LayerLook.tint(Id.minecraft("cobweb"), 0xE0FFFFFF));

  private static final Map<String, Long> SCREEN_UNTIL = new ConcurrentHashMap<>();

  public static final FlyInSpec PICKUP = new FlyInSpec(1, 8, 0.6D, null);
  public static final Id SOUND_SNARE_SNAP = Id.adapt("hunter.snare_snap");

  /** The snare: {@code sprung} 0 open, 1 shut; {@code baited} 1 with bait in the jaws; {@code ember} 1 on nether ground. */
  public static final CustomBlock.Definition<CustomBlock.Plain> SNARE = CustomBlock
      .builder(AdaptIds.Blocks.SNARE, Id.minecraft("tripwire"))
      .faceAttached()
      .noCollision()
      .state("sprung", 2)
      .state("baited", 2)
      .state("ember", 2)
      .build();

  private HunterFidelity() {
  }

  private static Id cue(String name) {
    return Id.adapt("hunter/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("hunter/" + name);
  }

  /** Draws the item flying from {@code from} to {@code to}; false where no client draws it. */
  public static boolean flyTo(@Nullable ItemRef item, Loc from, EntityRef to) {
    FlyInPort port = FlyInPort.current();
    return item != null && !item.isEmpty() && port.available() && port.fly(item, from, to, PICKUP);
  }

  /** Outlines {@code target} for {@code viewer} alone; false where the viewer's client draws no marks. */
  public static boolean outline(PlayerRef viewer, String key, EntityRef target, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer)
        && marks.entity(MARKS, key, viewer, target, MarkStyle.outline(color).seenThroughWalls(), ticks);
  }

  /**
   * The focus reticle on the ramp target, tighter and brighter as {@code stacks} near {@code cap}. A new target
   * replaces the old reticle. False where the viewer's client draws no marks.
   */
  public static boolean reticle(PlayerRef viewer, EntityRef target, int stacks, int cap, long decayMillis) {
    MarkPort marks = MarkPort.current();
    if (!marks.renders(viewer)) {
      return false;
    }
    float share = cap <= 0 ? 1.0F : Math.min(1.0F, Math.max(0, stacks) / (float) cap);
    MarkStyle style = new MarkStyle(FOCUS, 0.35F + 0.65F * share, 1.0F + 3.0F * share, false, true);
    return marks.entity(MARKS, "focus", viewer, target, style, (int) Math.max(1L, decayMillis / 50L));
  }

  /** Plays a screen effect for the player; false where the client draws none. */
  public static boolean screen(PlayerRef viewer, ScreenFx effect) {
    ScreenPort screens = ScreenPort.current();
    return screens.renders(viewer) && screens.play(viewer, effect);
  }

  /**
   * Plays a screen effect unless the same effect is still showing for the player, so a repeat trigger never restarts
   * its fade; false where the client draws none.
   */
  public static boolean sustain(PlayerRef viewer, ScreenFx effect) {
    long now = System.currentTimeMillis();
    String key = viewer.uuid() + "/" + effect.effect();
    Long until = SCREEN_UNTIL.get(key);
    if (until != null && until > now) {
      return true;
    }
    if (!screen(viewer, effect)) {
      return false;
    }
    if (SCREEN_UNTIL.size() > 256) {
      SCREEN_UNTIL.values().removeIf((Long end) -> end <= now);
    }
    int ticks = Math.max(0, effect.fadeInTicks()) + Math.max(0, effect.holdTicks()) + Math.max(0, effect.fadeOutTicks());
    SCREEN_UNTIL.put(key, now + ticks * 50L);
    return true;
  }

  /** Shows a layer on the entity for {@code ticks}; false where layers do not exist. */
  public static boolean layer(EntityRef entity, Id layer, int value, Rgb tint, int ticks) {
    LayerPort layers = LayerPort.current();
    return layers.available() && layers.show(entity, LayerSpec.of(layer).value(value).tint(tint).forTicks(ticks));
  }

  /** Whether declared blocks, items and effects are registered game content on this server. */
  public static boolean registered() {
    return Declarations.registered();
  }

  /** Whether the player's own client runs Hunter's kernels. */
  public static boolean predicts(PlayerRef player) {
    return MotionLedger.port().available() && AdaptClientApi.renders(player, ClientFeature.MOTION);
  }

  /**
   * Arms the kernel once with {@code scalars} at {@code level}, so the client fires it on its next tick; false where
   * the client does not predict movement and the caller pushes as before.
   */
  public static boolean arm(PlayerRef player, Id kernel, int level, Map<String, Double> scalars) {
    if (!predicts(player) || level <= 0) {
      return false;
    }
    MotionPort motion = MotionLedger.port();
    motion.grant(player, kernel, new MotionTuning(level, scalars));
    motion.charge(player, kernel, 1, 0);
    return true;
  }
}
