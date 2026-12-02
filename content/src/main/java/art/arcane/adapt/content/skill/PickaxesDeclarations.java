package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.pickaxe.upgraded.ProspectorsCharge;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


/** What Pickaxes declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class PickaxesDeclarations {
  /** Cues drawn by coded renderers on the client instead of from cue data. */
  private static final Set<Id> CODED = new LinkedHashSet<>();
  public static final Id SKILL = Id.adapt("pickaxe");

  public static final Id CUE_CHISEL = coded("chisel");
  public static final Id CUE_VEIN = coded("vein");
  public static final Id CUE_AUTOSMELT = coded("autosmelt");
  public static final Id CUE_SPAWNER_LIFT = coded("spawner_lift");
  public static final Id CUE_SONAR = coded("sonar");
  public static final Id CUE_BORE = coded("bore");
  public static final Id CUE_BLAST = coded("blast");
  public static final Id CUE_STONE_CRUMBLE = coded("stone_crumble");
  public static final Id CUE_TUNNEL_BUILDER = coded("tunnel_builder");
  public static final Id CUE_ROCKSLIDE = coded("rockslide");
  public static final Id CUE_STONE_LISTENER = coded("stone_listener");
  public static final Id CUE_QUENCH_STRIKE = coded("quench_strike");
  public static final Id CUE_SHIELD_PROP = coded("shield_prop");
  public static final Id CUE_CHARGE_FUSE = coded("charge_fuse");
  public static final Id CUE_DRY_HOLD = coded("dry_hold");
  public static final Id CUE_DRY_RELEASE = coded("dry_release");
  public static final Id CUE_DEEP_CORE = coded("deep_core");
  public static final Id CUE_MEND_SPARK = coded("mend_spark");
  public static final Id CUE_PACT_BAND = coded("pact_band");
  public static final Id CUE_POLISH_GLINT = coded("polish_glint");
  public static final Id CUE_REWIND = coded("rewind");
  public static final Id CUE_WHETSTONE = coded("whetstone");
  public static final Id CUE_POTION_RUN = coded("potion_run");
  public static final Id CUE_PICK_POINT = coded("pick_point");
  public static final Id CUE_HAFTED_CLEAVE = coded("hafted_cleave");
  public static final Id CUE_TEAR_SWAP = coded("tear_swap");
  public static final Id CUE_FRACTURE = coded("fracture");
  public static final Id CUE_DEEPSLATE_DUST = coded("deepslate_dust");
  public static final Id CUE_SOFT_CRUMBS = coded("soft_crumbs");
  public static final Id CUE_SHROOM_MOTES = coded("shroom_motes");
  public static final Id CUE_BLAZE_DRIP = coded("blaze_drip");
  public static final Id CUE_BOOK_GLINT = coded("book_glint");
  public static final Id CUE_REGROW = coded("regrow");
  public static final Id CUE_GLOBE_POP = coded("globe_pop");
  public static final Id CUE_MUFFLE = coded("muffle");
  public static final Id CUE_SIEVE_PUFF = coded("sieve_puff");
  public static final Id CUE_TROPHY_BURST = coded("trophy_burst");
  public static final Id CUE_STONE_DUST_ARMS = coded("stone_dust_arms");
  public static final Id CUE_KNUCKLE_BURST = coded("knuckle_burst");
  public static final Id CUE_PLATES_SHATTER = coded("plates_shatter");
  public static final Id CUE_STONE_FLAKES = coded("stone_flakes");
  public static final Id CUE_SHIELD_DUST = coded("shield_dust");
  public static final Id CUE_QUAKE_BRACE = coded("quake_brace");
  public static final Id CUE_BLOOD_THREAD = coded("blood_thread");
  public static final Id CUE_MOTE = coded("mote");
  public static final Id CUE_HEAL_THREAD = coded("heal_thread");
  public static final Id CUE_MEND_ARC = coded("mend_arc");
  public static final Id CUE_SLOT_HOP = coded("slot_hop");
  public static final Id CUE_ORB_STREAK = coded("orb_streak");
  public static final Id CUE_INGOT_PATCH = coded("ingot_patch");
  public static final Id CUE_BLOCK_MERGE = coded("block_merge");
  public static final Id CUE_ROCK_TRAIL = coded("rock_trail");
  public static final Id CUE_BARK_CHIPS = coded("bark_chips");
  public static final Id CUE_PIGLIN_NOD = coded("piglin_nod");
  public static final Id CUE_CHIP_MEND = coded("chip_mend");
  public static final Id CUE_CHISEL_POP = coded("chisel_pop");
  public static final Id CUE_CHISEL_SEAL = coded("chisel_seal");
  public static final Id CUE_CHISEL_SCUFF = coded("chisel_scuff");
  public static final Id CUE_CHISEL_SHATTER = coded("chisel_shatter");
  public static final Id CUE_CHIP_POP = coded("chip_pop");
  public static final Id CUE_BORE_START = coded("bore_start");
  public static final Id CUE_BORE_HEAVE = coded("bore_heave");
  public static final Id CUE_BORE_CRUMB = coded("bore_crumb");
  public static final Id CUE_MOLTEN_CRUMB = coded("molten_crumb");
  public static final Id CUE_VEIN_CRUMB = coded("vein_crumb");
  public static final Id CUE_SHAFT_CRUMB = coded("shaft_crumb");
  public static final Id CUE_BACKFILL = coded("backfill");
  public static final Id CUE_HIDDEN_VEIN = coded("hidden_vein");
  public static final Id CUE_LODE_RING = coded("lode_ring");
  public static final Id CUE_SPAWNER_SOUL = coded("spawner_soul");
  public static final Id CUE_SPAWNER_FIZZLE = coded("spawner_fizzle");
  public static final Id CUE_FUSE_SMOKE = coded("fuse_smoke");
  public static final Id CUE_SENSE_DRAW = coded("sense_draw");
  public static final Id CUE_SENSE_EMPTY = coded("sense_empty");
  public static final Id CUE_COST_FAIL = coded("cost_fail");
  public static final Id CUE_SMELT_GLINT = coded("smelt_glint");
  public static final Id CUE_QUARRY_SURGE = coded("quarry_surge");
  public static final Id CUE_PACT_SNAP = coded("pact_snap");
  public static final Id CUE_SKIN_STACK = coded("skin_stack");
  public static final Id CUE_SKIN_CAP = coded("skin_cap");
  public static final Id CUE_VEIN_CROWN = coded("vein_crown");
  public static final Id CUE_CLIMB_KICK = coded("climb_kick");
  public static final Id CUE_RUSH_KICK = coded("rush_kick");
  public static final Id CUE_LAVA_SEAL = coded("lava_seal");
  public static final Id CUE_PIT_SNAP = coded("pit_snap");
  public static final Id CUE_ROCKSLIDE_IMPACT = coded("rockslide_impact");
  public static final Id CUE_SEAM_LINE = coded("seam_line");
  public static final Id CUE_PACK_FULL = coded("pack_full");
  public static final Id CUE_SPAWNER_DROP = coded("spawner_drop");
  public static final Id CUE_GOLEM_SMELT = coded("golem_smelt");
  public static final Id CUE_ENDER_STOW = coded("ender_stow");
  public static final Id CUE_BORE_BUBBLES = coded("bore_bubbles");
  public static final Id CUE_ORB_GATHER = coded("orb_gather");
  public static final Id CUE_LLAMA_PACK = coded("llama_pack");
  public static final Id CUE_RELIC_APPRAISE = coded("relic_appraise");
  public static final Id CUE_SPARE_TOSS = coded("spare_toss");

  /** Prospector's Charge pressed against a face: a lit bundle whose {@code fuse} state burns down 0 to 3. */
  public static final CustomBlock.Definition<CustomBlock.Plain> CHARGE = CustomBlock
      .builder(AdaptIds.Blocks.CHARGE, Id.minecraft("tnt"))
      .temporary().unbreakableByOthers().noCollision().light(6).state("fuse", 4).build();

  public static final Id LAYER_STONE_PLATES = LayerLook.declare(Id.adapt("pickaxe/stone_plates"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0).withCount());
  public static final Id LAYER_SLUNG_SHIELD = LayerLook.declare(Id.adapt("pickaxe/slung_shield"), LayerLook.item(LayerLook.Anchor.BACK));

  public static final Id BIND_SEAM_LEAP = Id.adapt("pickaxe/seam_leap");
  public static final Id BIND_ORE_RUSH = Id.adapt("pickaxe/ore_rush");

  public static final Id KERNEL_SEAM_LEAP = Id.adapt("pickaxe/seam_leap");
  public static final Id KERNEL_ORE_RUSH = Id.adapt("pickaxe/ore_rush");
  public static final Id KERNEL_DROP_SHAFT = Id.adapt("pickaxe/drop_shaft");

  private static final MotionAbility SEAM_LEAP = AxeKernels.pull(BIND_SEAM_LEAP);
  private static final MotionAbility ORE_RUSH = AxeKernels.sprintBurst(BIND_ORE_RUSH);
  private static final MotionAbility DROP_SHAFT = AxeKernels.cushion();

  private PickaxesDeclarations() {
  }

  /** Key bindings; each follows a vanilla action or a default key until the player rebinds it. */
  public static final class Bindings {
    public static final Binding SEAM_LEAP = Binding.builder(BIND_SEAM_LEAP, VanillaAction.USE).category(SKILL)
        .owner(BindingOwners.pair("pickaxe", "agility", AbilitySlot.THIRD)).build();
    public static final Binding ORE_RUSH = Binding.builder(BIND_ORE_RUSH, VanillaAction.SPRINT).category(SKILL)
        .owner(BindingOwners.pair("pickaxe", "agility", AbilitySlot.SECOND)).build();
    public static final Binding CHISEL = Binding.builder(coded("chisel"), VanillaAction.USE).category(SKILL)
        .owner(coded("chisel"))
        .owner(BindingOwners.pair("pickaxe", "ranged", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("pickaxe", "axes", AbilitySlot.FIRST))
        .owner(BindingOwners.pair("pickaxe", "discovery", AbilitySlot.THIRD))
        .owner(BindingOwners.pair("pickaxe", "golemancy", AbilitySlot.SECOND))
        .build();
    public static final Binding QUARRY_SENSE = Binding.builder(Id.adapt("pickaxe/quarry_sense"), VanillaAction.USE)
        .category(SKILL)
        .owner(Id.adapt("pickaxe/quarry_sense"))
        .owner(BindingOwners.pair("pickaxe", "chronos", AbilitySlot.THIRD))
        .owner(BindingOwners.pair("pickaxe", "herbalism", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("pickaxe", "seaborne", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("pickaxe", "discovery", AbilitySlot.FIRST))
        .build();
    public static final Binding MINING_STANCE = Binding.builder(Id.adapt("pickaxe/mining_stance"), VanillaAction.SNEAK)
        .category(SKILL).gesture(Gesture.HOLD)
        .owner(Id.adapt("pickaxe/veinminer"))
        .owner(Id.adapt("pickaxe/tunnel_bore"))
        .owner(Id.adapt("pickaxe/silk_spawner"))
        .owner(Id.adapt("pickaxe/upgrade/motherlode"))
        .owner(BindingOwners.pair("pickaxe", "architect", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("pickaxe", "excavation", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("pickaxe", "axes", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("pickaxe", "herbalism", AbilitySlot.THIRD))
        .owner(BindingOwners.pair("pickaxe", "nether", AbilitySlot.FIRST))
        .owner(BindingOwners.pair("pickaxe", "enchanting", AbilitySlot.FIRST))
        .build();

    private Bindings() {
    }
  }


  /** A cue of this skill drawn by a coded renderer. */
  private static Id coded(String name) {
    Id id = Id.adapt("pickaxe/" + name);
    CODED.add(id);
    return id;
  }

  private static CueSource source(Id cue) {
    return CODED.contains(cue) ? CueSource.renderer() : CueSource.data();
  }

  public static void declare(Declarations declarations) {
    declarations.item(ProspectorsCharge.ITEM);
    Set<Id> declared = new HashSet<>();
    declarations.effect(CustomEffect.builder(AdaptIds.Effects.STONE_SKIN, Id.minecraft("resistance"))
        .category(EffectCategory.BENEFICIAL)
        .color(new Rgb(128, 128, 128))
        .build());

    declarations.block(CHARGE);
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.PICKAXE_QUENCH, Id.minecraft("block.lava.extinguish")));

    for (Id cue : List.of(CUE_CHISEL, CUE_VEIN, CUE_AUTOSMELT, CUE_SPAWNER_LIFT, CUE_SONAR, CUE_BORE, CUE_BLAST,
        CUE_STONE_CRUMBLE, CUE_TUNNEL_BUILDER, CUE_ROCKSLIDE,
        CUE_STONE_LISTENER, CUE_QUENCH_STRIKE, CUE_SHIELD_PROP)) {
      declarations.cue(cue, source(cue));
      declared.add(cue);
    }

    for (Binding binding : List.of(Bindings.SEAM_LEAP, Bindings.ORE_RUSH, Bindings.CHISEL,
        Bindings.QUARRY_SENSE, Bindings.MINING_STANCE)) {
      declarations.binding(binding);
    }

    declarations.motion(KERNEL_SEAM_LEAP, SEAM_LEAP);
    declarations.motion(KERNEL_ORE_RUSH, ORE_RUSH);
    declarations.motion(KERNEL_DROP_SHAFT, DROP_SHAFT);

    for (Id cue : CODED) {
      if (declared.add(cue)) {
        declarations.cue(cue, CueSource.renderer());
      }
    }
    declarations.palette(new SkillPalette(SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("crit"), Id.adapt("rock_chip"), null),
        new SkillPalette.Swap(Id.minecraft("block"), Id.adapt("rock_chip"), null),
        new SkillPalette.Swap(Id.minecraft("wax_on"), Id.adapt("ore_glint"), null),
        new SkillPalette.Swap(Id.minecraft("wax_off"), Id.adapt("ore_glint"), null),
        new SkillPalette.Swap(Id.minecraft("glow"), Id.adapt("ore_glint"), null),
        new SkillPalette.Swap(Id.minecraft("flame"), Id.adapt("ember"), null),
        new SkillPalette.Swap(Id.minecraft("lava"), Id.adapt("ember"), null),
        new SkillPalette.Swap(Id.minecraft("electric_spark"), Id.adapt("forge_spark"), null))));
  }
}
