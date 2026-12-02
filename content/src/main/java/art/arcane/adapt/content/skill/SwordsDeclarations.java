package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.sword.upgraded.Whetstone;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsKernels;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.data.DataCodec;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;

/** What Swords declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class SwordsDeclarations {
  /** The heirloom data on a blade: kills toward the next bank, banked damage and the species it has killed. */
  public record Heirloom(int kills, double bonus, List<String> species) {
    public Heirloom {
      species = List.copyOf(species);
    }

    public Heirloom withSpecies(List<String> names) {
      return new Heirloom(kills, bonus, names);
    }
  }

  public static final DataCodec<Heirloom> HEIRLOOM_CODEC = DataCodecs.map(DataCodecs.STRING_LIST,
      (Heirloom heirloom) -> {
        List<String> encoded = new ArrayList<>();
        encoded.add(Integer.toString(heirloom.kills()));
        encoded.add(Double.toString(heirloom.bonus()));
        encoded.addAll(heirloom.species());
        return encoded;
      },
      (List<String> encoded) -> encoded.size() < 2 ? null : new Heirloom(parseInt(encoded.get(0)),
          parseDouble(encoded.get(1)), encoded.subList(2, encoded.size())));

  public static final ItemComponent.Definition<Heirloom> HEIRLOOM =
      ItemComponent.of(AdaptIds.Components.HEIRLOOM, HEIRLOOM_CODEC);

  /** An awakened Duelist's Verdict blade: the kills it has banked and the technique tier they unlock. */
  public record Awakened(int kills, int tier) {
  }

  public static final DataCodec<Awakened> AWAKENED_CODEC = DataCodecs.map(DataCodecs.STRING_LIST,
      (Awakened awakened) -> List.of(Integer.toString(awakened.kills()), Integer.toString(awakened.tier())),
      (List<String> encoded) -> encoded.size() < 2 ? null : new Awakened(parseInt(encoded.get(0)), parseInt(encoded.get(1))));
  public static final ItemComponent.Definition<Awakened> AWAKENED =
      ItemComponent.of(Id.adapt("awakened_blade"), AWAKENED_CODEC);
  public static final CustomEffect.Definition BLEED = CustomEffect.builder(AdaptIds.Effects.BLEED,
      Id.minecraft("unluck")).category(EffectCategory.HARMFUL).color(Rgb.of(0x8A0303)).build();

  /** Cues. */
  public static final Id CUE_MACHETE = cue("machete");
  public static final Id CUE_EXECUTE = cue("execute");
  public static final Id CUE_RIPOSTE = cue("riposte");
  public static final Id CUE_CYCLONE = cue("cyclone");
  public static final Id CUE_LUNGE = cue("lunge");
  public static final Id CUE_WHET = cue("whet");
  public static final Id CUE_CRESCENT = cue("crescent");
  public static final Id CUE_HAMSTRING = cue("hamstring");
  public static final Id CUE_VERDICT = cue("verdict");
  public static final Id CUE_FLOW_BREAK = cue("flow_break");
  public static final Id CUE_BLEED = cue("bleed");
  public static final Id CUE_POISON = cue("poison");
  public static final Id CUE_HEIRLOOM = cue("heirloom");
  public static final Id CUE_FOCUS = cue("focus");
  public static final Id CUE_UNSEEN_BLADE = cue("unseen_blade");
  public static final Id CUE_RIFT_STREAK = cue("rift_streak");
  public static final Id CUE_BRICK_PARRY = cue("brick_parry");
  public static final Id CUE_BROKEN_BLADE = cue("broken_blade");
  public static final Id CUE_HIT_PULSE = cue("hit_pulse");
  public static final Id CUE_BLEED_PULSE = cue("bleed_pulse");
  public static final Id CUE_CYCLONE_NICK = cue("cyclone_nick");
  public static final Id CUE_VERDICT_LUNGE = cue("verdict_lunge");
  public static final Id CUE_GRIND_SET = cue("grind_set");
  public static final Id CUE_CHALLENGE = cue("challenge");
  public static final Id CUE_DUELISTS_SPACE = cue("duelists_space");
  public static final Id CUE_FED_FURROWS = cue("fed_furrows");
  public static final Id CUE_GUARDBREAKER = cue("guardbreaker");
  public static final Id CUE_MARROW_FLOW = cue("marrow_flow");
  public static final Id CUE_READ_THE_DUEL = cue("read_the_duel");
  public static final Id CUE_SHARED_CRESCENT = cue("shared_crescent");
  public static final Id CUE_SKY_DUEL = cue("sky_duel");
  public static final Id CUE_RIPOSTE_LANDED = cue("riposte_landed");
  public static final Id CUE_BLEED_OUT = cue("bleed_out");
  public static final Id CUE_POISON_OUT = cue("poison_out");
  public static final Id CUE_FLOW_STACK = cue("flow_stack");
  public static final Id CUE_FOCUS_GUARD = cue("focus_guard");
  public static final Id CUE_DUAL_WIELD = cue("dual_wield");
  public static final Id CUE_WITHERBLADE = cue("witherblade");
  public static final Id CUE_UNSEEN_VANISH = cue("unseen_vanish");
  public static final Id CUE_VERDICT_STRIKE = cue("verdict_strike");

  /** Static layers. */
  public static final Id LAYER_BLADE_COAT = LayerLook.declare(Id.adapt("swords/blade_coat"), LayerLook.aura(0xC9A8FF));
  public static final Id LAYER_BLADE_TRAIL = LayerLook.declare(Id.adapt("swords/blade_trail"), LayerLook.pips(0x9FE8FF));
  public static final Id LAYER_EDGE_GLINT = LayerLook.declare(Id.adapt("swords/edge_glint"), LayerLook.aura(0xC9A8FF));
  public static final Id LAYER_LIMP = LayerLook.declare(Id.adapt("swords/limp"), LayerLook.crack(LayerLook.Anchor.FEET));
  public static final Id LAYER_WITHER_SHROUD = LayerLook.declare(Id.adapt("swords/wither_shroud"), LayerLook.tint(Id.minecraft("soul_sand"), 0xB0302830));
  public static final Id LAYER_GRINDSTONE = LayerLook.declare(Id.adapt("swords/grindstone"), LayerLook.item(LayerLook.Anchor.HAND));
  public static final Id LAYER_STONECUTTER = LayerLook.declare(Id.adapt("swords/stonecutter"), LayerLook.item(LayerLook.Anchor.HAND));
  public static final Id LAYER_SERVANT_TINGE = LayerLook.declare(Id.adapt("swords/servant_tinge"), LayerLook.aura(0xA0182A));
  public static final Id LAYER_BLOOD_TRACK = LayerLook.declare(Id.adapt("swords/blood_track"), LayerLook.aura(0xB01818));
  public static final Id LAYER_DUEL_HEALTH = LayerLook.declare(Id.adapt("swords/duel_health"), LayerLook.pips(0xB01818));
  public static final Id LAYER_SHIELD_ARROW = LayerLook.declare(Id.adapt("swords/shield_arrow"), LayerLook.item(LayerLook.Anchor.OFF_HAND));

  /** Bindings. Each follows a vanilla action, so a player who rebinds nothing keeps today's keys. */
  public static final Binding BIND_LUNGE = follows("lunge", VanillaAction.ATTACK, Id.adapt("sword/lunge_strike"));
  public static final Binding BIND_DUAL_WIELD = follows("dual_wield", VanillaAction.ATTACK, Id.adapt("sword/dual_wield"));
  public static final Binding BIND_KILLING_STEP = follows("killing_step", VanillaAction.SNEAK,
      BindingOwners.pair("swords", "rift", AbilitySlot.SECOND));
  public static final Binding BIND_STONECUTTER_HONE = follows("stonecutter_hone", VanillaAction.USE,
      BindingOwners.pair("swords", "architect", AbilitySlot.THIRD));

  /** Movement kernels. */
  public static final Id KERNEL_LUNGE = kernel("lunge");
  public static final Id KERNEL_VERDICT = kernel("verdict");
  public static final Id KERNEL_LUNGE_PUSH = kernel("lunge_push");
  public static final Id KERNEL_SKY_DUEL = kernel("sky_duel");
  public static final Id KERNEL_KILLING_STEP = kernel("killing_step");
  public static final Id KERNEL_RIFT_LUNGE = kernel("rift_lunge");
  public static final Id KERNEL_BLINK = kernel("blink");

  private SwordsDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(Whetstone.ITEM);
    SwordsPairCues.declare(declarations);
    declarations.effect(BLEED);
    declarations.component(HEIRLOOM);
    declarations.component(AWAKENED);
    declarations.palette(new SkillPalette(SkillSwords.ID, List.of(
        swap("crit", "steel_spark"),
        swap("damage_indicator", "blood_drop"),
        swap("crimson_spore", "blood_drop"),
        swap("electric_spark", "steel_spark"),
        swap("scrape", "steel_spark"),
        swap("sweep_attack", "swords/slash"))));
    for (Id cue : List.of(CUE_MACHETE, CUE_EXECUTE, CUE_RIPOSTE, CUE_CYCLONE, CUE_LUNGE, CUE_WHET, CUE_CRESCENT,
        CUE_HAMSTRING, CUE_VERDICT, CUE_FLOW_BREAK, CUE_BLEED, CUE_POISON, CUE_HEIRLOOM, CUE_FOCUS,
        CUE_UNSEEN_BLADE, CUE_RIFT_STREAK, CUE_BRICK_PARRY, CUE_BROKEN_BLADE, CUE_DUELISTS_SPACE, CUE_FED_FURROWS,
        CUE_GUARDBREAKER, CUE_MARROW_FLOW, CUE_READ_THE_DUEL, CUE_SHARED_CRESCENT, CUE_SKY_DUEL, CUE_RIPOSTE_LANDED, CUE_BLEED_OUT, CUE_POISON_OUT, CUE_FLOW_STACK,
        CUE_FOCUS_GUARD, CUE_DUAL_WIELD, CUE_WITHERBLADE, CUE_UNSEEN_VANISH, CUE_VERDICT_STRIKE)) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Id cue : List.of(CUE_HIT_PULSE, CUE_BLEED_PULSE, CUE_CYCLONE_NICK, CUE_VERDICT_LUNGE, CUE_GRIND_SET,
        CUE_CHALLENGE)) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Binding binding : List.of(BIND_LUNGE, BIND_DUAL_WIELD, BIND_KILLING_STEP, BIND_STONECUTTER_HONE)) {
      declarations.binding(binding);
    }
    declarations.motion(KERNEL_LUNGE, SwordsKernels.lunge(BIND_LUNGE.id(), 0.8D, 0.18D, 7, CUE_LUNGE));
    declarations.motion(KERNEL_VERDICT, SwordsKernels.queued(CUE_VERDICT));
    declarations.motion(KERNEL_LUNGE_PUSH, SwordsKernels.queued(CUE_LUNGE));
    declarations.motion(KERNEL_SKY_DUEL, SwordsKernels.queued(CUE_SKY_DUEL));
    declarations.motion(KERNEL_KILLING_STEP, SwordsKernels.dash(BIND_KILLING_STEP.id(), 2.2D, 2, 10, 1,
        CUE_RIFT_STREAK));
    declarations.motion(KERNEL_RIFT_LUNGE, SwordsKernels.queued(CUE_RIFT_STREAK));
    declarations.motion(KERNEL_BLINK, SwordsKernels.queued(CUE_RIFT_STREAK));
  }

  private static Id cue(String name) {
    return Id.adapt("swords/" + name);
  }

  private static Id kernel(String name) {
    return Id.adapt("swords/" + name);
  }

  private static Binding follows(String name, VanillaAction action, Id owner) {
    return Binding.builder(Id.adapt("swords/" + name), action).category(SkillSwords.ID).owner(owner).build();
  }

  private static SkillPalette.Swap swap(String vanilla, String particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), Id.adapt(particle), null);
  }

  private static int parseInt(String value) {
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException ignored) {
      return 0;
    }
  }

  private static double parseDouble(String value) {
    try {
      return Double.parseDouble(value);
    } catch (NumberFormatException ignored) {
      return 0D;
    }
  }
}
