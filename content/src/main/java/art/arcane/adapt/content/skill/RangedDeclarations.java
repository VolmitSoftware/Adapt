package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.item.BoundSnowBall;
import art.arcane.adapt.content.adaptation.ranged.upgraded.RicochetArrow;
import art.arcane.adapt.content.adaptation.ranged.upgraded.SnareArrow;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Quiver;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedKernels;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Ranged declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class RangedDeclarations {
  private static final List<Id> DATA_CUES = List.of(RangedFidelity.CUE_HUNTERS_WEB);
  private static final List<Id> RENDERER_CUES = List.of(RangedFidelity.CUE_FORCE_WAKE, RangedFidelity.CUE_FORCE_HIT,
      RangedFidelity.CUE_PIERCING, RangedFidelity.CUE_LUNGE_SHOT, RangedFidelity.CUE_WEB_SPLAT,
      RangedFidelity.CUE_TRAJECTORY_SIGHT, RangedFidelity.CUE_FLOATERS, RangedFidelity.CUE_PIN_TETHER,
      RangedFidelity.CUE_RICOCHET, RangedFidelity.CUE_FETCH, RangedFidelity.CUE_STORMSHOT,
      RangedFidelity.CUE_STORMSHOT_HIT, RangedFidelity.CUE_RECOIL_HOP, RangedFidelity.CUE_KICK_SHOT,
      RangedFidelity.CUE_CLEAVING_SHOT, RangedFidelity.CUE_DISENCHANTING_SHOT, RangedFidelity.CUE_LADDER_ARROW,
      RangedFidelity.CUE_PAVISE_ARCHER, RangedFidelity.CUE_POLLEN_ARROW, RangedFidelity.CUE_SHATTERING_SHOT,
      RangedFidelity.CUE_AIR_DRAW, RangedFidelity.CUE_REPLAYED_SHOT, RangedFidelity.CUE_ARROW_PEARL,
      RangedFidelity.CUE_ANCHOR_SHOT, RangedFidelity.CUE_HEAVY_RELEASE, RangedFidelity.CUE_HEAVY_THUNK,
      RangedFidelity.CUE_HEARTSEEKER_RELEASE, RangedFidelity.CUE_HEARTSEEKER_HIT, RangedFidelity.CUE_SEEKER_LOCK,
      RangedFidelity.CUE_SEEKER_PASS, RangedFidelity.CUE_SEEKER_SNUFF, RangedFidelity.CUE_PIERCE_STREAK,
      RangedFidelity.CUE_PIN_DRAG, RangedFidelity.CUE_SIGHT_DRAW, RangedFidelity.CUE_SIGHT_LOOSE,
      RangedFidelity.CUE_SIGHT_KILL, RangedFidelity.CUE_SIGHT_LOCK, RangedFidelity.CUE_WEB_ROT,
      RangedFidelity.CUE_WEB_BIND, RangedFidelity.CUE_WEB_CUT);
  public static final Binding BIND_TRAJECTORY_SIGHT = Binding.builder(Id.adapt("ranged/trajectory_sight"), VanillaAction.SNEAK)
      .category(RangedFidelity.SKILL).gesture(Gesture.HOLD).owner(Id.adapt("ranged/trajectory_sight")).build();

  private RangedDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(Quiver.ITEM);
    declarations.item(SnareArrow.ITEM);
    declarations.item(RicochetArrow.ITEM);
    declarations.item(BoundSnowBall.ITEM);
    RangedPairCues.declare(declarations);
    style(declarations, AdaptIds.EntityStyles.RICOCHET_BOLT, EntityKind.BOLT, "arrow");
    style(declarations, AdaptIds.EntityStyles.SNARE_BOLT, EntityKind.BOLT, "arrow");
    style(declarations, AdaptIds.EntityStyles.WEB_CAGE, EntityKind.HOLD_ANCHOR, "armor_stand");
    style(declarations, AdaptIds.EntityStyles.THROWN_WEB, EntityKind.THROWN_ITEM, "snowball");
    style(declarations, RangedFidelity.STYLE_ECHO_BOLT, EntityKind.BOLT, "spectral_arrow");
    style(declarations, RangedFidelity.STYLE_BONE_BOLT, EntityKind.BOLT, "arrow");
    style(declarations, RangedFidelity.STYLE_FLAME_BOLT, EntityKind.BOLT, "arrow");

    declarations.sound(new SoundDefinition(RangedFidelity.SOUND_HEAVY_THUNK, Id.minecraft("entity.arrow.hit")));
    declarations.sound(new SoundDefinition(RangedFidelity.SOUND_RECOVER, Id.minecraft("item.armor.equip_leather")));

    declarations.effect(CustomEffect.builder(AdaptIds.Effects.SINKING, Id.minecraft("slowness"))
        .category(EffectCategory.HARMFUL)
        .color(new Rgb(40, 70, 120))
        .build());

    for (Id cue : DATA_CUES) {
      declarations.cue(cue, CueSource.data());
    }
    for (Id cue : RENDERER_CUES) {
      declarations.cue(cue, CueSource.renderer());
    }

    release(declarations, RangedFidelity.KERNEL_LUNGE_SHOT, Gesture.RELEASE, Id.adapt("ranged/lunge_shot"));
    release(declarations, RangedFidelity.KERNEL_RECOIL_HOP, Gesture.RELEASE,
        BindingOwners.pair("ranged", "kinetics", AbilitySlot.SECOND));
    release(declarations, RangedFidelity.KERNEL_KICK_SHOT, Gesture.RELEASE,
        BindingOwners.pair("ranged", "agility", AbilitySlot.SECOND));
    release(declarations, RangedFidelity.KERNEL_AIR_DRAW, Gesture.HOLD,
        BindingOwners.pair("ranged", "agility", AbilitySlot.FIRST));
    declarations.binding(BIND_TRAJECTORY_SIGHT);
    declarations.motion(RangedFidelity.KERNEL_LUNGE_SHOT, RangedKernels.recoil(RangedFidelity.KERNEL_LUNGE_SHOT,
        0.6D, 0.1D, false, 10, RangedFidelity.CUE_LUNGE_SHOT));
    declarations.motion(RangedFidelity.KERNEL_KICK_SHOT, RangedKernels.recoil(RangedFidelity.KERNEL_KICK_SHOT,
        0.7D, 0.35D, true, 10, RangedFidelity.CUE_KICK_SHOT));
    declarations.motion(RangedFidelity.KERNEL_RECOIL_HOP, RangedKernels.hop(RangedFidelity.KERNEL_RECOIL_HOP,
        0.9D, 0.8D, 20, RangedFidelity.CUE_RECOIL_HOP));
    declarations.motion(RangedFidelity.KERNEL_AIR_DRAW, RangedKernels.airDraw(RangedFidelity.KERNEL_AIR_DRAW,
        0.35D, 0.25D, 40));

    declarations.palette(new SkillPalette(RangedFidelity.SKILL, List.of(
        swap("crit", "fletch", null),
        swap("cloud", "arrow_wake", null),
        swap("white_ash", "web_strand", null),
        swap("electric_spark", "shock_arc", null),
        swap("damage_indicator", "fletch", new Rgb(170, 60, 40)))));
  }

  private static void style(Declarations declarations, Id id, EntityKind kind, String fallback) {
    declarations.entityStyle(new EntityStyle(id, kind, Id.minecraft(fallback)));
  }

  private static void release(Declarations declarations, Id id, Gesture gesture, Id owner) {
    declarations.binding(Binding.builder(id, VanillaAction.USE).category(RangedFidelity.SKILL).gesture(gesture)
        .owner(owner).build());
  }

  private static SkillPalette.Swap swap(String vanilla, String particle, Rgb tint) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), Id.adapt(particle), tint);
  }
}
