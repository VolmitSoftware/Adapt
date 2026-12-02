package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.adaptation.hunter.upgraded.TrackersCompass;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterKernels;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.pairs.hunter.BloodedVial;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Hunter declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class HunterDeclarations {
  private static final List<Id> CODED_CUES = List.of(HunterFidelity.CUE_ADRENALINE, HunterFidelity.CUE_REGEN,
      HunterFidelity.CUE_JUMP_BOOST, HunterFidelity.CUE_LUCK, HunterFidelity.CUE_RESISTANCE,
      HunterFidelity.CUE_SPEED_BURST, HunterFidelity.CUE_TROPHY_POP, HunterFidelity.CUE_BIG_GAME,
      HunterFidelity.CUE_SNARE_SNAP, HunterFidelity.CUE_STARTLE_LEAP,
      HunterFidelity.CUE_SHARK_BURST, HunterFidelity.CUE_TRAIL_LUNGE, HunterFidelity.CUE_BLEEDING_KIN,
      HunterFidelity.CUE_BLOOD_IN_THE_WATER, HunterFidelity.CUE_CORNERED_QUARRY, HunterFidelity.CUE_PEARL_SNARE,
      HunterFidelity.CUE_REFLEX_SWIG, HunterFidelity.CUE_SWARM_CALL, HunterFidelity.CUE_TROPHY_TREATS,
      HunterFidelity.CUE_CALLED_SHOT, HunterFidelity.CUE_PACK_HUNT, HunterFidelity.CUE_ADRENALINE_PULSE,
      HunterFidelity.CUE_VEIL, HunterFidelity.CUE_LUCK_CHARM, HunterFidelity.CUE_STRENGTH, HunterFidelity.CUE_FRENZY,
      HunterFidelity.CUE_FOCUS_LOCK, HunterFidelity.CUE_APEX_KILL, HunterFidelity.CUE_DROP_CATCH,
      HunterFidelity.CUE_ADRENALINE_KILL, HunterFidelity.CUE_BIG_GAME_FALL, HunterFidelity.CUE_DROP_HAUL,
      HunterFidelity.CUE_PRECISE_MARK, HunterFidelity.CUE_HEAD_TROPHY, HunterFidelity.CUE_SNARE_SET,
      HunterFidelity.CUE_SNARE_BIND, HunterFidelity.CUE_SNARE_BREAK);

  private HunterDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(TrackersCompass.ITEM);
    declarations.item(HunterSnareLine.ITEM);
    HunterPairCues.declare(declarations);
    declarations.block(HunterFidelity.SNARE);
    declarations.item(BloodedVial.ITEM);
    declarations.sound(new SoundDefinition(HunterFidelity.SOUND_SNARE_SNAP, Id.minecraft("block.tripwire.click_on")));

    declarations.cue(HunterFidelity.CUE_BLOOD_DECAL, CueSource.data());
    for (Id cue : CODED_CUES) {
      declarations.cue(cue, CueSource.renderer());
    }

    declarations.motion(HunterFidelity.KERNEL_SPEED_BURST, HunterKernels.burst(HunterFidelity.CUE_SPEED_BURST));
    declarations.motion(HunterFidelity.KERNEL_STARTLE_LEAP,
        HunterKernels.armedImpulse(HunterKernels.Aim.AWAY_FROM_HIT, HunterFidelity.CUE_STARTLE_LEAP));
    declarations.motion(HunterFidelity.KERNEL_SHARK_BURST,
        HunterKernels.armedImpulse(HunterKernels.Aim.SWIM, HunterFidelity.CUE_SHARK_BURST));
    declarations.motion(HunterFidelity.KERNEL_TRAIL_LUNGE,
        HunterKernels.armedImpulse(HunterKernels.Aim.TARGET, HunterFidelity.CUE_TRAIL_LUNGE));

    declarations.palette(new SkillPalette(HunterFidelity.SKILL, List.of(
        swap("crit", "instinct", null),
        swap("damage_indicator", "blood_drop", null),
        swap("angry_villager", "instinct", HunterFidelity.FOCUS),
        swap("glow", "scent", null),
        swap("happy_villager", "scent", new Rgb(140, 190, 90)))));
  }

  private static SkillPalette.Swap swap(String vanilla, String particle, Rgb tint) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), Id.adapt(particle), tint);
  }
}
