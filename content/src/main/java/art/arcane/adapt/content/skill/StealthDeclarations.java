package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.stealth.upgraded.SmokePellet;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Stealth declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class StealthDeclarations {
  public static final Id SKILL = Id.adapt("stealth");

  public static final Binding SHADOW_DECOY = bind("shadow_decoy", VanillaAction.SNEAK, Gesture.RELEASE,
      Id.adapt("stealth/shadow_decoy"), Id.adapt("stealth/upgrade/phantom_decoy"),
      BindingOwners.pair("stealth", "seaborne", AbilitySlot.THIRD), BindingOwners.pair("stealth", "ranged", AbilitySlot.FIRST),
      BindingOwners.pair("stealth", "golemancy", AbilitySlot.FIRST), BindingOwners.pair("stealth", "excavation", AbilitySlot.SECOND),
      BindingOwners.pair("stealth", "chronos", AbilitySlot.SECOND), BindingOwners.pair("stealth", "herbalism", AbilitySlot.SECOND));
  public static final Binding SMOKE_PELLET = bind("smoke_pellet", VanillaAction.SNEAK, Gesture.PRESS,
      Id.adapt("stealth/smoke_pellet"), BindingOwners.pair("stealth", "excavation", AbilitySlot.FIRST),
      BindingOwners.pair("stealth", "nether", AbilitySlot.FIRST), BindingOwners.pair("stealth", "blocking", AbilitySlot.SECOND),
      BindingOwners.pair("stealth", "architect", AbilitySlot.FIRST), BindingOwners.pair("stealth", "brewing", AbilitySlot.SECOND),
      BindingOwners.pair("stealth", "tragoul", AbilitySlot.THIRD));
  public static final Binding DECOY_SWAP = bind("decoy_swap", VanillaAction.SNEAK, Gesture.DOUBLE_TAP,
      Id.adapt("stealth/decoy_swap"), Id.adapt("stealth/upgrade/phantom_decoy"),
      BindingOwners.pair("stealth", "golemancy", AbilitySlot.FIRST));
  public static final Binding SNEAK_STEP = bind("sneak_step", VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("stealth/speed"));
  public static final Binding LOW_GLIDE = bind("low_glide", VanillaAction.SNEAK, Gesture.PRESS,
      BindingOwners.pair("stealth", "kinetics", AbilitySlot.FIRST));
  public static final Binding SHADOW_STEP = bind("shadow_step", VanillaAction.USE, Gesture.PRESS,
      BindingOwners.pair("stealth", "rift", AbilitySlot.FIRST));
  public static final Binding PACK_SWAP = bind("pack_swap", VanillaAction.SWAP_HANDS, Gesture.PRESS,
      BindingOwners.pair("stealth", "taming", AbilitySlot.SECOND));

  public static final Id STEP_KERNEL = AdaptIds.Kernels.STEALTH_SNEAK_STEP;
  public static final Id GLIDE_KERNEL = Id.adapt("stealth/low_glide");
  public static final Id BLINK_KERNEL = Id.adapt("stealth/blink");

  public static final CustomEffect.Definition VEIL = CustomEffect.builder(AdaptIds.Effects.VEIL,
      Id.minecraft("invisibility")).category(EffectCategory.BENEFICIAL).color(new Rgb(38, 32, 58)).build();
  public static final CustomEffect.Definition DARK_SIGHT = CustomEffect.builder(AdaptIds.Effects.DARK_SIGHT,
      Id.minecraft("night_vision")).category(EffectCategory.BENEFICIAL).color(new Rgb(74, 66, 128)).build();
  public static final CustomBlock.Definition<CustomBlock.Plain> SMOKE_WALL = CustomBlock.builder(
      AdaptIds.Blocks.SMOKE_WALL, Id.minecraft("tinted_glass")).temporary().unbreakableByOthers()
      .state("phase", 4).build();

  private static final String[] CUES = {
      "low_glide", "snatch", "ghost_shatter", "umbral_trail", "trap_ripple",
      "ender_shimmer", "ambush_cleave", "decoy_counter", "decoy_draw", "decoy_shield", "decoy_thorns", "coated",
      "sonar", "plate_lock", "echo_shard", "curtain", "scarecrow_pulse", "rewind_trail", "pearl_rift", "glint_trail",
      "cooling", "compress", "pry", "pilfer", "rift_pull", "silent_rise", "riposte_slash", "stasis_dome",
      "ender_orbit", "relic_pilfer", "pattern_lift", "pattern_refund", "snare_open", "grounded_brace", "felt_echo",
      "felt_pips", "pounce", "lunge_smear", "coated_drip"};
  private static final String[] CODED_CUES = {
      "swap", "swap_land", "shadow_step", "veil_enter", "veil_break", "decoy_split", "decoy_dissolve", "assassinate",
      "pellet_burst", "umbral_recovery", "umbral_blood", "crouched_ember", "den_meal", "quiet_recovery",
      "sneak_rations", "umbral_refill", "growth", "held_breath", "backstab", "silent_five", "stare_ward", "ghost_break",
      "ghost_charged", "ghost_gather", "decoy_flinch", "decoy_lure", "owner_trail", "sight_open", "sight_close",
      "snatch_radius", "snatch_haul", "sneak_start", "death_mark_burn", "umbral_enter", "snatch_glint",
      "golem_wrap", "lava_cool", "enchant_lift", "golem_stow", "pearl_land", "pin_pick", "disassemble",
      "running_snatch", "decoy_reflect", "guard_discharge", "decoy_scorch", "mound_pack", "mound_crumble", "smoke_cloud", "smoke_trail"};

  private StealthDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(SmokePellet.ITEM);
    for (Binding binding : List.of(SHADOW_DECOY, SMOKE_PELLET, DECOY_SWAP, SNEAK_STEP, LOW_GLIDE, SHADOW_STEP,
        PACK_SWAP)) {
      declarations.binding(binding);
    }
    declarations.motion(STEP_KERNEL, StealthKernels.sneakStep());
    declarations.motion(GLIDE_KERNEL, StealthKernels.lowGlide());
    declarations.motion(BLINK_KERNEL, StealthKernels.blink());
    for (String cue : CUES) {
      declarations.cue(cue(cue), CueSource.data());
    }
    for (String cue : CODED_CUES) {
      declarations.cue(cue(cue), CueSource.renderer());
    }
    declarations.cue(AdaptIds.Cues.STEALTH_SHADOW_RIPOSTE, CueSource.data());
    declarations.cue(AdaptIds.Cues.STEALTH_VOID_STEP, CueSource.data());
    declarations.effect(VEIL);
    declarations.effect(DARK_SIGHT);
    declarations.block(SMOKE_WALL);
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.SHADOW_DECOY, EntityKind.DECOY,
        Id.minecraft("armor_stand")));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.SMOKE, EntityKind.FIELD,
        Id.minecraft("area_effect_cloud")));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.THROWN_PELLET, EntityKind.THROWN_ITEM,
        Id.minecraft("snowball")));
    declarations.palette(new SkillPalette(SKILL, List.of(
        swap("soul", AdaptParticles.SHADE.type()),
        swap("squid_ink", AdaptParticles.INK.type()),
        swap("smoke", AdaptParticles.SHADE.type()),
        swap("portal", AdaptParticles.UMBRA_WISP.type()),
        swap("reverse_portal", AdaptParticles.UMBRA_WISP.type()),
        swap("sculk_soul", AdaptParticles.UMBRA_WISP.type()))));
  }

  /** The cue {@code adapt:stealth/<name>}. */
  public static Id cue(String name) {
    return Id.adapt("stealth/" + name);
  }

  private static SkillPalette.Swap swap(String vanilla, Id particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), particle, null);
  }

  private static Binding bind(String name, VanillaAction action, Gesture gesture, Id... owners) {
    Binding.Builder binding = Binding.builder(Id.adapt("stealth/" + name), action).category(SKILL).gesture(gesture)
        .nameKey("adapt.key." + name);
    for (Id owner : owners) {
      binding.owner(owner);
    }
    return binding.build();
  }
}
