package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's partner abilities that have a body of their own: saplings budding, meals shaken off a hand,
 * loads going into the composter, blood seeping at a crop and bees leaving a plant.
 */
final class HerbalismPairCues {
    private static final Id STONE = Id.minecraft("stone");
    private static final Rgb STRAW = Rgb.of(0x6FA83A);
    private static final Rgb DARK_LEAF = Rgb.of(0x3A6A2A);
    /** Vanilla composter contents rise this much per level, from 1/16 at level 0 and capped at level 7. */
    private static final double LAYER = 2.0D / 16.0D;

    private HerbalismPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("miners_lunch", 14, HerbalismPairCues::minersLunch);
        cues.cue("second_helping", 12, HerbalismPairCues::secondHelping);
        cues.cue("void_compost", 14, HerbalismPairCues::voidCompost);
        cues.cue("fish_compost", 18, HerbalismPairCues::fishCompost);
        cues.cue("grave_compost", 30, HerbalismPairCues::graveCompost);
        cues.cue("blood_feed", 16, HerbalismPairCues::bloodFeed);
        cues.cue("bees_rise", 10, HerbalismPairCues::beesRise);
        cues.cue("bees_settle", 8, HerbalismPairCues::beesSettle);
        cues.cue("swarm_patch", 20, HerbalismPairCues::swarmPatch);
    }

    /** The glow berry's warmth swells at the hand that held it; a held pickaxe shakes old stone dust off its head. */
    private static void minersLunch(CueKit k) {
        boolean main = !k.flag("off");
        Vec3 view = k.firstPersonActor() ? k.handView(main) : null;
        Vec3 hand = view != null ? view : k.handPoint(main);
        double swell = Shells.ease((k.age() + 1.0D) / 4.0D);
        double fade = 1.0D - Shells.ease((k.age() - 3.0D) / 7.0D);
        if (fade > 0.0D) {
            k.mesh(0, HerbalismArt.bead(hand, 0.06D + 0.04D * swell, HerbalismArt.GLOW_BERRY.packed(), 0.6D * fade));
        }
        Id pick = k.id("pick", null);
        if (pick == null || !k.at(2)) {
            return;
        }
        Vec3 mainView = k.firstPersonActor() ? k.handView(true) : null;
        Vec3 head = mainView != null ? mainView.add(k.camera().up().multiply(0.15D)) : k.toolHead().add(0.0D, 0.2D, 0.0D);
        Vec3 side = k.handSide(true);
        for (int puff = 0; puff < 3; puff++) {
            k.point(k.block(STONE), head, side.multiply(0.02D * (puff - 1)).add(0.0D, -0.03D, 0.0D));
        }
        k.sound("minecraft:block.stone.hit", 0.35D, 1.3D);
    }

    /** A doubled meal sheds a few crumbs of that food from the hand side, and a leaf for a plant food. */
    private static void secondHelping(CueKit k) {
        Vec3 view = k.firstPersonActor() ? k.handView(true) : null;
        Vec3 hand = view != null ? view : k.handPoint(true);
        Id food = k.id("food", null);
        int tint = HerbalismArt.foodTint(food).packed();
        Vec3 floor = view != null ? null : k.groundAt(hand);
        Vec3 side = view != null ? k.camera().right() : k.handSide(true);
        for (int crumb = 0; crumb < 3; crumb++) {
            Vec3 velocity = view != null ? new Vec3(0.0D, -0.02D, 0.0D) : side.multiply(0.015D * (crumb - 1));
            HerbalismArt.crumb(k, crumb, hand.add(side.multiply(0.04D * (crumb - 1))), velocity,
                    floor == null ? Double.NaN : floor.y(), 0.045D, tint, 0, view != null ? 6 : 8, view != null ? 10 : 12, 1.0D);
        }
        if (k.at(0) && HerbalismArt.plantFood(food)) {
            k.point(k.brush("adapt:leaf_fall").tint(SkillMaterial.HERBALISM_LEAF), hand, new Vec3(0.0D, -0.03D, 0.0D));
        }
    }

    /** A small void fold opens over the bin, the drawn items drop out of it one by one and it pinches shut. */
    private static void voidCompost(CueKit k) {
        Vec3 mouth = k.anchor().add(0.0D, CompostArt.MOUTH, 0.0D);
        Vec3 fold = mouth.add(0.0D, 0.7D, 0.0D);
        if (k.at(0)) {
            RiftFolds.VOID_COMPOST.play(k, fold, 0.35D, SkillMaterial.RIFT_VIOLET.packed());
            k.sound("minecraft:block.ender_chest.open", 0.4D, 1.4D);
        }
        if (k.age() < RiftFolds.VOID_COMPOST.ticks) {
            double t = (k.age() + 1.0D) / RiftFolds.VOID_COMPOST.ticks;
            double open = Math.min(1.0D, 3.0D * t) * Math.min(1.0D, 3.0D * (1.0D - t));
            if (open > 0.0D) {
                k.mesh(0, WorldMeshes.disc(MeshArt.BAND, fold.add(0.0D, -0.01D, 0.0D), 0.0D, 0.1D * open).segments(16)
                        .tint(SkillMaterial.RIFT_VOID.packed()).alpha(0.7D * open));
            }
        }
        for (int item = 0; item < 3; item++) {
            Id drawn = k.id("item" + item, null);
            if (drawn != null && k.at(2 + 2 * item)) {
                ItemFlight.launch(k, drawn, fold, mouth, 5, 0.0D, 0.2D);
            }
        }
        CompostArt.settle(k, 1, 9, mouth.y() - 0.05D);
    }

    /** The top of a composter's contents at {@code layers}, over the block's centre height {@code centreY}. */
    static double compostSurface(double centreY, int layers) {
        return centreY - 0.5D + (1.0D + 2.0D * Math.max(0, Math.min(7, layers))) / 16.0D + 0.01D;
    }

    /** A fish lands in the compost: a foam patch on its surface, droplets hopping off it, then crumbs settling. */
    private static void fishCompost(CueKit k) {
        double surface = compostSurface(k.anchor().y(), k.integer("layers", 4));
        Vec3 centre = new Vec3(k.anchor().x(), surface, k.anchor().z());
        if (k.age() >= 8) {
            double life = Shells.ease((k.age() - 7.0D) / 10.0D);
            if (life < 1.0D) {
                k.mesh(0, WorldMeshes.disc(HerbalismArt.FOAM, centre, 0.0D, 0.3D - 0.15D * life).segments(20)
                        .tint(SkillMaterial.SEABORNE_FOAM.packed()).alpha(0.8D * (1.0D - life)));
            }
            double hop = (k.age() - 8.0D) / 6.0D;
            if (hop <= 1.0D) {
                for (int drop = 0; drop < 3; drop++) {
                    Vec3 spot = HerbalismArt.round(30.0D + 120.0D * drop).multiply(0.08D + 0.1D * hop);
                    k.mesh(1 + drop, HerbalismArt.bead(centre.add(spot).add(0.0D, 0.8D * hop * (1.0D - hop), 0.0D), 0.03D,
                            SkillMaterial.SEABORNE_WATER.packed(), 0.9D));
                }
            }
        }
        CompostArt.settle(k, 4, 9, surface);
        if (k.at(8)) {
            k.sound(flop(k.id("fish", null)), 0.4D, 1.0D);
        }
    }

    /** The sound a {@code fish} makes landing; seagrass lands wet. */
    static String flop(Id fish) {
        String path = fish == null ? "" : fish.path();
        return switch (path) {
            case "cod" -> "minecraft:entity.cod.flop";
            case "salmon" -> "minecraft:entity.salmon.flop";
            case "tropical_fish" -> "minecraft:entity.tropical_fish.flop";
            case "pufferfish" -> "minecraft:entity.puffer_fish.flop";
            default -> "minecraft:block.wet_grass.place";
        };
    }

    /** Remains in the bin: crumbs settle, then dark-red veins with ivory tips seep out through the soil round its foot. */
    private static void graveCompost(CueKit k) {
        CompostArt.settle(k, 6, 10, k.anchor().y() + CompostArt.MOUTH - 0.05D);
        HerbalismTendrils.seep(k, new HerbalismTendrils.Seep(new Vec3(0.0D, -0.48D, 0.0D), 1.8D, 10, 8, 2, 2, 8,
                SkillMaterial.TRAGOUL_BLOOD.packed(), SkillMaterial.TRAGOUL_IVORY.packed(), HerbalismTendrils.SeepSound.NONE));
        if (k.integer("globes", 0) > 0) {
            Vec3 surface = k.anchor().add(0.0D, CompostArt.MOUTH - 0.05D, 0.0D);
            for (int piece = 0; piece < 2; piece++) {
                Vec3 out = HerbalismArt.round(60.0D + 180.0D * piece).multiply(0.02D);
                HerbalismArt.crumb(k, 9 + piece, surface, out.add(0.0D, 0.14D, 0.0D), surface.y(), 0.06D,
                        SkillMaterial.TRAGOUL_IVORY.packed(), 11, 17, 20, 1.0D);
            }
        }
        if (k.at(10)) {
            k.sound("minecraft:block.bone_block.place", 0.6D, 0.8D);
        }
    }

    /** At the foot of a crop the pulse grew, a bead of blood sinks into the soil and short veins seep from it. */
    private static void bloodFeed(CueKit k) {
        HerbalismTendrils.seep(k, new HerbalismTendrils.Seep(Vec3.ZERO, k.number("radius", 0.4D), 0, 6, 1, 2, 6,
                SkillMaterial.TRAGOUL_BLOOD.packed(), SkillMaterial.TRAGOUL_IVORY.packed(),
                k.flag("sound") ? HerbalismTendrils.SeepSound.PLACE : HerbalismTendrils.SeepSound.NONE));
        if (k.age() <= 6) {
            double sink = Shells.ease(k.age() / 6.0D);
            k.mesh(6, HerbalismArt.bead(k.anchor().add(0.0D, 0.05D - 0.07D * sink, 0.0D), 0.025D,
                    SkillMaterial.TRAGOUL_BLOOD.packed(), 0.9D * (1.0D - sink)));
        }
    }

    /** A bee leaves a plant: two of its leaves flutter off and a pinch of pollen puffs up. */
    private static void beesRise(CueKit k) {
        Vec3 top = k.anchor();
        int tint = plantTint(k.id("plant", null)).packed();
        if (k.age() <= 6) {
            double flutter = Shells.ease((k.age() + 1.0D) / 7.0D);
            for (int leaf = 0; leaf < 2; leaf++) {
                Vec3 out = HerbalismArt.round(leaf == 0 ? 20.0D : 200.0D);
                Vec3 at = top.add(out.multiply(0.2D * flutter)).add(0.0D, -0.25D * flutter * flutter, 0.0D);
                Vec3 axis = Vec3.UP.add(out.multiply(0.6D + flutter)).normalize();
                k.mesh(leaf, HerbalismArt.leaf(at, axis, CueKit.side(out), 0.12D, tint, 1.0D - Shells.ease((k.age() - 3.0D) / 3.0D)));
            }
        }
        if (k.at(0)) {
            CueKit.Brush pollen = k.brush("adapt:pollen").tint(SkillMaterial.HERBALISM_POLLEN);
            for (int puff = 0; puff < 3; puff++) {
                k.point(pollen, top.add(HerbalismArt.round(120.0D * puff).multiply(0.05D)), new Vec3(0.0D, 0.025D, 0.0D));
            }
            if (k.flag("sound")) {
                k.sound("minecraft:block.azalea_leaves.step", 0.3D, 1.3D);
            }
        }
    }

    /** The leaf colour of the plant a bee rises from. */
    static Rgb plantTint(Id plant) {
        if (plant == null) {
            return SkillMaterial.HERBALISM_LEAF;
        }
        String path = plant.path();
        return switch (path) {
            case "wheat", "carrots", "potatoes", "beetroots" -> STRAW;
            case "sweet_berry_bush" -> DARK_LEAF;
            case "poppy", "red_tulip", "rose_bush" -> Rgb.of(0xC8302A);
            case "dandelion", "sunflower" -> SkillMaterial.HERBALISM_POLLEN;
            case "cornflower" -> Rgb.of(0x4A6ED8);
            case "allium", "lilac" -> Rgb.of(0xB070D0);
            case "azure_bluet", "oxeye_daisy", "white_tulip", "lily_of_the_valley" -> Rgb.of(0xEDEDE0);
            case "orange_tulip" -> Rgb.of(0xE8803A);
            case "pink_tulip", "peony", "pink_petals" -> Rgb.of(0xF0A0C0);
            default -> SkillMaterial.HERBALISM_LEAF;
        };
    }

    /** A conjured bee goes: a small fall of pollen where it was. */
    private static void beesSettle(CueKit k) {
        if (k.at(0)) {
            CueKit.Brush pollen = k.brush("adapt:pollen").tint(SkillMaterial.HERBALISM_POLLEN);
            for (int puff = 0; puff < 3; puff++) {
                k.point(pollen, k.anchor().add(HerbalismArt.round(120.0D * puff).multiply(0.1D)), new Vec3(0.0D, -0.0375D, 0.0D));
            }
        }
    }

    /** The patch the swarm guards: a faint pollen-gold ring laid on the ground for its first second. */
    private static void swarmPatch(CueKit k) {
        double strength = 0.25D * Math.min(Shells.ease((k.age() + 1.0D) / 4.0D), 1.0D - Shells.ease((k.age() - 10.0D) / 10.0D));
        if (strength > 0.0D) {
            NatureLooks.creep(k, 0, k.ground(), Math.max(0.5D, k.number("radius", 4.0D)), strength,
                    SkillMaterial.HERBALISM_POLLEN.packed());
        }
    }
}
