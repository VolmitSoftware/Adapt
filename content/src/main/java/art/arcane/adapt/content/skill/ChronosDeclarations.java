package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.KeyDefault;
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
import art.arcane.adapt.platform.fx.ParticleSpec;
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
  /** Instant Recall: its own key, paid with a clock carried anywhere; clock clicks are left to the other clock abilities. */
  public static final Binding RECALL = Binding.builder(Id.adapt("chronos/recall"), KeyDefault.of("key.keyboard.r"))
      .category(SKILL).owner(Id.adapt("chronos/instant_recall")).build();
  /** Stop the Clock, the masterwork perk: its own key, paid from a bottle carried anywhere; the bottle's air click does the same. */
  public static final Binding STOP_THE_CLOCK = Binding.builder(Id.adapt("chronos/stop_the_clock"), KeyDefault.of("key.keyboard.b"))
      .category(SKILL).owner(Id.adapt("chronos/time_in_a_bottle")).build();
  public static final Binding POCKET_WATCH = bind("pocket_watch", VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("chronos/pocket_watch"), BindingOwners.pair("chronos", "rift", AbilitySlot.THIRD));
  /** Pearl Stasis: swap hands, not sneaking, while one of your ender pearls is in flight. */
  public static final Binding PEARL_STASIS = bind("pearl_stasis", VanillaAction.SWAP_HANDS, Gesture.PRESS,
      BindingOwners.pair("chronos", "rift", AbilitySlot.SECOND));
  public static final CustomEffect.Definition SLOWED_TIME = CustomEffect.builder(AdaptIds.Effects.SLOWED_TIME,
      Id.minecraft("slowness")).category(EffectCategory.HARMFUL).color(new Rgb(214, 180, 96)).build();
  public static final CustomEffect.Definition STASIS = CustomEffect.builder(AdaptIds.Effects.STASIS,
      Id.minecraft("slowness")).category(EffectCategory.HARMFUL).color(new Rgb(120, 200, 255)).build();

  /** A clock face lying on a surface, and its smaller form for a single block or body. */
  public static final ParticleDefinition DIAL = sprite("chrono_dial", "dial", ParticleDefinition.Motion.FLAT, 24, 0.6F,
      Particles.ENCHANT);
  public static final ParticleDefinition DIAL_SMALL = sprite("chrono_dial_small", "dial", ParticleDefinition.Motion.FLAT,
      12, 0.3F, Particles.ENCHANT);
  /** A clock hand that rests, a short one, and one that leaves a fading sweep behind it. */
  public static final ParticleDefinition HAND = sprite("chrono_hand", "streak", ParticleDefinition.Motion.STREAK, 12, 0.28F,
      Particles.END_ROD);
  public static final ParticleDefinition HAND_SMALL = sprite("chrono_hand_small", "streak", ParticleDefinition.Motion.STREAK,
      6, 0.14F, Particles.END_ROD);
  public static final ParticleDefinition SWEEP = sprite("chrono_sweep", "streak", ParticleDefinition.Motion.STREAK, 5, 0.28F,
      Particles.END_ROD);

  /** A soft curl of shadow that seeps upward and thins out. */
  public static final ParticleDefinition SHADE_SEEP = new ParticleDefinition(Id.adapt("shade_seep"), "shade_seep",
      ParticleDefinition.Motion.RISE, 26, 0.16F, 0.06F, ParticleDefinition.Tint.NONE, false, Particles.SMOKE);

  private ChronosDeclarations() {
  }

  private static ParticleDefinition sprite(String name, String set, ParticleDefinition.Motion motion, int lifetime,
                                           float size, ParticleSpec fallback) {
    return new ParticleDefinition(Id.adapt(name), set, motion, lifetime, size, size, ParticleDefinition.Tint.SKILL, true,
        fallback);
  }

  public static void declare(Declarations declarations) {
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.STASIS, EntityKind.FIELD,
        Id.minecraft("area_effect_cloud")));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.TIME_FIELD, EntityKind.FIELD,
        Id.minecraft("area_effect_cloud")));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.THROWN_TIME_BOMB, EntityKind.THROWN_ITEM,
        Id.minecraft("lingering_potion")));
    for (ParticleDefinition particle : List.of(DIAL, DIAL_SMALL, HAND, HAND_SMALL, SWEEP, SHADE_SEEP)) {
      declarations.particle(particle);
    }
    declarations.effect(SLOWED_TIME);
    declarations.effect(STASIS);
    declarations.item(ChronoTimeBottle.ITEM);
    declarations.item(ChronoTimeBombItem.ITEM);
    for (Binding binding : List.of(TRIGGER, RECALL, STOP_THE_CLOCK, POCKET_WATCH, PEARL_STASIS)) {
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
