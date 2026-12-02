package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.GuardKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Blocking declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class BlockingDeclarations {
  public static final Id SKILL = Id.adapt("blocking");

  public static final Id GUARD_SPARK = Id.adapt("guard_spark");
  public static final Id WARD_GLYPH = Id.adapt("ward_glyph");

  public static final Id CUE_PARRY = cue("parry");
  public static final Id CUE_DEFLECT = cue("deflect");
  public static final Id CUE_BASH = cue("bash");
  public static final Id CUE_COVER = cue("cover");
  public static final Id CUE_COUNTER = cue("counter");
  public static final Id CUE_BASTION = cue("bastion");
  public static final Id CUE_INTERPOSE = cue("interpose");
  public static final Id CUE_MULTI_ARMOR = cue("multi_armor");
  public static final Id CUE_WARD_WALL = cue("ward_wall");
  public static final Id CUE_SHIELDBEARERS_PACK = cue("shieldbearers_pack");
  public static final Id CUE_NOVA = cue("nova");
  public static final Id CUE_AFTERIMAGE = cue("afterimage");
  public static final Id CUE_RIFT_TEAR = cue("rift_tear");
  public static final Id CUE_RUNE_KNOCK = cue("rune_knock");
  public static final Id CUE_GLINT_FLOW = cue("glint_flow");
  public static final Id CUE_STUN = cue("stun");
  public static final Id CUE_SWARM = cue("swarm");
  public static final Id CUE_INK = cue("ink");
  public static final Id CUE_CURVE = cue("curve");
  public static final Id CUE_SLASH = cue("slash");
  public static final Id CUE_STREAM = cue("stream");
  public static final Id CUE_SPRING = cue("spring");
  public static final Id CUE_FREEZE = cue("freeze");
  public static final Id CUE_RAMPART = cue("rampart");
  public static final Id CUE_PUNCH = cue("punch");
  public static final Id CUE_CLANG = cue("clang");
  public static final Id CUE_ARC = cue("read_arc");
  public static final Id CUE_MULTI_ARMOR_FOLD = cue("multi_armor_fold");
  public static final Id CUE_TEMPER = cue("temper");
  public static final Id CUE_RESOLVE = cue("resolve");
  public static final Id CUE_ASH = cue("ash_gutter");
  public static final Id CUE_STONE_FLECKS = cue("stone_flecks");
  public static final Id CUE_CHAIN_LINKS = cue("chain_links");
  public static final Id CUE_DRENCH = cue("drench");
  public static final Id CUE_TONIC = cue("tonic_swirl");
  public static final Id CUE_SAP = cue("sap");
  public static final Id CUE_SHIELD_FLOW = cue("shield_flow");
  public static final Id CUE_TEMPER_GLYPH = cue("temper_glyph");
  public static final Id CUE_HARD_PARRY = cue("hard_parry");
  public static final Id CUE_SOFTEN = cue("soften");
  public static final Id CUE_BASH_HIT = cue("bash_hit");
  public static final Id CUE_CHAIN_CRAFT = cue("chain_craft");
  public static final Id CUE_HARNESS_CRAFT = cue("harness_craft");
  public static final Id CUE_SHIELD_CRAFT = cue("shield_craft");
  public static final Id CUE_COUNTER_PIP = cue("counter_pip");
  public static final Id CUE_WARD_CATCH = cue("ward_catch");
  public static final Id CUE_MIRROR_DULL = cue("mirror_dull");
  public static final Id CUE_MIRROR_MASTERY = cue("mirror_mastery");
  public static final Id CUE_ARMOR_SPLIT = cue("armor_split");
  public static final Id CUE_ARMOR_REFUSE = cue("armor_refuse");
  public static final Id CUE_ARMOR_FUSE = cue("armor_fuse");
  public static final Id CUE_STAGGER = cue("stagger");
  public static final Id CUE_WALL_BRACE = cue("wall_brace");
  public static final Id CUE_SHELTERED = cue("sheltered");
  public static final Id CUE_PLANT_READY = cue("plant_ready");
  public static final Id CUE_WALL_FALL = cue("wall_fall");
  public static final Id CUE_WALL_ABSORB = cue("wall_absorb");
  public static final Id CUE_BREACH = cue("breach");
  public static final Id CUE_TIDAL_WARD = cue("tidal_ward");
  public static final Id CUE_VOLLEY_CRIT = cue("volley_crit");
  public static final Id CUE_RAMPART_SINK = cue("rampart_sink");
  public static final Id CUE_EMBER_CATCH = cue("ember_catch");
  public static final Id CUE_GHOST_FILL = cue("ghost_fill");
  public static final Id CUE_BARK_SHED = cue("bark_shed");
  public static final Id CUE_HELD_SHOT = cue("held_shot");
  public static final Id CUE_HIDE_FADE = cue("hide_fade");
  public static final Id CUE_HUNKER = cue("hunker");
  public static final Id CUE_READ_FOCUS = cue("read_focus");
  public static final Id CUE_RICOCHET = cue("ricochet");
  public static final Id CUE_COVER_DASH = cue("cover_dash");
  public static final Id CUE_SAND_BURST = cue("sand_burst");
  public static final Id CUE_DRAUGHT_SHARE = cue("draught_share");
  public static final Id CUE_HOP_SPRING = cue("hop_spring");
  public static final Id CUE_SNARE = cue("snare");
  public static final Id CUE_SPLASH_DRAIN = cue("splash_drain");
  public static final Id CUE_CLEAVE_ARC = cue("cleave_arc");
  public static final Id CUE_SUNDER = cue("sunder");
  public static final Id CUE_STUDY_GLYPH = cue("study_glyph");
  public static final Id CUE_WITHER_BASH = cue("wither_bash");

  private static final List<Id> HIT_CUES = List.of(
      CUE_HARD_PARRY, CUE_SOFTEN, CUE_BASH_HIT, CUE_CHAIN_CRAFT, CUE_HARNESS_CRAFT, CUE_SHIELD_CRAFT, CUE_COUNTER_PIP,
      CUE_WARD_CATCH, CUE_MIRROR_DULL, CUE_MIRROR_MASTERY, CUE_ARMOR_SPLIT, CUE_ARMOR_REFUSE, CUE_ARMOR_FUSE,
      CUE_STAGGER, CUE_WALL_BRACE, CUE_SHELTERED, CUE_PLANT_READY, CUE_WALL_FALL, CUE_WALL_ABSORB, CUE_BREACH,
      CUE_TIDAL_WARD, CUE_VOLLEY_CRIT, CUE_RAMPART_SINK, CUE_EMBER_CATCH, CUE_GHOST_FILL, CUE_BARK_SHED,
      CUE_HELD_SHOT, CUE_HIDE_FADE, CUE_HUNKER, CUE_READ_FOCUS, CUE_RICOCHET, CUE_COVER_DASH, CUE_SAND_BURST,
      CUE_DRAUGHT_SHARE, CUE_HOP_SPRING, CUE_SNARE, CUE_SPLASH_DRAIN, CUE_CLEAVE_ARC, CUE_SUNDER, CUE_STUDY_GLYPH,
      CUE_WITHER_BASH);

  public static final Id LAYER_PIPS = LayerLook.declare(layer("shield_pips"), LayerLook.pips(0xFFD24A));
  public static final Id LAYER_STUCK_ARROW = LayerLook.declare(layer("stuck_arrow"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_CHARGED = LayerLook.declare(layer("charged_glint"), LayerLook.aura(0x9FE8FF));
  public static final Id LAYER_WATER_FILM = LayerLook.declare(layer("water_film"), LayerLook.tint(Id.minecraft("water_still"), 0x993F76E4));
  public static final Id LAYER_EMBER = LayerLook.declare(layer("ember_face"), LayerLook.aura(0xFF7A2A));
  public static final Id LAYER_GHOST_BOARD = LayerLook.declare(layer("ghost_board"), LayerLook.aura(0xFFFFFF));
  public static final Id LAYER_BARK = LayerLook.declare(layer("bark_plates"), LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44).withCount());
  public static final Id LAYER_INK = LayerLook.declare(layer("ink_drip"), LayerLook.tint(Id.minecraft("black_concrete"), 0xB0202028));
  public static final Id LAYER_PATCH = LayerLook.declare(layer("shield_patch"), LayerLook.item(LayerLook.Anchor.OFF_HAND));
  public static final Id LAYER_PEARL_CRACK = LayerLook.declare(layer("pearl_crack"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id LAYER_RUNE_DIM = LayerLook.declare(layer("rune_dim"), LayerLook.aura(0x3F5FE0));
  public static final Id LAYER_ARMOR_CRACK = LayerLook.declare(layer("armor_crack"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id LAYER_WITHER = LayerLook.declare(layer("wither"), LayerLook.tint(Id.minecraft("soul_sand"), 0xB0302830));
  public static final Id LAYER_FADE = LayerLook.declare(layer("fade"), LayerLook.aura(0xFFFFFF));
  public static final Id LAYER_BLEED = LayerLook.declare(layer("bleed_drip"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id LAYER_SNARE = LayerLook.declare(layer("snare_rope"), LayerLook.tint(Id.minecraft("cobweb"), 0xE0FFFFFF));

  public static final Id BIND_GUARD = Id.adapt("blocking/guard");
  public static final Id BIND_BASH = Id.adapt("blocking/bash");
  public static final Id BIND_GLIDE = Id.adapt("blocking/glide");
  public static final Id BIND_THROW = Id.adapt("blocking/throw");
  public static final Id BIND_RUSH = Id.adapt("blocking/rush");
  public static final Binding GUARD = bind(BIND_GUARD, VanillaAction.USE, Gesture.PRESS,
      Id.adapt("blocking/perfect_guard"), Id.adapt("blocking/upgrade/mirror_guard"));
  public static final Binding BASH = bind(BIND_BASH, VanillaAction.ATTACK, Gesture.PRESS,
      Id.adapt("blocking/bulwark_bash"), Id.adapt("blocking/upgrade/tempered_aegis"));
  public static final Binding GLIDE = bind(BIND_GLIDE, VanillaAction.JUMP, Gesture.PRESS,
      Id.adapt("blocking/multiarmor"));
  public static final Binding THROW = bind(BIND_THROW, VanillaAction.ATTACK, Gesture.PRESS,
      BindingOwners.pair("blocking", "unarmed", AbilitySlot.FIRST));
  public static final Binding RUSH = bind(BIND_RUSH, VanillaAction.SNEAK, Gesture.PRESS,
      BindingOwners.pair("blocking", "agility", AbilitySlot.THIRD));
  public static final Binding PLANT = bind(Id.adapt("blocking/plant"), VanillaAction.SNEAK, Gesture.RELEASE,
      Id.adapt("blocking/upgrade/living_wall"));
  public static final Binding SPLIT = bind(Id.adapt("blocking/split"), VanillaAction.DROP, Gesture.PRESS,
      Id.adapt("blocking/multiarmor"));

  public static final Id KERNEL_BASH = Id.adapt("blocking/bash_lunge");
  public static final Id KERNEL_SLIP = Id.adapt("blocking/parry_slip");
  public static final Id KERNEL_BLINK = Id.adapt("blocking/rift_blink");
  public static final Id KERNEL_RUSH = Id.adapt("blocking/rush_to_cover");
  public static final Id KERNEL_HOP = Id.adapt("blocking/shield_hop");
  public static final Id KERNEL_STRIDE = Id.adapt("blocking/guarded_stride");

  public static final Id SOUND_PARRY = Id.adapt("blocking.parry_ring");
  public static final Id SOUND_FOLD = Id.adapt("blocking.armor_fold");
  public static final Id SOUND_UNFOLD = Id.adapt("blocking.armor_unfold");
  public static final Id SOUND_CLANG = Id.adapt("blocking.clang");

  /** Living Wall's planted wall: phase 0 forming, 1 solid, 2 flickering, 3 fading. */
  public static final CustomBlock.Definition<CustomBlock.Plain> WARD_WALL =
      ArchitectDeclarations.foundationFamily(AdaptIds.Blocks.WARD_WALL, Id.minecraft("tinted_glass")).build();
  /** A temporary wall block that looks like the block named in its data. */
  public static final CustomBlock.Definition<String> RAMPART_EARTH =
      CustomBlock.builder(AdaptIds.Blocks.RAMPART_EARTH, Id.minecraft("dirt"), DataCodecs.STRING, "minecraft:dirt")
          .temporary().unbreakableByOthers().state("phase", 4).build();

  public static final CustomItem.Definition<CustomItem.Plain> MULTI_ARMOR =
      CustomItem.builder(AdaptIds.Items.MULTI_ARMOR, Id.minecraft("netherite_chestplate")).build();
  public static final CustomItem.Definition<CustomItem.Plain> FIELD_SHIELD =
      CustomItem.builder(AdaptIds.Items.FIELD_SHIELD, Id.minecraft("shield")).build();
  public static final CustomItem.Definition<CustomItem.Plain> NETHERITE_SHIELD =
      CustomItem.builder(AdaptIds.Items.NETHERITE_SHIELD, Id.minecraft("shield")).build();

  private BlockingDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.particle(new ParticleDefinition(GUARD_SPARK, "blocking_spark", ParticleDefinition.Motion.SPARK, 8,
        0.12F, 0.02F, ParticleDefinition.Tint.SKILL, true, Particles.CRIT));
    declarations.particle(new ParticleDefinition(WARD_GLYPH, "blocking_glyph", ParticleDefinition.Motion.RISE, 20,
        0.2F, 0.1F, ParticleDefinition.Tint.SKILL, true, Particles.ENCHANT));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.SHADOW_DOUBLE, EntityKind.DECOY,
        Id.minecraft("armor_stand")));
    declarations.palette(new SkillPalette(SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("crit"), GUARD_SPARK, null),
        new SkillPalette.Swap(Id.minecraft("enchanted_hit"), GUARD_SPARK, Rgb.of(0x9FC6FF)),
        new SkillPalette.Swap(Id.minecraft("end_rod"), WARD_GLYPH, null),
        new SkillPalette.Swap(Id.minecraft("wax_on"), WARD_GLYPH, Rgb.of(0xF2B15A)),
        new SkillPalette.Swap(Id.minecraft("enchant"), WARD_GLYPH, null))));
    for (Id cue : List.of(CUE_PARRY, CUE_DEFLECT, CUE_BASH, CUE_COVER, CUE_COUNTER, CUE_BASTION, CUE_INTERPOSE,
        CUE_MULTI_ARMOR, CUE_WARD_WALL, CUE_SHIELDBEARERS_PACK, CUE_NOVA, CUE_AFTERIMAGE, CUE_RIFT_TEAR,
        CUE_RUNE_KNOCK, CUE_GLINT_FLOW, CUE_STUN, CUE_SWARM, CUE_INK, CUE_CURVE, CUE_SLASH, CUE_STREAM, CUE_SPRING,
        CUE_FREEZE, CUE_RAMPART, CUE_PUNCH, CUE_CLANG, CUE_ARC, CUE_MULTI_ARMOR_FOLD, CUE_TEMPER, CUE_RESOLVE, CUE_ASH,
        CUE_STONE_FLECKS, CUE_CHAIN_LINKS, CUE_DRENCH, CUE_TONIC, CUE_SAP, CUE_SHIELD_FLOW, CUE_TEMPER_GLYPH)) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Id cue : HIT_CUES) {
      declarations.cue(cue, CueSource.renderer());
    }
    declarations.sound(new SoundDefinition(SOUND_PARRY, Id.minecraft("block.amethyst_block.resonate")));
    declarations.sound(new SoundDefinition(SOUND_FOLD, Id.minecraft("item.armor.equip_elytra")));
    declarations.sound(new SoundDefinition(SOUND_UNFOLD, Id.minecraft("item.armor.equip_elytra")));
    declarations.sound(new SoundDefinition(SOUND_CLANG, Id.minecraft("block.anvil.land")));
    for (Binding binding : List.of(GUARD, BASH, GLIDE, THROW, RUSH, PLANT, SPLIT)) {
      declarations.binding(binding);
    }
    declarations.motion(KERNEL_BASH, GuardKernels.bashLunge(BIND_BASH));
    declarations.motion(KERNEL_SLIP, GuardKernels.slip());
    declarations.motion(KERNEL_BLINK, GuardKernels.blink());
    declarations.motion(KERNEL_RUSH, GuardKernels.dash());
    declarations.motion(KERNEL_HOP, GuardKernels.springBack());
    declarations.motion(KERNEL_STRIDE, GuardKernels.stride());
    declarations.block(WARD_WALL);
    declarations.block(RAMPART_EARTH);
    declarations.item(MULTI_ARMOR);
    declarations.item(FIELD_SHIELD);
    declarations.item(NETHERITE_SHIELD);
  }

  private static Id cue(String name) {
    return Id.adapt("blocking/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("blocking/" + name);
  }

  private static Binding bind(Id id, VanillaAction follows, Gesture gesture, Id... owners) {
    Binding.Builder binding = Binding.builder(id, follows).category(SKILL).gesture(gesture);
    for (Id owner : owners) {
      binding.owner(owner);
    }
    return binding.build();
  }
}
