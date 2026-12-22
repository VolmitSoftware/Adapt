package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.taming.upgraded.BeastmastersWhistle;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.content.adaptation.taming.MountKernels;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Taming declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class TamingDeclarations {
  public static final Id SKILL = Id.adapt("taming");

  public static final Id BOND = Id.adapt("bond");
  public static final Id PAW = Id.adapt("paw");

  public static final Id CUE_AURA = cue("aura");
  public static final Id CUE_RECALL = cue("recall");
  public static final Id CUE_TETHER = cue("tether");
  public static final Id CUE_CHARGE = cue("charge");
  public static final Id CUE_COMMAND = cue("command");
  public static final Id CUE_INTERCEPT = cue("intercept");
  public static final Id CUE_TOTEM = cue("totem");
  public static final Id CUE_FLARE = cue("bond_flare");
  public static final Id CUE_PACK_OF_IRON = cue("pack_of_iron");
  public static final Id CUE_RIFT_TEAR = cue("rift_tear");
  public static final Id CUE_DIG = cue("dig");
  public static final Id CUE_SPLAT = cue("splat");
  public static final Id CUE_GROWL = cue("growl");
  public static final Id CUE_ASSEMBLE = cue("assemble");
  public static final Id CUE_BREATH = cue("breath");
  public static final Id CUE_SHARPEN = cue("sharpen");
  public static final Id CUE_MEND = cue("mend");
  public static final Id CUE_CALM = cue("calm");
  public static final Id CUE_BLADE_STREAK = cue("blade_streak");
  public static final Id CUE_STONE_FLECKS = cue("stone_flecks");
  public static final Id CUE_BUBBLE_TRAIL = cue("bubble_trail");
  public static final Id CUE_COOK_SMOKE = cue("cook_smoke");
  public static final Id CUE_GLYPH_LIFT = cue("glyph_lift");
  public static final Id CUE_STONE_BACK = cue("stone_back");
  public static final Id CUE_WARD_GLYPH = cue("ward_glyph");
  public static final Id CUE_RED_PULSE = cue("red_pulse");
  public static final Id CUE_PACK_MIGHT = cue("pack_might");
  public static final Id CUE_VIGOR = cue("vigor");
  public static final Id CUE_STABLE_BIAS = cue("stable_bias");
  public static final Id CUE_BATTLE_BOND = cue("battle_bond");
  public static final Id CUE_FETCH_PICKUP = cue("fetch_pickup");
  public static final Id CUE_STRIDER_EMBER = cue("strider_ember");
  public static final Id CUE_MOUNTED_STRIKE = cue("mounted_strike");
  public static final Id CUE_MOUNT_GUARD = cue("mount_guard");
  public static final Id CUE_PAIN_SPLIT = cue("pain_split");
  public static final Id CUE_EMPATHY = cue("empathy");
  public static final Id CUE_ALPHA_BOOST = cue("alpha_boost");
  public static final Id CUE_ARMOR_GLANCE = cue("armor_glance");
  public static final Id CUE_PACK_BOUNCE = cue("pack_bounce");
  public static final Id CUE_PACK_SMASH = cue("pack_smash");
  public static final Id CUE_DISARM_SNAP = cue("disarm_snap");
  public static final Id CUE_CATAPULT_BURST = cue("catapult_burst");
  public static final Id CUE_SMOKE_COVER = cue("smoke_cover");
  public static final Id CUE_QUICKSTEP = cue("quickstep");
  public static final Id CUE_LIVING_SHIELDS = cue("living_shields");
  public static final Id CUE_PHALANX = cue("phalanx");
  public static final Id CUE_ANSWERING_PACK = cue("answering_pack");
  public static final Id CUE_AVENGE_STRIKE = cue("avenge_strike");
  public static final Id CUE_CUTPURSE = cue("cutpurse");
  public static final Id CUE_DOSED_BITE = cue("dosed_bite");
  public static final Id CUE_FLANK_MARK = cue("flank_mark");
  public static final Id CUE_FROZEN_QUARRY = cue("frozen_quarry");
  public static final Id CUE_CARRION_FEAST = cue("carrion_feast");
  public static final Id CUE_HOGLIN_REFUSE = cue("hoglin_refuse");
  public static final Id CUE_HOGLIN_BOND = cue("hoglin_bond");
  public static final Id CUE_QUARRY_TROPHY = cue("quarry_trophy");
  public static final Id CUE_PACK_LINE = cue("pack_line");
  public static final Id CUE_ANKLE_BITERS = cue("ankle_biters");
  public static final Id CUE_LAVA_FETCH = cue("lava_fetch");
  public static final Id CUE_MULE_STOW = cue("mule_stow");
  public static final Id CUE_VOLLEY_READY = cue("volley_ready");
  public static final Id CUE_FULL_BELLIES = cue("full_bellies");
  public static final Id CUE_GRAZING_HERD = cue("grazing_herd");
  public static final Id CUE_PEDIGREE = cue("pedigree");
  public static final Id CUE_FED_FOR_WAR = cue("fed_for_war");
  public static final Id CUE_SADDLEBAG_STRAP = cue("saddlebag_strap");
  public static final Id CUE_STILLNESS = cue("stillness");
  public static final Id CUE_TIDE_REFUSE = cue("tide_refuse");
  public static final Id CUE_TIDE_BOND = cue("tide_bond");
  public static final Id CUE_DEBT_BORROW = cue("debt_borrow");
  public static final Id CUE_DEBT_DIAL = cue("debt_dial");
  public static final Id CUE_DOSED_DRIP = cue("dosed_drip");
  public static final Id CUE_SECOND_POUR = cue("second_pour");
  public static final Id CUE_SECOND_POUR_CARRY = cue("second_pour_carry");
  public static final Id CUE_CARRIER_FANGS = cue("carrier_fangs");
  public static final Id CUE_LINGER_HAND = cue("linger_hand");
  public static final Id CUE_SCOUT_PACE = cue("scout_pace");
  public static final Id CUE_ORB_CARRY = cue("orb_carry");
  public static final Id CUE_ORB_DELIVER = cue("orb_deliver");
  public static final Id CUE_STEED_MOUNT = cue("steed_mount");
  public static final Id CUE_STEED_TRAMPLE = cue("steed_trample");
  public static final Id CUE_IRON_WARD = cue("iron_ward");
  public static final Id CUE_FANG_GLINT = cue("fang_glint");
  public static final Id CUE_FANG_NICK = cue("fang_nick");
  public static final Id CUE_GUARD_CATCH = cue("guard_catch");
  public static final Id CUE_GUARD_HIT = cue("guard_hit");
  public static final Id CUE_OATH_GUARD = cue("oath_guard");
  public static final Id CUE_PACK_RELAY = cue("pack_relay");
  public static final Id CUE_HOOFED_ROAD = cue("hoofed_road");
  public static final Id CUE_HOME_GUARD = cue("home_guard");
  public static final Id CUE_PACK_PEN = cue("pack_pen");
  public static final Id CUE_OUTRIDER = cue("outrider");
  public static final Id CUE_BLOODIED_AXE = cue("bloodied_axe");
  public static final Id CUE_HURLED_HOUND = cue("hurled_hound");

  private static final List<Id> HIT_CUES = List.of(CUE_BATTLE_BOND, CUE_FETCH_PICKUP,
      CUE_STRIDER_EMBER, CUE_MOUNTED_STRIKE, CUE_MOUNT_GUARD, CUE_PAIN_SPLIT, CUE_EMPATHY, CUE_ALPHA_BOOST,
      CUE_ARMOR_GLANCE, CUE_PACK_BOUNCE, CUE_PACK_SMASH, CUE_DISARM_SNAP, CUE_CATAPULT_BURST,
      CUE_SMOKE_COVER, CUE_QUICKSTEP, CUE_LIVING_SHIELDS, CUE_PHALANX, CUE_ANSWERING_PACK,
      CUE_AVENGE_STRIKE, CUE_CUTPURSE, CUE_DOSED_BITE, CUE_FLANK_MARK, CUE_FROZEN_QUARRY, CUE_CARRION_FEAST,
      CUE_HOGLIN_REFUSE, CUE_HOGLIN_BOND, CUE_QUARRY_TROPHY, CUE_PACK_LINE, CUE_ANKLE_BITERS, CUE_LAVA_FETCH,
      CUE_MULE_STOW, CUE_VOLLEY_READY, CUE_FULL_BELLIES, CUE_GRAZING_HERD, CUE_PEDIGREE, CUE_FED_FOR_WAR, CUE_SADDLEBAG_STRAP,
      CUE_STILLNESS, CUE_TIDE_REFUSE, CUE_TIDE_BOND, CUE_DEBT_BORROW, CUE_DEBT_DIAL, CUE_DOSED_DRIP,
      CUE_SECOND_POUR, CUE_SECOND_POUR_CARRY, CUE_CARRIER_FANGS, CUE_LINGER_HAND, CUE_SCOUT_PACE, CUE_ORB_CARRY, CUE_ORB_DELIVER, CUE_STEED_MOUNT, CUE_STEED_TRAMPLE, CUE_IRON_WARD,
      CUE_FANG_GLINT, CUE_FANG_NICK, CUE_GUARD_CATCH, CUE_GUARD_HIT, CUE_OATH_GUARD, CUE_PACK_RELAY,
      CUE_HOOFED_ROAD, CUE_HOME_GUARD, CUE_PACK_PEN, CUE_OUTRIDER, CUE_BLOODIED_AXE, CUE_HURLED_HOUND);

  public static final Id LAYER_MOUTH = LayerLook.declare(layer("mouth_item"), LayerLook.item(LayerLook.Anchor.MOUTH));
  public static final Id LAYER_ROLE = LayerLook.declare(layer("role_mark"), LayerLook.pips(0x7FFFD4));
  public static final Id LAYER_COLLAR = LayerLook.declare(layer("collar"), LayerLook.NONE);
  public static final Id LAYER_SADDLEBAG = LayerLook.declare(layer("saddlebag"), LayerLook.pips(0x8A6A44));
  public static final Id LAYER_HEAT = LayerLook.declare(layer("heat_shimmer"), LayerLook.NONE);
  public static final Id LAYER_DENT = LayerLook.declare(layer("armor_dent"), LayerLook.ARMOR_CRACK);
  public static final Id LAYER_BARBS = LayerLook.declare(layer("barb_ring"),
      LayerLook.item(LayerLook.Anchor.BACK, Id.minecraft("arrow")).withCount());
  public static final Id LAYER_SQUASH = LayerLook.declare(layer("squash"), LayerLook.NONE);
  public static final Id LAYER_RIBBON = LayerLook.declare(layer("blade_ribbon"), LayerLook.pips(0xC9A8FF));
  public static final Id LAYER_BREATH_SPENT = LayerLook.declare(layer("breath_spent"), LayerLook.pips(0x8A8F99));
  public static final Id LAYER_GUARDED = LayerLook.declare(layer("guarded_crouch"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0));

  public static final Id BIND_CHARGE = Id.adapt("taming/charge");
  public static final Binding CHARGE = Binding.builder(BIND_CHARGE, VanillaAction.SPRINT).category(SKILL)
      .gesture(Gesture.PRESS).owner(Id.adapt("tame/mounted_tactics")).build();

  public static final Id KERNEL_MOUNT = Id.adapt("taming/mount");
  public static final Id KERNEL_STEED = Id.adapt("taming/iron_steed");
  public static final Id KERNEL_SWIM = Id.adapt("taming/sea_legs");
  public static final Id KERNEL_SCOUT = Id.adapt("taming/scout_mount");

  public static final Id SOUND_WHISTLE = Id.adapt("taming.whistle");
  public static final Id SOUND_RECALL = Id.adapt("taming.recall");

  private TamingDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(BeastmastersWhistle.ITEM);
    declarations.particle(new ParticleDefinition(BOND, "taming_ribbon", ParticleDefinition.Motion.RIBBON, 14, 0.15F, 0.05F,
        ParticleDefinition.Tint.SKILL, true, Particles.HEART));
    declarations.particle(new ParticleDefinition(PAW, "taming_mote", ParticleDefinition.Motion.DECAL, 30, 0.25F, 0.25F,
        ParticleDefinition.Tint.SKILL, false, Particles.HAPPY_VILLAGER));
    declarations.palette(new SkillPalette(SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("heart"), BOND, null),
        new SkillPalette.Swap(Id.minecraft("happy_villager"), PAW, null),
        new SkillPalette.Swap(Id.minecraft("composter"), PAW, Rgb.of(0x8FD16A)),
        new SkillPalette.Swap(Id.minecraft("end_rod"), BOND, Rgb.of(0xFFD27A)),
        new SkillPalette.Swap(Id.minecraft("totem_of_undying"), BOND, Rgb.of(0xF5E663)))));
    for (Id cue : List.of(CUE_AURA, CUE_RECALL, CUE_TETHER, CUE_CHARGE, CUE_COMMAND, CUE_INTERCEPT, CUE_TOTEM,
        CUE_FLARE, CUE_PACK_OF_IRON, CUE_RIFT_TEAR, CUE_DIG, CUE_SPLAT, CUE_GROWL, CUE_ASSEMBLE,
        CUE_BREATH, CUE_SHARPEN, CUE_MEND, CUE_CALM, CUE_BLADE_STREAK, CUE_STONE_FLECKS,
        CUE_BUBBLE_TRAIL, CUE_COOK_SMOKE, CUE_GLYPH_LIFT, CUE_STONE_BACK, CUE_WARD_GLYPH, CUE_RED_PULSE,
        CUE_PACK_MIGHT, CUE_VIGOR, CUE_STABLE_BIAS)) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Id cue : HIT_CUES) {
      declarations.cue(cue, CueSource.renderer());
    }
    declarations.sound(new SoundDefinition(SOUND_WHISTLE, Id.minecraft("item.goat_horn.sound.0")));
    declarations.sound(new SoundDefinition(SOUND_RECALL, Id.minecraft("entity.enderman.teleport")));
    declarations.binding(CHARGE);
    declarations.motion(KERNEL_MOUNT, MotionAbility.mounted(MountKernels.mount(BIND_CHARGE)));
    declarations.motion(KERNEL_STEED, MotionAbility.mounted(MountKernels.steed()));
    declarations.motion(KERNEL_SWIM, MotionAbility.mounted(MountKernels.seaLegs()));
    declarations.motion(KERNEL_SCOUT, MotionAbility.mounted(MountKernels.scout()));
  }

  private static Id cue(String name) {
    return Id.adapt("taming/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("taming/" + name);
  }
}
