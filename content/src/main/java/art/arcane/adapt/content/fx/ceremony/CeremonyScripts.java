package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.fx.ceremony.Motifs.Arch;
import art.arcane.adapt.content.fx.ceremony.Motifs.Burst;
import art.arcane.adapt.content.fx.ceremony.Motifs.Drift;
import art.arcane.adapt.content.fx.ceremony.Motifs.Finish;
import art.arcane.adapt.content.fx.ceremony.Motifs.Hands;
import art.arcane.adapt.content.fx.ceremony.Motifs.Lines;
import art.arcane.adapt.content.fx.ceremony.Motifs.Pillar;
import art.arcane.adapt.content.fx.ceremony.Motifs.Pulse;
import art.arcane.adapt.content.fx.ceremony.Motifs.Ring;
import art.arcane.adapt.content.fx.ceremony.Motifs.Spin;
import art.arcane.adapt.content.fx.ceremony.Motifs.Wave;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static art.arcane.adapt.content.fx.ceremony.Stage.STRIKE;

/**
 * Every built-in skill's masterwork ceremony, made from that skill's world, and the plain one any other skill gets.
 * Gather until {@link Stage#STRIKE}, strike, then bloom and fade by {@link Stage#LENGTH}.
 */
public final class CeremonyScripts {
  private static final Quat UPRIGHT = Quat.axisAngle(0F, 0F, 1F, (float) (Math.PI / 4D));
  private static final Quat POINT_DOWN = Quat.axisAngle(0F, 0F, 1F, (float) (-3D * Math.PI / 4D));
  private static final Rgb BLOOD = new Rgb(120, 8, 12);

  static final CeremonyScript PLAIN = CeremonyScript.of(
      Ring.of(8, 1.5D, mc("white_stained_glass")).size(0.35D).rise(0.3D, 1.4D).turns(0.5D).finish(Finish.GATHER),
      new Wave(mc("white_stained_glass"), 14, 0.5D, 3.2D, STRIKE, 10, 0.25D, 0.3D));

  private static final Map<String, CeremonyScript> SCRIPTS = scripts();

  private CeremonyScripts() {
  }

  /** The ceremony of {@code skill}: its own for a built-in skill, else {@link #PLAIN}. */
  public static CeremonyScript of(Id skill) {
    CeremonyScript script = skill != null && Id.ADAPT.equals(skill.namespace()) ? SCRIPTS.get(skill.path()) : null;
    return script == null ? PLAIN : script;
  }

  /** The built-in ceremonies by skill name. */
  public static Map<String, CeremonyScript> all() {
    return SCRIPTS;
  }

  private static Map<String, CeremonyScript> scripts() {
    Map<String, CeremonyScript> scripts = new HashMap<>();
    scripts.put("agility", CeremonyScript.of(
        Ring.of(10, 1.4D, mc("feather")).held().size(0.5D).rise(0.2D, 2.2D).turns(1.25D).finish(Finish.BURST),
        new Wave(mc("white_stained_glass"), 16, 0.6D, 4D, STRIKE, 12, 0.25D, 0.5D),
        new Drift(List.of(mc("feather")), true, 6, 1.6D, 0.35D, 2.4D, STRIKE + 4)));
    scripts.put("architect", CeremonyScript.of(
        Lines.square(mc("white_concrete"), 3.2D, 0.06D),
        new Arch(mc("stone_bricks"), 3.2D, 1.5D),
        new Wave(mc("smooth_stone"), 12, 0.5D, 2.6D, STRIKE, 8, 0.3D, 0.15D)));
    scripts.put("axes", CeremonyScript.of(
        Ring.of(6, 1.8D, mc("oak_log"), mc("birch_log"), mc("spruce_log")).size(new Vec3(0.45D, 1.6D, 0.45D))
            .rise(-1.6D, 0D).turns(0D).finish(Finish.TOPPLE),
        new Spin(mc("iron_axe"), 1.2D, 2.3D, 3D),
        new Burst(List.of(mc("stripped_oak_log"), mc("oak_planks")), false, 10, 0.18D, 2.5D, 0.4D, STRIKE + 5, 16),
        new Wave(mc("coarse_dirt"), 12, 1.6D, 3.4D, STRIKE + 5, 10, 0.3D, 0.2D)));
    scripts.put("blocking", CeremonyScript.of(
        Ring.of(8, 1.2D, mc("shield")).held().size(1.1D).rise(0.9D, 1D).turns(0.5D),
        new Wave(mc("spruce_planks"), 14, 1.2D, 3.6D, STRIKE, 10, 0.3D, 0.35D),
        new Wave(mc("iron_block"), 10, 0.9D, 2.6D, STRIKE + 2, 8, 0.12D, 0.12D)));
    scripts.put("brewing", CeremonyScript.of(
        Ring.of(6, 1.3D, mc("glass_bottle"), mc("dragon_breath"), mc("honey_bottle")).held().size(0.55D)
            .rise(0.8D, 1.6D).turns(1D).finish(Finish.GATHER),
        new Pillar(mc("purple_stained_glass"), 0.6D, 2.6D, STRIKE),
        new Wave(mc("magenta_stained_glass"), 12, 0.4D, 2.8D, STRIKE, 10, 0.2D, 0.25D),
        new Drift(List.of(mc("light_blue_stained_glass"), mc("purple_stained_glass")), false, 12, 1.4D, 0.16D, 2.6D, STRIKE)));
    scripts.put("chronos", CeremonyScript.of(
        Lines.dial(mc("gold_block"), 2.6D, 16, 12, 0.07D),
        new Hands(mc("black_concrete"), 2.3D, 0.12D),
        new Spin(mc("clock"), 1.1D, 2.3D, 2D),
        new Wave(mc("yellow_stained_glass"), 14, 0.5D, 4.5D, STRIKE, 12, 0.25D, 0.6D)));
    scripts.put("crafting", CeremonyScript.of(
        Ring.of(8, 1.6D, mc("iron_ingot"), mc("leather"), mc("stick"), mc("string")).held().size(0.45D)
            .rise(1D, 1.6D).turns(1D).finish(Finish.GATHER),
        Ring.of(2, 1.3D, mc("anvil"), mc("smithing_table")).size(0.8D).rise(0D, 2.4D).turns(0.25D).finish(Finish.PLUNGE),
        new Wave(mc("oak_planks"), 12, 0.6D, 2.8D, STRIKE + 1, 10, 0.3D, 0.2D),
        new Burst(List.of(mc("iron_nugget")), true, 8, 0.3D, 2D, 0.6D, STRIKE + 1, 14)));
    scripts.put("discovery", CeremonyScript.of(
        Lines.sigil(mc("cut_copper"), 2.4D, 16, 8, 0, 0.07D, STRIKE),
        new Spin(mc("compass"), 1.4D, 2D, 4D),
        new Drift(List.of(mc("map"), mc("paper")), true, 8, 1.6D, 0.4D, 2.2D, STRIKE + 2)));
    scripts.put("enchanting", CeremonyScript.of(
        Lines.sigil(mc("lapis_block"), 2.3D, 12, 0, 6, 0.08D, 4),
        Ring.of(6, 1.5D, mc("enchanted_book")).held().size(0.6D).rise(1D, 2D).turns(1D).finish(Finish.GATHER),
        new Pillar(mc("purple_stained_glass"), 0.3D, 3.2D, STRIKE),
        new Drift(List.of(mc("amethyst_shard")), true, 6, 1.4D, 0.35D, 2.4D, STRIKE + 2))
        .accent(STRIKE, emitter -> emitter.particle(Particles.ENCHANT, 24, 0D, 1.6D, 0D, 0.8D, 0.6D)));
    scripts.put("excavation", CeremonyScript.of(
        Ring.of(10, 1.7D, mc("dirt"), mc("coarse_dirt"), mc("gravel"), mc("rooted_dirt")).size(0.45D)
            .rise(-0.5D, 0.9D).turns(0.15D).finish(Finish.BURST),
        new Wave(mc("coarse_dirt"), 14, 0.6D, 3.4D, STRIKE, 10, 0.35D, 0.3D),
        new Burst(List.of(mc("gravel"), mc("dirt")), false, 10, 0.2D, 2.2D, 0.4D, STRIKE + 2, 16),
        new Spin(mc("iron_shovel"), 1.2D, 2.3D, 2D)));
    scripts.put("golemancy", CeremonyScript.of(
        Ring.of(4, 2D, mc("polished_andesite"), mc("iron_block")).size(new Vec3(0.9D, 1.8D, 0.9D)).rise(0D, 0D)
            .turns(0.125D).finish(Finish.SINK),
        new Wave(mc("cobblestone"), 16, 0.8D, 3.8D, STRIKE, 12, 0.4D, 0.4D),
        Lines.cracks(mc("black_concrete"), 6, 2.8D),
        new Pulse(mc("iron_block"), 0.5D, 1.2D, 2)));
    scripts.put("herbalism", CeremonyScript.of(
        Ring.of(12, 1.4D, mc("flowering_azalea_leaves"), mc("azalea_leaves"), mc("moss_block")).size(0.35D)
            .rise(-0.35D, 0.05D).turns(0D),
        new Burst(List.of(mc("poppy"), mc("dandelion"), mc("cornflower"), mc("allium")), true, 10, 0.5D, 2.2D, 1D, STRIKE, 18),
        new Drift(List.of(mc("oak_leaves")), false, 10, 1.8D, 0.15D, 2.2D, STRIKE + 4)));
    scripts.put("hunter", CeremonyScript.of(
        new Pulse(mc("red_concrete"), 0.45D, 1.2D, 2),
        Ring.of(6, 1.6D, mc("leather"), mc("rabbit_hide"), mc("bone")).held().size(0.5D).rise(0.2D, 0.4D).turns(0.6D)
            .finish(Finish.GATHER),
        Lines.claws(mc("black_concrete"), 2.4D, 0.45D, 1.8D),
        new Wave(mc("coarse_dirt"), 10, 0.4D, 2.4D, STRIKE + 1, 8, 0.25D, 0.15D)));
    scripts.put("kinetics", CeremonyScript.of(
        Ring.of(10, 2.6D, mc("white_concrete_powder")).size(0.35D).rise(0.4D, 1.2D).turns(-0.5D).finish(Finish.GATHER),
        new Wave(mc("white_concrete"), 16, 0.4D, 4.8D, STRIKE, 10, 0.35D, 0.4D),
        new Wave(mc("light_gray_concrete"), 12, 0.3D, 3.2D, STRIKE + 3, 12, 0.25D, 0.25D),
        new Burst(List.of(mc("smooth_stone")), false, 8, 0.2D, 3D, 0.3D, STRIKE, 14)));
    scripts.put("nether", CeremonyScript.of(
        new Pillar(mc("magma_block"), 0.7D, 3.4D, STRIKE),
        new Pillar(mc("fire"), 1.1D, 3D, STRIKE),
        Ring.of(8, 1.5D, mc("fire")).size(new Vec3(0.6D, 0.9D, 0.6D)).rise(0D, 0D).turns(0.5D).finish(Finish.GATHER),
        Lines.cracks(mc("magma_block"), 5, 2.6D),
        new Drift(List.of(mc("orange_stained_glass"), mc("red_stained_glass")), false, 14, 1.4D, 0.1D, 3.2D, STRIKE + 2))
        .accent(STRIKE, emitter -> emitter.particle(Particles.LAVA, 8, 0D, 0.4D, 0D, 0.6D, 0D)));
    scripts.put("pickaxe", CeremonyScript.of(
        Ring.of(8, 1.7D, mc("iron_ore"), mc("gold_ore"), mc("coal_ore"), mc("diamond_ore"), mc("copper_ore"))
            .size(0.45D).rise(0D, 1.3D).turns(0.4D).finish(Finish.BURST),
        new Burst(List.of(mc("cobblestone"), mc("stone")), false, 12, 0.18D, 2.6D, 1.2D, STRIKE, 16),
        new Spin(mc("iron_pickaxe"), 1.2D, 2.4D, 3D),
        new Wave(mc("stone"), 12, 0.6D, 3D, STRIKE, 10, 0.3D, 0.2D)));
    scripts.put("ranged", CeremonyScript.of(
        Ring.of(12, 1.6D, mc("arrow")).held().size(0.7D).rise(0.15D, 3D).turns(1.5D).tilt(POINT_DOWN)
            .finish(Finish.PLUNGE),
        new Spin(mc("bow"), 1.3D, 2.2D, 2D),
        new Wave(mc("white_wool"), 12, 0.5D, 2.6D, STRIKE, 8, 0.12D, 0.6D)));
    scripts.put("rift", CeremonyScript.of(
        new Wave(mc("purple_stained_glass"), 14, 3.6D, 0.4D, 2, STRIKE - 2, 0.25D, 0.5D),
        Ring.of(10, 2.4D, mc("crying_obsidian"), mc("obsidian")).size(0.4D).rise(1D, 1.4D).turns(-1D).finish(Finish.GATHER),
        new Burst(List.of(mc("ender_pearl")), true, 8, 0.45D, 2.8D, 1.3D, STRIKE, 16),
        new Wave(mc("black_stained_glass"), 14, 0.4D, 3D, STRIKE, 10, 0.3D, 0.3D)));
    scripts.put("seaborne", CeremonyScript.of(
        Ring.of(8, 1.5D, mc("prismarine_shard"), mc("prismarine_crystals")).held().size(0.5D).rise(0.4D, 1.4D)
            .turns(1D).finish(Finish.GATHER),
        new Wave(mc("light_blue_stained_glass"), 14, 0.6D, 2.8D, STRIKE, 12, 0.2D, 1.4D),
        new Drift(List.of(mc("light_blue_stained_glass")), false, 12, 1.5D, 0.14D, 2.8D, STRIKE),
        new Spin(mc("heart_of_the_sea"), 1D, 2.2D, 2D)));
    scripts.put("stealth", CeremonyScript.of(
        Ring.of(12, 0.9D, mc("black_stained_glass")).size(new Vec3(0.12D, 2.1D, 0.5D)).rise(-2.1D, 0D).turns(0.25D)
            .finish(Finish.GATHER),
        new Wave(mc("gray_stained_glass"), 12, 0.6D, 2.2D, STRIKE + 1, 10, 0.15D, 0.1D),
        new Drift(List.of(mc("gray_concrete_powder")), false, 8, 1.2D, 0.18D, 1.6D, STRIKE + 2)));
    scripts.put("swords", CeremonyScript.of(
        Ring.of(8, 1.5D, mc("iron_sword"), mc("diamond_sword"), mc("netherite_sword"), mc("golden_sword")).held()
            .size(1.1D).rise(0.5D, 2.6D).turns(0.75D).tilt(POINT_DOWN).finish(Finish.PLUNGE),
        new Wave(mc("iron_block"), 16, 0.4D, 3.2D, STRIKE, 8, 0.08D, 0.08D)));
    scripts.put("taming", CeremonyScript.of(
        Ring.of(10, 1.6D, mc("brown_carpet")).size(new Vec3(0.3D, 0.3D, 0.3D)).rise(0D, 0D).turns(1D),
        Ring.of(10, 0.45D, mc("red_wool")).size(0.12D).rise(1.35D, 1.35D).turns(0D),
        new Spin(mc("lead"), 0.9D, 2.1D, 2D),
        new Burst(List.of(mc("bone")), true, 6, 0.35D, 1.6D, 0.8D, STRIKE, 14))
        .accent(STRIKE, emitter -> emitter.particle(Particles.HEART, 4, 0D, 2D, 0D, 0.6D, 0D)));
    scripts.put("tragoul", CeremonyScript.of(
        Ring.of(10, 1.6D, mc("bone")).held().size(0.75D).rise(-0.3D, 0.9D).turns(0.2D).tilt(UPRIGHT)
            .finish(Finish.GATHER),
        Ring.of(4, 2.6D, mc("skeleton_skull")).held().size(0.6D).rise(0.3D, 0.3D).turns(0D).finish(Finish.SINK),
        new Burst(List.of(mc("red_stained_glass"), mc("nether_wart_block")), false, 14, 0.22D, 2.4D, 1.1D, STRIKE, 16),
        Lines.sigil(mc("nether_wart_block"), 2.2D, 10, 0, 5, 0.1D, STRIKE + 1))
        .accent(STRIKE, emitter -> emitter.dustBurst(BLOOD, 12, 0.6D, 1.4F)));
    scripts.put("unarmed", CeremonyScript.of(
        Ring.of(6, 1D, mc("white_wool")).size(new Vec3(0.1D, 0.1D, 1D)).rise(0.9D, 1.3D).turns(1.5D).finish(Finish.GATHER),
        Lines.cracks(mc("black_concrete"), 7, 2.4D),
        new Wave(mc("white_concrete"), 14, 0.3D, 3D, STRIKE, 8, 0.3D, 0.25D),
        new Burst(List.of(mc("white_concrete")), false, 8, 0.15D, 1.6D, 1.1D, STRIKE, 10)));
    return Map.copyOf(scripts);
  }

  private static Id mc(String name) {
    return Id.minecraft(name);
  }
}
