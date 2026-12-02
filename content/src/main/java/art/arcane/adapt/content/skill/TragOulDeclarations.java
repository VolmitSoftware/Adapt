package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.tragoul.TragoulShift;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.item.RegisteredItems;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** What TragOul declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class TragOulDeclarations {
  public static final Id SKILL = Id.adapt("tragoul");

  public static final Id CUE_THORNS = cue("thorns");
  public static final Id CUE_BLOOD_WAVE = cue("blood_wave");
  public static final Id CUE_DRAIN = cue("drain");
  public static final Id CUE_LANCE_HIT = cue("lance_hit");
  public static final Id CUE_PACT = cue("pact");
  public static final Id CUE_NOVA = cue("nova");
  public static final Id CUE_HIT_FLASH = cue("hit_flash");
  public static final Id CUE_SIPHON = cue("siphon");
  public static final Id CUE_RISE = cue("rise");
  public static final Id CUE_ROLE_SWITCH = cue("role_switch");
  public static final Id CUE_MARROW_CRACK = cue("marrow_crack");
  public static final Id CUE_PLAGUE_JUMP = cue("plague_jump");
  public static final Id CUE_CURSE = cue("curse");
  public static final Id CUE_SPIRIT_SAVE = cue("spirit_save");
  public static final Id CUE_RESERVOIR = cue("reservoir");
  public static final Id CUE_BLOOD_KNUCKLES = cue("blood_knuckles");
  public static final Id CUE_WITHER_BLOOD = cue("wither_blood");
  public static final Id CUE_BLOOD_TRAIL = cue("blood_trail");
  public static final Id CUE_BLOOD_MORTAR = cue("blood_mortar");
  public static final Id CUE_BONE_WALL = cue("bone_wall");
  public static final Id CUE_DEATH_SWING = cue("death_swing");
  public static final Id CUE_FLIGHT_RESPONSE = cue("flight_response");
  public static final Id CUE_PEARL_GRAVE = cue("pearl_grave");
  public static final Id CUE_GRAVE = cue("shallow_grave");
  public static final Id CUE_REASSEMBLE = cue("reassemble");
  public static final Id CUE_VOID_RITES = cue("void_rites");
  public static final Id CUE_BALLAST = cue("ballast");
  public static final Id CUE_BURIAL = cue("burial");
  public static final Id CUE_ARMED = cue("armed");
  public static final Id CUE_SENTINEL_POST = cue("sentinel_post");
  public static final Id CUE_BRIAR_THORNS = cue("briar_thorns");
  public static final Id CUE_STONE_THORNS = cue("stone_thorns");
  public static final Id CUE_SICKNESS_THORNS = cue("sickness_thorns");
  public static final Id CUE_CURSE_GLYPHS = cue("curse_glyphs");
  public static final Id CUE_FED_FLAMES = cue("fed_flames");
  public static final Id CUE_GROWTH_WAVE = cue("growth_wave");
  public static final Id CUE_FISH_SCALES = cue("fish_scales");
  public static final Id CUE_BONE_BLOCK_CRACK = cue("bone_block_crack");
  public static final Id CUE_GHOST_BOW = cue("ghost_bow");
  public static final Id CUE_SOUL_ARROW = cue("soul_arrow");
  public static final Id CUE_BLOOD_LANCE = cue("blood_lance");
  public static final Id CUE_FIST_LANCE = cue("fist_lance");
  public static final Id CUE_TRACKING_LANCE = cue("tracking_lance");
  public static final Id CUE_GOLEM_NOVA = cue("golem_nova");
  public static final Id CUE_INSCRIBE = cue("inscribe");
  public static final Id CUE_PACT_SHIELD = cue("pact_shield");
  public static final Id CUE_PAIN_PLATING = cue("pain_plating");
  public static final Id CUE_PET_LINK = cue("pet_link");
  public static final Id CUE_COUNTER_LASH = cue("counter_lash");
  public static final Id CUE_PLAGUE_VINTNER = cue("plague_vintner");
  public static final Id CUE_DARK_SLASH = cue("dark_slash");
  public static final Id CUE_RIFT_DRAIN = cue("rift_drain");
  public static final Id CUE_SEEP_STAIN = cue("seep_stain");
  public static final Id CUE_OWNER_TRAIL = cue("owner_trail");
  public static final Id CUE_SIPHON_LINK = cue("siphon_link");
  public static final Id CUE_SOUL_SOIL = cue("soul_soil");
  public static final Id CUE_SPLINTERS = cue("splinters");
  public static final Id CUE_WHIFF = cue("whiff");
  public static final Id CUE_PACT_ALL_IN = cue("pact_all_in");
  public static final Id CUE_GLOBE_CROWD = cue("globe_crowd");
  public static final Id CUE_BLOOD_PICKUP = cue("blood_pickup");
  public static final Id CUE_HURT_SOUL = cue("hurt_soul");
  public static final Id CUE_SECOND_WIND = cue("second_wind");
  public static final Id CUE_DEATH_DRAIN = cue("death_drain");
  public static final Id CUE_BONE_TREAT = cue("bone_treat");
  public static final Id CUE_DRAG_CURSE = cue("drag_curse");
  public static final Id CUE_FIELD_PLUCK = cue("field_pluck");
  public static final Id CUE_SKULL_EMBER = cue("skull_ember");
  public static final Id CUE_WITHER_SMOKE = cue("wither_smoke");
  public static final Id CUE_WITHER_FLASH = cue("wither_flash");
  public static final Id CUE_BLEED_DRIPS = cue("bleed_drips");
  public static final Id CUE_FRAILTY_DRIPS = cue("frailty_drips");
  public static final Id CUE_STOLEN_SECONDS = cue("stolen_seconds");
  public static final Id CUE_GRAVE_PAGE = cue("grave_page");
  public static final Id CUE_FOSSIL = cue("fossil");
  public static final Id CUE_BOTTLING = cue("bottling");
  public static final Id CUE_MARROW_LAPIS = cue("marrow_lapis");
  public static final Id CUE_LANCE_LAUNCH = cue("lance_launch");
  public static final Id CUE_PEARL_LANDING = cue("pearl_landing");
  public static final Id CUE_BONE_SCATTER = cue("bone_scatter");
  public static final Id CUE_BONE_REGATHER = cue("bone_regather");
  public static final Id CUE_SPIRIT_EXIT = cue("spirit_exit");
  public static final Id CUE_BARB_RETURN = cue("barb_return");
  public static final Id CUE_RIM_SPIKES = cue("rim_spikes");
  public static final Id CUE_MARROW_JAB = cue("marrow_jab");
  public static final Id CUE_BONE_DIG = cue("bone_dig");
  public static final Id CUE_SENSE_PULSE = cue("sense_pulse");
  public static final Id CUE_HEAL_PULSE = cue("heal_pulse");
  public static final Id CUE_MARROW_EMPTY = cue("marrow_empty");
  public static final Id CUE_GLOBE_DROP = cue("globe_drop");
  public static final Id CUE_GLOBE_FADE = cue("globe_fade");
  public static final Id CUE_BONE_BOON = cue("bone_boon");
  public static final Id CUE_PACT_BOON = cue("pact_boon");
  public static final Id CUE_PLAGUE_MARK = cue("plague_mark");
  public static final Id CUE_PLAGUE_SPENT = cue("plague_spent");
  public static final Id CUE_SERVANT_WARD = cue("servant_ward");
  public static final Id CUE_SERVANT_BLIGHT = cue("servant_blight");
  public static final Id CUE_SERVANT_MEND = cue("servant_mend");
  public static final Id CUE_SERVANT_THREAT = cue("servant_threat");
  public static final Id CUE_SERVANT_CRUMBLE = cue("servant_crumble");
  public static final Id CUE_SEA_RISE = cue("sea_rise");
  public static final Id CUE_SKULL_CROWN = cue("skull_crown");
  public static final Id CUE_TIDE_WARD = cue("tide_ward");

  public static final Id LAYER_STUCK_LANCE = LayerLook.declare(layer("stuck_lance"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id LAYER_SERVANT = LayerLook.declare(layer("servant"), LayerLook.tint(Id.minecraft("bone_block_side"), 0x50A0182A));
  public static final Id LAYER_MARROW = LayerLook.declare(layer("marrow"), LayerLook.pips(0xE8E0C8));
  public static final Id LAYER_FRAILTY = LayerLook.declare(layer("frailty"), LayerLook.tint(Id.minecraft("soul_sand"), 0xB0302830));
  public static final Id LAYER_SPIRIT = LayerLook.declare(layer("spirit"), LayerLook.aura(0x7FFFD4));
  public static final Id LAYER_BLOOD_KNUCKLES = LayerLook.declare(layer("blood_knuckles"), LayerLook.pips(0xB01818));
  public static final Id LAYER_SEA_SERVANT = LayerLook.declare(layer("sea_servant"), LayerLook.aura(0x3F76E4));
  public static final Id LAYER_MARROW_JAB = LayerLook.declare(layer("marrow_jab"), LayerLook.aura(0xE8E0C8));
  public static final Id LAYER_SPIKED_RIM = LayerLook.declare(layer("spiked_rim"), LayerLook.item(LayerLook.Anchor.OFF_HAND));
  public static final Id LAYER_TIDE_WARD = LayerLook.declare(layer("tide_ward"), LayerLook.tint(Id.minecraft("water_still"), 0x993F76E4));
  public static final Id LAYER_SPLINTERS = LayerLook.declare(layer("splinters"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id LAYER_BONE_BLOCK_MARROW = LayerLook.declare(layer("bone_block_marrow"), LayerLook.pips(0xE8E0C8));
  public static final Id LAYER_PAIN_PLATING = LayerLook.declare(layer("pain_plating"), LayerLook.tint(Id.minecraft("iron_block"), 0xCCE0E0E0));
  public static final Id ANCHOR_SENTINEL = Id.adapt("tragoul/sentinel");

  public static final String MARK_CHANNEL_DEATH_SENSE = "tragoul-death-sense";
  public static final String MARK_CHANNEL_HOUNDS = "tragoul-bone-hounds";
  public static final String MARK_CHANNEL_STUDIED = "tragoul-studied-lance";
  public static final String MARK_CHANNEL_IRON_POST = "tragoul-raised-by-iron";

  public static final Id KERNEL_FLIGHT_RESPONSE = Id.adapt("tragoul/flight_response");
  public static final Id KERNEL_SHIFT = Id.adapt("tragoul/shift");

  public static final CustomItem.Definition<CustomItem.Plain> BLOOD_GLOBE =
      CustomItem.builder(AdaptIds.Items.BLOOD_GLOBE, Id.minecraft("magma_cream")).build();
  public static final CustomItem.Definition<CustomItem.Plain> BONE_GLOBE =
      CustomItem.builder(AdaptIds.Items.BONE_GLOBE, Id.minecraft("snowball")).build();

  public static final CustomEffect.Definition FRAILTY = CustomEffect.builder(AdaptIds.Effects.FRAILTY,
      Id.minecraft("weakness")).category(EffectCategory.HARMFUL).color(new Rgb(214, 206, 180))
      .modifier(Attributes.ATTACK_DAMAGE, -4D, AttributeOperation.ADD_VALUE).build();
  /** Frailty past the slowness unlock: the weakness and the slowness on one effect with one icon. */
  public static final CustomEffect.Definition HEAVY_FRAILTY = CustomEffect.builder(AdaptIds.Effects.HEAVY_FRAILTY,
      Id.minecraft("weakness")).category(EffectCategory.HARMFUL).color(new Rgb(168, 160, 132))
      .modifier(Attributes.ATTACK_DAMAGE, -4D, AttributeOperation.ADD_VALUE)
      .modifier(Attributes.MOVEMENT_SPEED, -0.15D, AttributeOperation.ADD_MULTIPLIED_TOTAL).build();
  public static final CustomEffect.Definition SPIRIT = CustomEffect.builder(AdaptIds.Effects.SPIRIT,
      Id.minecraft("invisibility")).category(EffectCategory.BENEFICIAL).color(new Rgb(168, 178, 186)).build();

  public static final CustomBlock.Definition<CustomBlock.Plain> BONE_WALL =
      CustomBlock.builder(AdaptIds.Blocks.BONE_WALL, Id.minecraft("bone_block")).temporary().state("phase", 4).build();
  public static final CustomBlock.Definition<CustomBlock.Plain> SHALLOW_GRAVE =
      CustomBlock.builder(AdaptIds.Blocks.SHALLOW_GRAVE, Id.minecraft("coarse_dirt")).temporary().seeThrough().build();

  private TragOulDeclarations() {
  }

  /** A blood globe stack: magma cream on Bukkit, the registered globe on modded servers. */
  public static boolean isBloodGlobe(ItemRef stack) {
    return RegisteredItems.baseOrRegistered(stack, BLOOD_GLOBE);
  }

  /** A bone globe stack: a snowball on Bukkit, the registered globe on modded servers. */
  public static boolean isBoneGlobe(ItemRef stack) {
    return RegisteredItems.baseOrRegistered(stack, BONE_GLOBE);
  }

  public static void declare(Declarations declarations) {
    for (Id id : List.of(CUE_THORNS, CUE_BLOOD_WAVE, CUE_DRAIN, CUE_LANCE_HIT, CUE_PACT, CUE_NOVA, CUE_HIT_FLASH,
        CUE_SIPHON, CUE_RISE, CUE_ROLE_SWITCH, CUE_MARROW_CRACK, CUE_PLAGUE_JUMP, CUE_CURSE, CUE_SPIRIT_SAVE, CUE_RESERVOIR,
        CUE_BLOOD_KNUCKLES, CUE_WITHER_BLOOD, CUE_BLOOD_TRAIL, CUE_BLOOD_MORTAR, CUE_DEATH_SWING,
        CUE_FLIGHT_RESPONSE, CUE_PEARL_GRAVE, CUE_REASSEMBLE, CUE_VOID_RITES, CUE_BALLAST, CUE_BURIAL)) {
      declarations.cue(id, CueSource.renderer());
    }
    for (Id id : List.of(CUE_ARMED, CUE_SENTINEL_POST, CUE_BRIAR_THORNS, CUE_STONE_THORNS, CUE_SICKNESS_THORNS,
        CUE_CURSE_GLYPHS, CUE_FED_FLAMES, CUE_GROWTH_WAVE, CUE_FISH_SCALES, CUE_BONE_BLOCK_CRACK, CUE_GHOST_BOW,
        CUE_SOUL_ARROW, CUE_BLOOD_LANCE, CUE_FIST_LANCE, CUE_TRACKING_LANCE, CUE_GOLEM_NOVA, CUE_INSCRIBE,
        CUE_PACT_SHIELD, CUE_PAIN_PLATING, CUE_PET_LINK, CUE_COUNTER_LASH, CUE_PLAGUE_VINTNER, CUE_DARK_SLASH,
        CUE_RIFT_DRAIN, CUE_SEEP_STAIN, CUE_OWNER_TRAIL, CUE_SIPHON_LINK, CUE_SOUL_SOIL, CUE_SPLINTERS, CUE_WHIFF,
        CUE_SKULL_EMBER, CUE_WITHER_SMOKE, CUE_WITHER_FLASH, CUE_BLEED_DRIPS, CUE_FRAILTY_DRIPS, CUE_STOLEN_SECONDS,
        CUE_GRAVE_PAGE, CUE_FOSSIL, CUE_BOTTLING, CUE_MARROW_LAPIS, CUE_PACT_ALL_IN, CUE_GLOBE_CROWD,
        CUE_BLOOD_PICKUP, CUE_HURT_SOUL, CUE_SECOND_WIND, CUE_DEATH_DRAIN, CUE_BONE_TREAT, CUE_DRAG_CURSE,
        CUE_FIELD_PLUCK)) {
      declarations.cue(id, CueSource.renderer());
    }
    for (Id id : List.of(CUE_LANCE_LAUNCH, CUE_PEARL_LANDING, CUE_BONE_SCATTER, CUE_BONE_REGATHER, CUE_SPIRIT_EXIT,
        CUE_BARB_RETURN, CUE_RIM_SPIKES, CUE_MARROW_JAB, CUE_BONE_DIG, CUE_SENSE_PULSE, CUE_HEAL_PULSE,
        CUE_MARROW_EMPTY, CUE_GLOBE_DROP, CUE_GLOBE_FADE, CUE_BONE_BOON, CUE_PACT_BOON, CUE_PLAGUE_MARK,
        CUE_PLAGUE_SPENT, CUE_SERVANT_WARD, CUE_SERVANT_BLIGHT, CUE_SERVANT_MEND, CUE_SERVANT_THREAT,
        CUE_SERVANT_CRUMBLE, CUE_SEA_RISE, CUE_SKULL_CROWN, CUE_TIDE_WARD)) {
      declarations.cue(id, CueSource.renderer());
    }
    declarations.cue(CUE_BONE_WALL, CueSource.renderer().registered());
    declarations.cue(CUE_GRAVE, CueSource.renderer().registered());
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.TRAGOUL_THORNS, Id.minecraft("block.bone_block.break")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.TRAGOUL_DRAIN, Id.minecraft("block.sculk.spread")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.TRAGOUL_HEARTBEAT,
        Id.minecraft("entity.warden.heartbeat")));
    declarations.item(BLOOD_GLOBE);
    declarations.item(BONE_GLOBE);
    declarations.effect(FRAILTY);
    declarations.effect(HEAVY_FRAILTY);
    declarations.effect(SPIRIT);
    declarations.block(BONE_WALL);
    declarations.block(SHALLOW_GRAVE);
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.CORPSE_LANCE, EntityKind.BOLT,
        Id.minecraft("arrow")));
    declarations.motion(KERNEL_FLIGHT_RESPONSE, flightResponse());
    declarations.motion(KERNEL_SHIFT, new TragoulShift());
    declarations.palette(new SkillPalette(SKILL, List.of(
        swap("crit", "bone_shard"),
        swap("dust", "blood_mote"),
        swap("dust_color_transition", "blood_mote"),
        swap("damage_indicator", "blood_drop"),
        swap("soul", "soul_wisp"),
        swap("sculk_soul", "soul_wisp"),
        swap("white_ash", "bone_dust"),
        swap("ash", "bone_dust"),
        swap("spore_blossom_air", "plague"),
        swap("warped_spore", "plague"),
        swap("witch", "plague"),
        swap("end_rod", "bone_shard"),
        swap("totem_of_undying", "blood_mote"))));
  }

  /** Flight Response's Kip-Up push: each jump off the ground pushes along the look; tuning sets the speed. */
  public static MotionAbility flightResponse() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.pressed(VanillaAction.JUMP) || aged.cooldownTicks() > 0 || MotionKernels.takeoffRise(body) < 0.0D) {
        return MotionResult.pass(aged);
      }
      Vec3 look = input.look();
      double speed = tuning.scalar("speed", 0.6D);
      double lift = tuning.scalar("lift", 0.0D);
      return MotionResult.act(aged.withCooldown(4), new Vec3(look.x() * speed, look.y() * speed + lift, look.z() * speed))
          .withCue(FxCue.of(CUE_FLIGHT_RESPONSE));
    };
  }

  private static SkillPalette.Swap swap(String vanilla, String particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), Id.adapt(particle), null);
  }

  private static Id cue(String name) {
    return Id.adapt("tragoul/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("tragoul/" + name);
  }
}
