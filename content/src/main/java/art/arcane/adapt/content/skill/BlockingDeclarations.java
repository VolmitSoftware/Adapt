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
import art.arcane.adapt.content.adaptation.blocking.BlockingPhalanxCrafter;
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
  public static final Id CUE_RIFT_TEAR = cue("rift_tear");
  public static final Id CUE_STUN = cue("stun");
  public static final Id CUE_SWARM = cue("swarm");
  public static final Id CUE_CURVE = cue("curve");
  public static final Id CUE_SLASH = cue("slash");
  public static final Id CUE_STREAM = cue("stream");
  public static final Id CUE_FREEZE = cue("freeze");
  public static final Id CUE_CLANG = cue("clang");
  public static final Id CUE_MULTI_ARMOR_FOLD = cue("multi_armor_fold");
  public static final Id CUE_TEMPER = cue("temper");
  public static final Id CUE_RESOLVE = cue("resolve");
  public static final Id CUE_INFERNAL_BASH = cue("infernal_bash");
  public static final Id CUE_SAP = cue("sap");
  public static final Id CUE_SHIELD_FLOW = cue("shield_flow");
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
  public static final Id CUE_CEILING_DEBT = cue("ceiling_debt");
  public static final Id CUE_BREAKWATER = cue("breakwater");
  public static final Id CUE_SPINDRIFT_PARRY = cue("spindrift_parry");
  public static final Id CUE_TIDAL_BASH = cue("tidal_bash");
  public static final Id CUE_PAVISE_DRAW = cue("pavise_draw");
  public static final Id CUE_EMBER_CATCH = cue("ember_catch");
  public static final Id CUE_GHOST_FILL = cue("ghost_fill");
  public static final Id CUE_HELD_SHOT = cue("held_shot");
  public static final Id CUE_INSTINCT_PULSE = cue("instinct_pulse");
  public static final Id CUE_QUARRY_MARK = cue("quarry_mark");
  public static final Id CUE_HUNKER = cue("hunker");
  public static final Id CUE_BORROWED_QUIVER = cue("borrowed_quiver");
  public static final Id CUE_RICOCHET = cue("ricochet");
  public static final Id CUE_LINEBREAKER = cue("linebreaker");
  public static final Id CUE_LINEBREAKER_HIT = cue("linebreaker_hit");
  public static final Id CUE_OVERVAULT = cue("overvault");
  public static final Id CUE_OVERVAULT_LAND = cue("overvault_land");
  public static final Id CUE_OVERVAULT_READY = cue("overvault_ready");
  public static final Id CUE_GUARDED_STRIDE = cue("guarded_stride");
  public static final Id CUE_SNARE = cue("snare");
  public static final Id CUE_WEAK_POINT = cue("weak_point");
  public static final Id CUE_FORESIGHT = cue("foresight");
  public static final Id CUE_SPENT_LORE = cue("spent_lore");
  public static final Id CUE_WITHER_PARRY = cue("wither_parry");
  public static final Id CUE_MIRROR_GUARD = cue("mirror_guard");
  public static final Id CUE_RUBBLE_GUARD = cue("rubble_guard");
  public static final Id CUE_WORKING_GUARD = cue("working_guard");
  public static final Id CUE_MARROW_RIM = cue("marrow_rim");
  public static final Id CUE_ARCANE_AEGIS = cue("arcane_aegis");
  public static final Id CUE_RUNIC_RIPOSTE = cue("runic_riposte");
  public static final Id CUE_UNWEAVING_BASH = cue("unweaving_bash");
  public static final Id CUE_IRON_COUNTER = cue("iron_counter");
  public static final Id CUE_ANVIL_THROW = cue("anvil_throw");
  public static final Id CUE_BULWARK_GOLEM = cue("bulwark_golem");
  public static final Id CUE_BULWARK_FADE = cue("bulwark_fade");
  public static final Id CUE_DISPLACER_BASH = cue("displacer_bash");
  public static final Id CUE_INTERDICTION = cue("interdiction");
  public static final Id CUE_PET_INTERPOSE = cue("pet_interpose");
  public static final Id CUE_PACK_COUNTER = cue("pack_counter");
  public static final Id CUE_RECOIL = cue("recoil");
  public static final Id CUE_PRIMED_SMASH = cue("primed_smash");
  public static final Id CUE_MOMENTUM_BASH = cue("momentum_bash");
  public static final Id CUE_HIVE_GUARD = cue("hive_guard");
  public static final Id CUE_BRAMBLE_BASH = cue("bramble_bash");
  public static final Id CUE_SPIDERS_PARLOUR = cue("spiders_parlour");
  public static final Id CUE_REDOUBT = cue("redoubt");
  public static final Id CUE_REDOUBT_FOLD = cue("redoubt_fold");
  public static final Id CUE_MORTAR_BASH = cue("mortar_bash");
  public static final Id CUE_WARDEN_SHIMMER = cue("warden_shimmer");
  public static final Id CUE_GUARD_SPLIT = cue("guard_split");
  public static final Id CUE_GUARD_FELLED = cue("guard_felled");
  public static final Id CUE_FELLING_BASH = cue("felling_bash");
  public static final Id CUE_HEARTWOOD_BARK = cue("heartwood_bark");
  public static final Id CUE_HEARTWOOD_HARDEN = cue("heartwood_harden");
  public static final Id CUE_GUARDED_SIP = cue("guarded_sip");
  public static final Id CUE_TINCTURE_BASH = cue("tincture_bash");
  public static final Id CUE_ANTIDOTE_RIM = cue("antidote_rim");
  public static final Id CUE_ANTIDOTE_POUR = cue("antidote_pour");
  public static final Id CUE_STOPPED_CLOCK = cue("stopped_clock");
  public static final Id CUE_CLOCK_RESTART = cue("clock_restart");
  public static final Id CUE_HINDSIGHT = cue("hindsight");
  public static final Id CUE_HINDSIGHT_MEND = cue("hindsight_mend");
  public static final Id CUE_SHIELDWRIGHT = cue("shieldwright");
  public static final Id CUE_FIELD_SALVAGE = cue("field_salvage");
  public static final Id CUE_FIELD_PAVISE = cue("field_pavise");
  public static final Id CUE_GROUND_SWELL = cue("ground_swell");
  public static final Id CUE_TURF_RAM = cue("turf_ram");
  public static final Id CUE_MUDSLIDE = cue("mudslide");

  private static final List<Id> HIT_CUES = List.of(
      CUE_HARD_PARRY, CUE_SOFTEN, CUE_BASH_HIT, CUE_CHAIN_CRAFT, CUE_HARNESS_CRAFT, CUE_SHIELD_CRAFT, CUE_COUNTER_PIP,
      CUE_WARD_CATCH, CUE_MIRROR_DULL, CUE_MIRROR_MASTERY, CUE_ARMOR_SPLIT, CUE_ARMOR_REFUSE, CUE_ARMOR_FUSE,
      CUE_STAGGER, CUE_WALL_BRACE, CUE_SHELTERED, CUE_PLANT_READY, CUE_WALL_FALL, CUE_WALL_ABSORB, CUE_CEILING_DEBT,
      CUE_BREAKWATER, CUE_SPINDRIFT_PARRY, CUE_TIDAL_BASH, CUE_PAVISE_DRAW, CUE_EMBER_CATCH, CUE_GHOST_FILL,
      CUE_HELD_SHOT, CUE_INSTINCT_PULSE, CUE_QUARRY_MARK, CUE_HUNKER, CUE_BORROWED_QUIVER, CUE_RICOCHET, CUE_LINEBREAKER, CUE_LINEBREAKER_HIT,
      CUE_OVERVAULT, CUE_OVERVAULT_LAND, CUE_OVERVAULT_READY, CUE_GUARDED_STRIDE, CUE_SNARE,
      CUE_WEAK_POINT, CUE_FORESIGHT, CUE_SPENT_LORE,
      CUE_WITHER_PARRY, CUE_MIRROR_GUARD, CUE_RUBBLE_GUARD, CUE_WORKING_GUARD, CUE_MARROW_RIM,
      CUE_ARCANE_AEGIS, CUE_RUNIC_RIPOSTE, CUE_UNWEAVING_BASH,
      CUE_IRON_COUNTER, CUE_ANVIL_THROW, CUE_BULWARK_GOLEM, CUE_BULWARK_FADE, CUE_DISPLACER_BASH, CUE_INTERDICTION, CUE_PET_INTERPOSE, CUE_PACK_COUNTER,
      CUE_RECOIL, CUE_PRIMED_SMASH, CUE_MOMENTUM_BASH,
      CUE_HIVE_GUARD, CUE_BRAMBLE_BASH, CUE_SPIDERS_PARLOUR, CUE_REDOUBT, CUE_REDOUBT_FOLD, CUE_MORTAR_BASH, CUE_WARDEN_SHIMMER,
      CUE_GUARD_SPLIT, CUE_GUARD_FELLED, CUE_FELLING_BASH, CUE_HEARTWOOD_BARK, CUE_HEARTWOOD_HARDEN,
      CUE_GUARDED_SIP, CUE_TINCTURE_BASH, CUE_ANTIDOTE_RIM, CUE_ANTIDOTE_POUR,
      CUE_STOPPED_CLOCK, CUE_CLOCK_RESTART, CUE_HINDSIGHT, CUE_HINDSIGHT_MEND,
      CUE_SHIELDWRIGHT, CUE_FIELD_SALVAGE, CUE_FIELD_PAVISE,
      CUE_GROUND_SWELL, CUE_TURF_RAM, CUE_MUDSLIDE);

  public static final Id LAYER_PIPS = LayerLook.declare(layer("shield_pips"), LayerLook.pips(0xFFD24A));
  public static final Id LAYER_STUCK_ARROW = LayerLook.declare(layer("stuck_arrow"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_WATER_FILM = LayerLook.declare(layer("water_film"), LayerLook.tint(Id.minecraft("water_still"), 0x993F76E4));
  public static final Id LAYER_BARK = LayerLook.declare(layer("bark_plates"), LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44).withCount());
  public static final Id LAYER_PATCH = LayerLook.declare(layer("shield_patch"), LayerLook.item(LayerLook.Anchor.OFF_HAND));
  public static final Id LAYER_ARMOR_CRACK = LayerLook.declare(layer("armor_crack"), LayerLook.ARMOR_CRACK);
  public static final Id LAYER_BLEED = LayerLook.declare(layer("bleed_drip"), LayerLook.NONE);
  public static final Id LAYER_SNARE = LayerLook.declare(layer("snare_rope"), LayerLook.tint(Id.minecraft("cobweb"), 0xE0FFFFFF));

  public static final Binding PLANT = bind(Id.adapt("blocking/plant"), VanillaAction.SNEAK, Gesture.RELEASE,
      Id.adapt("blocking/upgrade/living_wall"));
  public static final Binding SPLIT = bind(Id.adapt("blocking/split"), VanillaAction.DROP, Gesture.PRESS,
      Id.adapt("blocking/multiarmor"));

  public static final Id KERNEL_BASH = Id.adapt("blocking/bash_lunge");
  public static final Id KERNEL_SLIP = Id.adapt("blocking/parry_slip");
  public static final Id KERNEL_BLINK = Id.adapt("blocking/rift_blink");
  public static final Id KERNEL_STRIDE = Id.adapt("blocking/guarded_stride");
  public static final Id KERNEL_WING_JUMP = Id.adapt("blocking/wing_jump");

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
      CustomItem.builder(AdaptIds.Items.NETHERITE_SHIELD, Id.minecraft("shield"))
          .maxDamage(BlockingPhalanxCrafter.NETHERITE_SHIELD_MAX_DURABILITY).build();

  private BlockingDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.particle(new ParticleDefinition(GUARD_SPARK, "blocking_spark", ParticleDefinition.Motion.SPARK, 8,
        0.12F, 0.02F, ParticleDefinition.Tint.SKILL, true, Particles.CRIT));
    declarations.particle(new ParticleDefinition(WARD_GLYPH, "blocking_glyph", ParticleDefinition.Motion.RISE, 20,
        0.15F, 0.1F, ParticleDefinition.Tint.SKILL, true, Particles.ENCHANT));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.SHADOW_DOUBLE, EntityKind.DECOY,
        Id.minecraft("armor_stand")));
    declarations.palette(new SkillPalette(SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("crit"), GUARD_SPARK, null),
        new SkillPalette.Swap(Id.minecraft("enchanted_hit"), GUARD_SPARK, Rgb.of(0x9FC6FF)),
        new SkillPalette.Swap(Id.minecraft("end_rod"), WARD_GLYPH, null),
        new SkillPalette.Swap(Id.minecraft("wax_on"), WARD_GLYPH, Rgb.of(0xF2B15A)),
        new SkillPalette.Swap(Id.minecraft("enchant"), WARD_GLYPH, null))));
    for (Id cue : List.of(CUE_PARRY, CUE_DEFLECT, CUE_BASH, CUE_COVER, CUE_COUNTER, CUE_BASTION, CUE_INTERPOSE,
        CUE_MULTI_ARMOR, CUE_WARD_WALL, CUE_SHIELDBEARERS_PACK, CUE_NOVA, CUE_RIFT_TEAR,
        CUE_STUN, CUE_SWARM, CUE_CURVE, CUE_SLASH, CUE_STREAM,
        CUE_FREEZE, CUE_CLANG, CUE_MULTI_ARMOR_FOLD, CUE_TEMPER, CUE_RESOLVE, CUE_INFERNAL_BASH,
        CUE_SAP, CUE_SHIELD_FLOW)) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Id cue : HIT_CUES) {
      declarations.cue(cue, CueSource.renderer());
    }
    declarations.sound(new SoundDefinition(SOUND_PARRY, Id.minecraft("block.amethyst_block.resonate")));
    declarations.sound(new SoundDefinition(SOUND_FOLD, Id.minecraft("item.armor.equip_elytra")));
    declarations.sound(new SoundDefinition(SOUND_UNFOLD, Id.minecraft("item.armor.equip_elytra")));
    declarations.sound(new SoundDefinition(SOUND_CLANG, Id.minecraft("block.anvil.land")));
    for (Binding binding : List.of(PLANT, SPLIT)) {
      declarations.binding(binding);
    }
    declarations.motion(KERNEL_BASH, GuardKernels.bashLunge());
    declarations.motion(KERNEL_SLIP, GuardKernels.slip());
    declarations.motion(KERNEL_BLINK, GuardKernels.blink());
    declarations.motion(KERNEL_STRIDE, GuardKernels.stride());
    declarations.motion(KERNEL_WING_JUMP, GuardKernels.wingJump());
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
