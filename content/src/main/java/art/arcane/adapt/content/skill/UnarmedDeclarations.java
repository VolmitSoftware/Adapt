package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.KeyDefault;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Unarmed declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class UnarmedDeclarations {
  public static final Id SKILL = Id.adapt("unarmed");

  public static final Binding BATTERING_ARM = bind("battering_arm", VanillaAction.USE, Gesture.PRESS,
      Id.adapt("unarmed/battering_charge"));
  public static final Binding CLAP = bind("clap", VanillaAction.ATTACK, Gesture.PRESS,
      Id.adapt("unarmed/shockwave_clap"), BindingOwners.pair("unarmed", "blocking", AbilitySlot.SECOND),
      BindingOwners.pair("unarmed", "stealth", AbilitySlot.THIRD), BindingOwners.pair("unarmed", "tragoul", AbilitySlot.THIRD),
      BindingOwners.pair("unarmed", "seaborne", AbilitySlot.SECOND), BindingOwners.pair("unarmed", "brewing", AbilitySlot.THIRD),
      BindingOwners.pair("unarmed", "kinetics", AbilitySlot.FIRST), BindingOwners.pair("unarmed", "excavation", AbilitySlot.FIRST),
      BindingOwners.pair("unarmed", "axes", AbilitySlot.THIRD));
  public static final Binding GRAPPLE = Binding.builder(Id.adapt("unarmed/grapple"), KeyDefault.of("key.keyboard.g"))
      .category(SKILL).gesture(Gesture.HOLD).nameKey("adapt.key.grapple").owner(Id.adapt("unarmed/grapple"))
      .owner(Id.adapt("unarmed/upgrade/seismic_throw")).build();
  public static final Binding GOLEM_TOSS = bind("golem_toss", VanillaAction.USE, Gesture.PRESS,
      BindingOwners.pair("unarmed", "golemancy", AbilitySlot.THIRD));
  public static final Binding IRON_GUARD = bind("iron_guard", VanillaAction.USE, Gesture.HOLD,
      BindingOwners.pair("unarmed", "blocking", AbilitySlot.FIRST));
  public static final Binding MEDITATE = bind("meditate", VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("unarmed/meditation"));

  public static final Id LUNGE = Id.adapt("unarmed/battering_lunge");
  public static final Id SLAM = Id.adapt("unarmed/falling_slam");
  public static final Id REBOUND = Id.adapt("unarmed/rebound");
  public static final Id VAULT = Id.adapt("unarmed/grapple_vault");
  public static final Id BLINK = Id.adapt("unarmed/blink_charge");

  public static final CustomEffect.Definition HAMSTRUNG = CustomEffect.builder(AdaptIds.Effects.HAMSTRUNG,
      Id.minecraft("slowness")).category(EffectCategory.HARMFUL).color(new Rgb(122, 74, 52)).build();
  public static final CustomEffect.Definition SILENCED = CustomEffect.builder(AdaptIds.Effects.SILENCED,
      Id.minecraft("weakness")).category(EffectCategory.HARMFUL).color(new Rgb(52, 46, 92)).build();
  public static final CustomBlock.Definition<CustomBlock.Plain> SNARE_WEB = CustomBlock.builder(
      AdaptIds.Blocks.SNARE_WEB, Id.minecraft("cobweb")).temporary().noCollision().state("phase", 3).build();

  private static final String[] CUES = {
      "sucker_punch", "knockout", "combo", "combo_drop", "glass_shards", "shard_ring", "padded_crack", "iron_fists",
      "stage_spark", "chisel_chip", "breakdown", "quarry_dust", "sift", "smother", "haymaker", "echo", "flint",
      "nerve", "low_tackle", "rebound", "grab", "strain", "hurl", "golem_toss", "drowning", "hung", "planted",
      "tag_team_catch", "tag_team", "living_arrow", "living_pierce", "clap", "battering", "gust", "tidal",
      "smoke_clap", "plague_tendril", "shield_crack", "meditation", "meditation_break", "second_wind", "chi_inhale",
      "guarded_still", "quiet_hours", "still_water", "mindful", "quiet_room", "chi_thread", "pack_second_wind",
      "banked", "box", "brace", "catch", "catch_blade", "pound_mark", "punt_gate", "pocket_rift", "sonar",
      "pack_call", "pack_tether", "blink", "finisher", "iron_parry", "pickpocket", "stolen_hatchet", "stolen_tonic",
      "stripping", "unwritten", "grip_glyph", "lore_glyphs", "grave_spray", "breath_taken", "field_snack",
      "hand_to_hilt", "battering_impact", "battering_ring", "battering_prime", "battering_fizzle", "battering_trail",
      "disarm_spin", "disarm", "armored_glance", "meditation_settle", "power_hit", "power_kill", "pressure_strike",
      "pressure_weaken", "clap_impact", "clap_fizzle", "titan_burst", "execute_edge", "golem_impact", "vault_push",
      "wall_crack"};

  private UnarmedDeclarations() {
  }

  public static void declare(Declarations declarations) {
    for (Binding binding : List.of(BATTERING_ARM, CLAP, GRAPPLE, GOLEM_TOSS, IRON_GUARD,
        MEDITATE)) {
      declarations.binding(binding);
    }
    declarations.motion(LUNGE, UnarmedKernels.lunge(BATTERING_ARM.id()));
    declarations.motion(SLAM, UnarmedKernels.slam());
    declarations.motion(REBOUND, UnarmedKernels.armed(-1.0D, 0.55D));
    declarations.motion(VAULT, UnarmedKernels.armed(-1.0D, 0.5D));
    declarations.motion(BLINK, UnarmedKernels.blink());
    for (String cue : CUES) {
      declarations.cue(cue(cue), CueSource.renderer());
    }
    declarations.cue(AdaptIds.Cues.UNARMED_IRON_GUARD, CueSource.renderer());
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.UNARMED_KNOCKOUT, Id.minecraft("entity.player.attack.crit")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.UNARMED_CATCH_SNAP, Id.minecraft("entity.item.pickup")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.UNARMED_PACK_CALL, Id.minecraft("entity.wolf.howl")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.UNARMED_PACK_POUNCE, Id.minecraft("entity.wolf.growl")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.UNARMED_PIERCE, Id.minecraft("entity.arrow.hit")));
    declarations.effect(HAMSTRUNG);
    declarations.effect(SILENCED);
    declarations.block(SNARE_WEB);
    declarations.palette(new SkillPalette(SKILL, List.of(
        swap("crit", AdaptParticles.KNUCKLE_SPARK.type()),
        swap("electric_spark", AdaptParticles.SHOCK_ARC.type()),
        swap("end_rod", AdaptParticles.CHI.type()),
        swap("wax_on", AdaptParticles.KNUCKLE_SPARK.type()))));
  }

  /** The cue {@code adapt:unarmed/<name>}. */
  public static Id cue(String name) {
    return Id.adapt("unarmed/" + name);
  }

  private static SkillPalette.Swap swap(String vanilla, Id particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), particle, null);
  }

  private static Binding bind(String name, VanillaAction action, Gesture gesture, Id... owners) {
    Binding.Builder binding = Binding.builder(Id.adapt("unarmed/" + name), action).category(SKILL).gesture(gesture)
        .nameKey("adapt.key." + name);
    for (Id owner : owners) {
      binding.owner(owner);
    }
    return binding.build();
  }
}
