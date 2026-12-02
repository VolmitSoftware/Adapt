package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosDriftKernel;
import art.arcane.adapt.content.adaptation.chronos.ChronosSnapKernel;
import art.arcane.adapt.content.adaptation.chronos.ChronosTraceKernel;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.item.ChronoTimeBombItem;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.chronos.FastHours;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/** What Chronos declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class ChronosDeclarations {
  public static final Id SKILL = Id.adapt("chronos");
  /** Rewind, Second Chance and the Chronos Trigger signatures: sneak and swap hands, with a clock for signatures. */
  public static final Binding TRIGGER = bind("trigger", VanillaAction.SWAP_HANDS, Gesture.PRESS,
      Id.adapt("chronos/rewind"), Id.adapt("chronos/upgrade/second_chance"), BindingOwners.pair("chronos", "architect", AbilitySlot.FIRST),
      BindingOwners.pair("chronos", "golemancy", AbilitySlot.FIRST), BindingOwners.pair("chronos", "brewing", AbilitySlot.FIRST),
      BindingOwners.pair("chronos", "rift", AbilitySlot.FIRST), BindingOwners.pair("chronos", "herbalism", AbilitySlot.FIRST));
  /** Instant Recall: a click with a clock. */
  public static final Binding RECALL = bind("recall", VanillaAction.USE, Gesture.PRESS,
      Id.adapt("chronos/instant_recall"), BindingOwners.pair("chronos", "hunter", AbilitySlot.FIRST));
  public static final Binding POCKET_WATCH = bind("pocket_watch", VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("chronos/pocket_watch"), BindingOwners.pair("chronos", "rift", AbilitySlot.THIRD));
  /** Stasis Field and Frozen Moment: sneak and right click with an amethyst shard. */
  public static final Binding STASIS_SHARD = bind("stasis", VanillaAction.USE, Gesture.PRESS,
      Id.adapt("chronos/stasis_field"), Id.adapt("chronos/upgrade/frozen_moment"));
  /** Time Lord's restore and the clock pair abilities: sneak and click with a clock. */
  public static final Binding CLOCK = bind("clock", VanillaAction.USE, Gesture.PRESS,
      Id.adapt("chronos/upgrade/time_lord"), BindingOwners.pair("chronos", "ranged", AbilitySlot.FIRST),
      BindingOwners.pair("chronos", "unarmed", AbilitySlot.FIRST), BindingOwners.pair("chronos", "axes", AbilitySlot.FIRST));
  /** Pearl Stasis: swap hands, not sneaking, while one of your ender pearls is in flight. */
  public static final Binding PEARL_STASIS = bind("pearl_stasis", VanillaAction.SWAP_HANDS, Gesture.PRESS,
      BindingOwners.pair("chronos", "rift", AbilitySlot.SECOND));
  public static final CustomEffect.Definition SLOWED_TIME = CustomEffect.builder(AdaptIds.Effects.SLOWED_TIME,
      Id.minecraft("slowness")).category(EffectCategory.HARMFUL).color(new Rgb(214, 180, 96)).build();
  public static final CustomEffect.Definition STASIS = CustomEffect.builder(AdaptIds.Effects.STASIS,
      Id.minecraft("slowness")).category(EffectCategory.HARMFUL).color(new Rgb(120, 200, 255)).build();

  private ChronosDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.STASIS, EntityKind.FIELD,
        Id.minecraft("area_effect_cloud")));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.TIME_FIELD, EntityKind.FIELD,
        Id.minecraft("area_effect_cloud")));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.THROWN_TIME_BOMB, EntityKind.THROWN_ITEM,
        Id.minecraft("lingering_potion")));
    declarations.effect(SLOWED_TIME);
    declarations.effect(STASIS);
    declarations.item(ChronoTimeBottle.ITEM);
    declarations.item(ChronoTimeBombItem.ITEM);
    for (Binding binding : List.of(TRIGGER, RECALL, POCKET_WATCH, STASIS_SHARD, CLOCK, PEARL_STASIS)) {
      declarations.binding(binding);
    }
    declarations.motion(ChronosDriftKernel.ID, new ChronosDriftKernel(POCKET_WATCH.id()));
    declarations.motion(ChronosTraceKernel.ID, new ChronosTraceKernel());
    declarations.motion(ChronosSnapKernel.RECALL, new ChronosSnapKernel(RECALL.id(), ChronosCues.RECALL, false));
    declarations.motion(ChronosSnapKernel.SERVER_SNAP, new ChronosSnapKernel(ChronosSnapKernel.SERVER_SNAP,
        ChronosCues.REWIND, false));
    for (Id cue : ChronosCues.ALL) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Id cue : ChronosCues.PAIRS) {
      declarations.cue(cue, CueSource.renderer());
    }
    declarations.cue(FastHours.BANK_CUE, CueSource.renderer());
    declarations.palette(new SkillPalette(SKILL, List.of(
        swap(Particles.END_ROD.type(), AdaptParticles.CHRONO_RING.type(), null),
        swap(Particles.WAX_ON.type(), AdaptParticles.CLOCK_TICK.type(), null),
        swap(Particles.REVERSE_PORTAL.type(), AdaptParticles.AFTERIMAGE.type(), null),
        swap(Particles.PORTAL.type(), AdaptParticles.SAND_GRAIN.type(), null),
        swap(Particles.ENCHANT.type(), AdaptParticles.CLOCK_TICK.type(), new Rgb(226, 196, 120)),
        swap(Particles.FLASH.type(), AdaptParticles.CHRONO_RING.type(), new Rgb(150, 210, 255)))));
  }

  private static Binding bind(String name, VanillaAction follows, Gesture gesture, Id... owners) {
    Binding.Builder builder = Binding.builder(Id.adapt("chronos/" + name), follows).category(SKILL).gesture(gesture);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }


  private static SkillPalette.Swap swap(Id vanilla, Id particle, @Nullable Rgb tint) {
    return new SkillPalette.Swap(vanilla, particle, tint);
  }
}
