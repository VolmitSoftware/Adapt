package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.content.mutation.pairs.rift.AnchorRiftKernel;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosSnapKernel;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkKernel;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.adaptation.rift.RiftPearlBounce;
import art.arcane.adapt.content.adaptation.rift.upgraded.RiftAnchor;
import art.arcane.adapt.content.adaptation.rift.upgraded.RiftEye;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.item.BoundEyeOfEnder;
import art.arcane.adapt.content.mutation.pairs.rift.BankedGlobes;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/** What Rift declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class RiftDeclarations {
  public static final Id SKILL = Id.adapt("rift");
  public static final Binding BLINK = bind("blink", VanillaAction.JUMP, Gesture.DOUBLE_TAP, Id.adapt("rift/blink"));
  /** Rift Descent, Voidborn and Anchor Rift: sneak drops out of levitation. */
  public static final Binding DESCENT = bind("descent", VanillaAction.SNEAK, Gesture.PRESS, Id.adapt("rift/descent"),
      Id.adapt("rift/upgrade/voidborn"), BindingOwners.pair("rift", "kinetics", AbilitySlot.THIRD));
  /** Void Magnet and Pocket Realm's magnet, held. */
  public static final Binding MAGNET = bind("void_magnet", VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("rift/void_magnet"), Id.adapt("rift/upgrade/pocket_realm"), BindingOwners.pair("rift", "enchanting", AbilitySlot.THIRD));
  /** Pocket Realm's entry: sneak and left click air with an empty hand. */
  public static final Binding POCKET_REALM = bind("pocket_realm", VanillaAction.ATTACK, Gesture.PRESS,
      Id.adapt("rift/upgrade/pocket_realm"));
  /** Inflated Pocket Dimension's store: sneak and drop. */
  public static final Binding POCKET_STORE = bind("pocket_store", VanillaAction.DROP, Gesture.PRESS,
      Id.adapt("rift/inflated_pocket_dimension"));
  /** Void Kip's predicted launch on Jump, granted for the armed window after a save. */
  public static final Id KERNEL_VOID_KIP = Id.adapt("rift/void_kip");
  public static final Id CUE_VOID_KIP = Id.adapt("rift/void_kip");
  /** A predicted snap the server starts for a Rift move, drawn as a blink rather than Chronos's rewind. */
  public static final Id KERNEL_SNAP = Id.adapt("rift/server_snap");
  /** Landing Pad's floor: a temporary void-glass tile that removes itself. */
  public static final CustomBlock.Definition<CustomBlock.Plain> VOID_GLASS =
      CustomBlock.builder(Id.adapt("void_glass"), Id.minecraft("tinted_glass"))
          .temporary().unbreakableByOthers().noItem().light(5).state("phase", 4).build();
  /** Ender Taglock's tagged pearl, with its own model and its own projectile. */
  public static final CustomItem.Definition<CustomItem.Plain> CONDUIT_TAGLOCK =
      CustomItem.builder(Id.adapt("conduit_taglock"), Id.minecraft("ender_pearl")).maxStackSize(16).build();
  public static final CustomItem.Definition<CustomItem.Plain> ENDER_TAGLOCK =
      CustomItem.builder(Id.adapt("ender_taglock"), Id.minecraft("ender_pearl")).maxStackSize(16).build();
  /** Pocket Realm's anchor: a placed block with a floating shard that spins faster while it charges. */
  public static final CustomBlock.Definition<CustomBlock.Plain> RIFT_ANCHOR =
      CustomBlock.builder(AdaptIds.Blocks.RIFT_ANCHOR, Id.minecraft("lodestone"))
          .light(9).state("charge", 4).build();

  private RiftDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.RIFT_GATE, EntityKind.FIELD,
        Id.minecraft("area_effect_cloud")));
    declarations.entityStyle(new EntityStyle(RiftEnderTaglock.TAGLOCK_STYLE, EntityKind.THROWN_ITEM,
        Id.minecraft("ender_pearl")));
    declarations.item(ENDER_TAGLOCK);
    declarations.entityStyle(new EntityStyle(RiftPearlBounce.PEARL_BOLT, EntityKind.BOLT,
        Id.minecraft("ender_pearl")));
    declarations.block(VOID_GLASS);
    declarations.block(RIFT_ANCHOR);
    declarations.effect(CustomEffect.builder(AdaptIds.Effects.RIFT_RESISTANCE, Id.minecraft("resistance"))
        .category(EffectCategory.BENEFICIAL).color(Rgb.of(0x8D3CC7)).build());
    declarations.item(BoundEnderPearl.ITEM);
    declarations.item(BoundEyeOfEnder.ITEM);
    declarations.item(RiftEye.ITEM);
    declarations.item(RiftAnchor.ITEM);
    declarations.item(CONDUIT_TAGLOCK);
    declarations.particle(new ParticleDefinition(RiftCues.RIFT_SHARD.type(), "rift_shard",
        ParticleDefinition.Motion.SPARK, 14, 0.18F, 0.04F, ParticleDefinition.Tint.SKILL, true,
        Particles.REVERSE_PORTAL));
    declarations.particle(new ParticleDefinition(RiftCues.VOID_MOTE.type(), "rift_mote",
        ParticleDefinition.Motion.DRIFT, 24, 0.12F, 0.0F, ParticleDefinition.Tint.SKILL, false, Particles.PORTAL));
    for (Binding binding : List.of(BLINK, DESCENT, MAGNET, POCKET_REALM, POCKET_STORE)) {
      declarations.binding(binding);
    }
    declarations.motion(RiftBlinkKernel.ID, new RiftBlinkKernel(BLINK.id()));
    declarations.motion(AnchorRiftKernel.ID, new AnchorRiftKernel(DESCENT.id()));
    declarations.motion(KERNEL_VOID_KIP, voidKip());
    declarations.motion(KERNEL_SNAP, new ChronosSnapKernel(KERNEL_SNAP, RiftCues.BLINK, false));
    for (Id cue : RiftCues.ALL) {
      declarations.cue(cue, cue.equals(RiftCues.GATE) ? CueSource.renderer().registered() : CueSource.renderer());
    }
    for (Id cue : RiftCues.PAIRS) {
      declarations.cue(cue, CueSource.renderer());
    }
    declarations.cue(BankedGlobes.TAKE_CUE, CueSource.renderer());
    declarations.palette(new SkillPalette(SKILL, List.of(
        swap(Particles.REVERSE_PORTAL.type(), RiftCues.RIFT_SHARD.type(), null),
        swap(Particles.PORTAL.type(), RiftCues.VOID_MOTE.type(), null),
        swap(Particles.END_ROD.type(), Id.adapt("tear_edge"), null),
        swap(Particles.WITCH.type(), RiftCues.VOID_MOTE.type(), new Rgb(150, 70, 220)),
        swap(Particles.DRAGON_BREATH.type(), RiftCues.VOID_MOTE.type(), new Rgb(110, 40, 170)),
        swap(Particles.ENCHANT.type(), Id.adapt("tear_edge"), null))));
  }

  /** Void Kip's push along the look on the first Jump off the ground; tuning sets the speed. */
  public static MotionAbility voidKip() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(VanillaAction.JUMP) || aged.cooldownTicks() > 0 || MotionKernels.takeoffRise(body) < 0.0D) {
        return MotionResult.pass(aged);
      }
      Vec3 look = input.look();
      double speed = tuning.scalar("speed", 0.6D);
      return MotionResult.act(aged.withCooldown(10), new Vec3(look.x() * speed, look.y() * speed, look.z() * speed))
          .withCue(FxCue.of(CUE_VOID_KIP));
    };
  }

  private static Binding bind(String name, VanillaAction follows, Gesture gesture, Id... owners) {
    Binding.Builder builder = Binding.builder(Id.adapt("rift/" + name), follows).category(SKILL).gesture(gesture);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }


  private static SkillPalette.Swap swap(Id vanilla, Id particle, @Nullable Rgb tint) {
    return new SkillPalette.Swap(vanilla, particle, tint);
  }
}
