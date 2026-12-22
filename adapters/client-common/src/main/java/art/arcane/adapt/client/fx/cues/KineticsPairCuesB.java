package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues, Bramble Crater through Water Skim. */
final class KineticsPairCuesB {
    /** Ticks Tether Shot's string holds after an arrow marks a creature: the mark's 3 seconds. */
    static final int TETHER_TICKS = 60;
    private static final Rgb SHADOW = new Rgb(30, 24, 44);
    private static final Rgb BOLT = new Rgb(190, 215, 255);
    private static final Id FOAM = Shells.texture("foam");
    /** Blocks a tick the skimmer must cover for a stride to count. */
    static final double SKIM_MOVING = 0.1D;
    static final int STRIDE = 5;
    static final int SKIM_RING = 8;
    static final double WOUND_LENGTH = 0.5D;
    static final int GLINT_TICKS = 4;
    private static final double WOUND_WIDE = 0.0175D;
    private static final double GLINT_WIDE = 0.0075D;
    private static final double WOUND_TILT = Math.toRadians(15.0D);
    private static final double WOUND_HEIGHT = 1.4D;
    private static final double WOUND_WIDTH = 0.9D;
    private static final Rgb GLINT = new Rgb(232, 236, 240);
    static final int BRAMBLE_TICKS = 40;
    private static final double BRAMBLE_GROW = 4.0D;
    private static final double BRAMBLE_WITHER = 6.0D;
    private static final int BRAMBLE_BARBS = 4;
    private static final int THRESH_HUSKS = 6;
    static final int BREAKFALL_TICKS = 10;
    private static final int BREAKFALL_RUN = 4;
    static final int WALL_RUN_TICKS = 8;
    static final int SKEWER_TICKS = 10;

    private KineticsPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.timed("bramble_crater", BRAMBLE_TICKS, KineticsPairCuesB::brambleCrater);
        cues.cue("breakfall_quake", BREAKFALL_TICKS, KineticsPairCuesB::breakfallQuake);
        cues.cue("hearty_blow", 6, KineticsPairCuesB::heartyBlow);
        cues.cue("pack_land", 8, KineticsPairCuesB::packLand);
        cues.cue("pack_launch", 8, KineticsPairCuesB::packLaunch);
        cues.cue("phase_lunge", 9, KineticsPairCuesB::phaseLunge);
        cues.cue("pinned_stride", 8, KineticsPairCuesB::pinnedStride);
        cues.cue("sky_juggle", 8, KineticsPairCuesB::skyJuggle);
        cues.cue("smash_volley", 10, KineticsPairCuesB::smashVolley);
        cues.cue("running_wound_cut", 1, KineticsPairCuesB::runningWoundCut);
        cues.cue("shadow_drop", 20, KineticsPairCuesB::shadowDrop);
        cues.cue("skewer_slide", SKEWER_TICKS, KineticsPairCuesB::skewerSlide);
        cues.cue("small_fists", 1, KineticsPairCuesB::smallFists);
        cues.cue("tether_shot", TETHER_TICKS, KineticsPairCuesB::tetherShot);
        cues.cue("threshing_wind", 14, KineticsPairCuesB::threshingWind);
        cues.cue("thunder_smash", 12, KineticsPairCuesB::thunderSmash);
        cues.cue("titan_hurl", 8, KineticsPairCuesB::titanHurl);
        cues.cue("wall_run", WALL_RUN_TICKS, KineticsPairCuesB::wallRun);
        cues.cue("water_skim", 1, KineticsPairCuesB::waterSkim);
    }

    /**
     * Bramble Crater, at the rooted creature's feet: an orange crack where the roots break the ground, then a leaf
     * vine and a root vine climb the legs, put out thorns, hold while the root lasts and wither back into the soil.
     */
    static void brambleCrater(CueKit k) {
        double height = k.number("height", 1.8D);
        double width = k.number("width", 0.6D);
        double legs = Math.max(0.4D, height * 0.45D);
        double radius = Math.max(0.2D, width * 0.6D);
        double grow = Shells.ease((k.age() + 1.0D) / BRAMBLE_GROW);
        double strength = Looks.strength(k, 1.0D, BRAMBLE_WITHER);
        MotionArt.crack(k, 0, k.anchor(), radius + 0.3D, 0, 8, SkillMaterial.KINETICS_IMPACT.packed());
        for (int vine = 0; vine < 2; vine++) {
            Vec3[] knots = new Vec3[7];
            for (int i = 0; i < knots.length; i++) {
                double t = i / (knots.length - 1.0D) * grow;
                double angle = vine * Math.PI + t * Math.PI * 3.0D;
                knots[i] = new Vec3(Math.cos(angle) * radius, 0.02D + t * legs, Math.sin(angle) * radius);
            }
            int tint = vine == 0 ? SkillMaterial.HERBALISM_LEAF.packed() : SkillMaterial.HERBALISM_ROOT.packed();
            MeshArt.taper(k, 1 + vine, tint, 0.06D, strength, knots);
        }
        if (grow >= 1.0D) {
            for (int barb = 0; barb < BRAMBLE_BARBS; barb++) {
                double angle = barb * Math.PI * 0.5D + 0.4D;
                Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
                Vec3 base = out.multiply(radius).add(0.0D, legs * (0.25D + 0.18D * barb), 0.0D);
                MeshArt.taper(k, 3 + barb, SkillMaterial.HERBALISM_LEAF.packed(), 0.03D, strength, base,
                        base.add(out.multiply(0.07D)).add(0.0D, 0.02D, 0.0D), base.add(out.multiply(0.14D)).add(0.0D, 0.05D, 0.0D));
            }
        }
        if (k.flag("voice")) {
            if (k.at(0)) {
                k.sound("minecraft:block.sweet_berry_bush.place", 0.6D, 0.9D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.5D, 0.8D);
            }
        }
    }

    /** Hearty Blow, at the struck side: an orange flash and green-gold crumbs thrown off it, more for more food spent. */
    static void heartyBlow(CueKit k) {
        int points = Math.clamp(k.integer("points", 2), 1, 8);
        MotionArt.impact(k, 0, k.anchor(), 0.25D + 0.05D * points, 0, 5, SkillMaterial.KINETICS_IMPACT.packed());
        if (k.at(0)) {
            k.cone(k.dust(SkillMaterial.HERBALISM_POLLEN, 0.6F), k.anchor(), Vec3.UP, 70.0D, points * 2, 0.05D, 0.15D);
            k.cone(k.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), k.anchor(), Vec3.UP, 70.0D, points, 0.05D, 0.12D);
            k.sound("minecraft:entity.generic.eat", 0.6D, 0.7D);
        }
    }

    /**
     * Threshing Wind, at the feet the player left: a pale gust ring runs out along the ground while husks of the spent
     * crop spiral up and drift off.
     */
    static void threshingWind(CueKit k) {
        Id crop = k.id("crop", Id.minecraft("wheat"));
        Looks.wave(k, 0, k.at(0.0D, 0.05D, 0.0D), 0.3D, 3.0D, 0, 6, 6, SkillMaterial.KINETICS_AIR.packed());
        double strength = Looks.strength(k, 1.0D, 6.0D);
        for (int husk = 0; husk < THRESH_HUSKS; husk++) {
            double t = (k.age() + husk * 0.7D) / k.lifetime();
            double angle = husk * (Math.PI * 2.0D / THRESH_HUSKS) + t * Math.PI * 3.0D;
            double reach = 0.5D + 0.3D * t;
            Vec3 at = k.at(Math.cos(angle) * reach, 0.2D + 2.2D * t, Math.sin(angle) * reach);
            Vec3 along = new Vec3(-Math.sin(angle), 0.6D, Math.cos(angle)).normalize();
            k.mesh(1 + husk, WorldMeshes.card(MeshArt.BAND, at, new double[]{0.03D, 0.015D}, new double[]{0.14D, 0.0D})
                    .axis(along).across(CueKit.side(along)).tint(SkillMaterial.HERBALISM_POLLEN.packed())
                    .alpha(strength * k.nearCamera(at)));
        }
        if (k.at(0)) {
            k.scatter(k.item(crop), k.at(0.0D, 0.4D, 0.0D), 6, 0.4D, 0.12D);
            k.sound("minecraft:entity.wind_charge.wind_burst", 0.8D, 0.8D);
        }
    }

    private static void packLand(CueKit k) {
        KineticStrokes.PAW_SLIDE.draw(k, k.anchor(), 1, 0xCEB689);
        if (k.at(0)) {
            k.sound("minecraft:entity.wolf.step", 0.6D, 0.8D);
        }
    }

    private static void packLaunch(CueKit k) {
        KineticStrokes.PAW_PUSH.draw(k, k.anchor(), 1, 0xEDE4D3);
        if (k.at(0)) {
            k.sound("minecraft:entity.wolf.ambient", 0.4D, 1.4D);
        }
    }

    private static void phaseLunge(CueKit k) {
        Vec3 offset = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        Vec3 axis = offset.lengthSquared() < 1.0E-6D ? k.heading() : offset.normalize();
        Vec3 far = k.anchor().add(offset);
        int rift = 0xB070E0;
        KineticStrokes.INGRESS.draw(k, k.anchor(), axis, 1, rift, 0);
        KineticStrokes.EGRESS.draw(k, far, axis, 1, rift, 2);
        if (k.at(0)) {
            k.sound("adapt:agility.phase_through", 0.7D, 0.9D);
        }
    }

    private static void pinnedStride(CueKit k) {
        Vec3 back = k.heading().multiply(-1.0D);
        Vec3 heel = k.at(0.0D, 0.04D, 0.0D);
        MotionArt.thrust(k, 0, heel.add(back.multiply(0.8D)), heel, 0.07D, 0, 8, 0x5A5046);
        if (k.at(0)) {
            k.sound("minecraft:block.chain.step", 0.4D, 0.7D);
        }
    }

    /**
     * Smash Volley: arrows rise out of the crater, one fletched streak per arrow fanned around it, with a bow shot for
     * each spread over the first 4 ticks.
     */
    private static void smashVolley(CueKit k) {
        int arrows = Math.max(1, Math.min(8, k.integer("arrows", 3)));
        double rise = k.number("rise", 0.6D);
        Vec3 crater = k.ground().add(0.0D, 0.05D, 0.0D);
        MotionArt.crack(k, 0, crater, 1.2D, 0, 10, SkillMaterial.KINETICS_IMPACT.packed());
        for (int i = 0; i < arrows; i++) {
            double yaw = (Math.PI * 2.0D * i) / arrows;
            Vec3 out = new Vec3(Math.cos(yaw) * 0.35D, 0.0D, Math.sin(yaw) * 0.35D);
            Vec3 base = crater.add(out);
            MotionArt.thrust(k, 1 + i, base, base.add(out.multiply(0.6D)).add(0.0D, rise + 0.6D, 0.0D), 0.04D,
                    i % 4, 6, SkillMaterial.RANGED_FLETCHING.packed());
        }
        for (int t = 0; t < 4; t++) {
            if (k.at(t) && t < arrows) {
                k.sound("minecraft:entity.arrow.shoot", 0.6D, 0.9D + 0.1D * t);
            }
        }
    }

    /**
     * Sky Juggle: a small wind puff opens under the lifted creature on each juggle hit, in Kinetics air with a fletching
     * edge, and the wind charge burst sounds once.
     */
    private static void skyJuggle(CueKit k) {
        double width = Math.max(0.4D, k.number("width", 0.6D));
        Vec3 under = k.anchor().add(0.0D, -0.1D, 0.0D);
        MotionArt.gust(k, 0, under, Vec3.UP, 0.1D, width, 0, 6, SkillMaterial.KINETICS_AIR.packed());
        MotionArt.gust(k, 1, under.add(0.0D, -0.05D, 0.0D), Vec3.UP, 0.05D, width * 0.6D, 1, 5,
                SkillMaterial.RANGED_FLETCHING.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.wind_charge.wind_burst", 0.4D, 1.6D);
        }
    }

    /**
     * Tether Shot. Phase 0 where the arrow struck: a thin taut string runs from the shooter to the marked creature for
     * the mark's 3 seconds. Phase 1 on the pull: the string snaps tight and shortens with the crossbow load sound.
     * Phase 2 on the landing: the smash crack and the heavy mace smash.
     */
    private static void tetherShot(CueKit k) {
        int phase = k.integer("phase", 0);
        Vec3 chest = k.anchor().add(0.0D, 1.1D, 0.0D);
        if (phase == 0 || phase == 1) {
            Vec3 to = k.vector("to", null);
            if (to == null) {
                return;
            }
            int life = phase == 0 ? Math.max(5, Math.min(TETHER_TICKS, k.integer("ticks", TETHER_TICKS))) : 8;
            if (k.age() >= life) {
                return;
            }
            double strength = Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * Math.min(1.0D, (life - k.age()) / 5.0D);
            Vec3 end = k.anchor().add(to);
            Vec3 from = phase == 1 ? chest.add(end.subtract(chest).multiply(Shells.ease(k.age() / 8.0D))) : chest;
            Looks.tether(k, 0, from, end, 0.012D, 0.6D * strength * k.firstPersonFade(chest),
                    SkillMaterial.RANGED_FLETCHING.packed());
            if (phase == 1 && k.at(0)) {
                k.sound("minecraft:item.crossbow.loading_end", 0.9D, 1.1D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 1.5D));
        if (k.age() >= 12) {
            return;
        }
        MotionArt.crack(k, 0, k.ground(), radius, 0, 12, SkillMaterial.KINETICS_IMPACT.packed());
        if (k.at(0)) {
            k.scatter(k.block(k.id("block", Id.minecraft("stone"))), k.ground().add(0.0D, 0.1D, 0.0D), 12, radius * 0.5D, 0.15D);
            k.sound("minecraft:item.mace.smash_ground_heavy", 1.0D, 0.9D);
        }
    }

    /** The bleeding nick along the lance's line on the struck flank; drips fall from it while the bleed runs. */
    private static void runningWoundCut(CueKit k) {
        Vec3[] cut = woundCut(k.anchor(), k.bodyYaw(), k.number("yaw", 0.0D), k.number("side", 1.0D),
                k.number("height", WOUND_HEIGHT), k.number("width", WOUND_WIDTH));
        Vec3 along = cut[1].subtract(cut[0]).normalize();
        Vec3 across = woundAcross(along);
        double drawn = WOUND_LENGTH * Math.min(1.0D, (k.age() + 1) / 2.0D);
        k.mesh(0, WorldMeshes.card(MeshArt.BAND, cut[0], new double[]{WOUND_WIDE, WOUND_WIDE}, new double[]{drawn, 0.0D})
                .axis(along).across(across).tint(SkillMaterial.TRAGOUL_BLOOD.packed()));
        if (k.age() < GLINT_TICKS) {
            double glint = 1.0D - k.age() / (double) GLINT_TICKS;
            Vec3 edge = cut[0].add(across.multiply(WOUND_WIDE + GLINT_WIDE));
            k.mesh(1, WorldMeshes.card(MeshArt.BAND, edge, new double[]{GLINT_WIDE, GLINT_WIDE}, new double[]{drawn, 0.0D})
                    .axis(along).across(across).tint(GLINT.packed()).alpha(glint));
        }
        if (k.every(4)) {
            k.point(k.brush("blood_drop"), cut[2], new Vec3(0.0D, -0.05D, 0.0D));
        }
        if (k.age() >= 20 && k.every(20)) {
            k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.4D, 1.3D);
        }
    }

    /**
     * Front end, rear end and midpoint of the cut on the flank facing {@code side} (+1 right, -1 left), running along
     * {@code yaw} degrees from the body and tilted down toward the rear.
     */
    static Vec3[] woundCut(Vec3 feet, double bodyYaw, double yaw, double side, double height, double width) {
        double body = Math.toRadians(bodyYaw);
        Vec3 facing = new Vec3(-Math.sin(body), 0.0D, Math.cos(body));
        Vec3 right = new Vec3(-facing.z(), 0.0D, facing.x());
        double travel = Math.toRadians(bodyYaw + yaw);
        Vec3 line = new Vec3(-Math.sin(travel), 0.0D, Math.cos(travel));
        Vec3 rearward = line.dot(facing) > 0.0D ? line.multiply(-1.0D) : line;
        Vec3 along = rearward.multiply(Math.cos(WOUND_TILT)).add(0.0D, -Math.sin(WOUND_TILT), 0.0D);
        Vec3 centre = feet.add(0.0D, height * 0.55D, 0.0D).add(right.multiply(Math.signum(side == 0.0D ? 1.0D : side) * (width * 0.5D + 0.02D)));
        Vec3 half = along.multiply(WOUND_LENGTH * 0.5D);
        return new Vec3[]{centre.subtract(half), centre.add(half), centre};
    }

    /** The cut's width direction on the flank, the side of it facing up. */
    static Vec3 woundAcross(Vec3 along) {
        Vec3 across = along.cross(CueKit.side(along)).normalize();
        return across.y() < 0.0D ? across.multiply(-1.0D) : across;
    }

    private static void shadowDrop(CueKit k) {
        KineticStrokes.INK.draw(k, k.at(0, .05, 0), 1, SHADOW.packed());
    }

    private static void smallFists(CueKit k) {
    }

    /**
     * Thunder Smash: a solid jagged bolt drops onto the target from above, then its current crawls out along the wet
     * ground in forked fingers and steam lifts from where it struck.
     */
    private static void thunderSmash(CueKit k) {
        Vec3 ground = k.at(0.0D, 0.08D, 0.0D);
        long seed = Double.doubleToLongBits(MotionArt.seed(k.anchor()));
        int bolt = BOLT.packed();
        MotionArt.bolt(k, 0, k.at(0.0D, 7.0D, 0.0D), ground, 7, 0.6D, 0.09D, seed, 0, 8, bolt);
        double phase = Math.floorMod((long) Math.floor(k.anchor().x() * 37.0D + k.anchor().z() * 17.0D), 72L);
        for (int finger = 0; finger < 5; finger++) {
            Vec3 spoke = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), phase + finger * 72.0D);
            MotionArt.bolt(k, 8 + finger * 3, ground, ground.add(spoke.multiply(2.0D)), 3, 0.18D, 0.05D, seed + finger, 1, 10, bolt);
        }
        MotionArt.crack(k, 30, k.anchor(), 1.0D, 1, 11, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.lightning_bolt.thunder", 0.5D, 1.4D);
        }
        if (k.at(2)) {
            k.cone(k.brush("gust"), ground, Vec3.UP, 35.0D, 5, 0.03D, 0.08D);
            k.sound("minecraft:block.fire.extinguish", 0.3D, 1.4D);
        }
    }

    private static void titanHurl(CueKit k) {
        if (k.during(0, 8)) {
            k.point(k.brush("gust"), k.at(0.0D, 0.6D, 0.0D), k.motion().multiply(-0.2D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.knockback", 0.8D, 0.6D);
            k.sound("minecraft:entity.iron_golem.attack", 0.4D, 0.8D);
        }
    }


    /**
     * Breakfall Quake, at the landing feet: fissures split the landed block while a pale pressure ring runs out to the
     * radius in four ticks, a low leather-dust ring follows at knee height, and chips of the block fly out.
     */
    static void breakfallQuake(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        int thrown = Math.clamp(k.integer("thrown", 0), 0, 16);
        Id block = k.id("block", Id.minecraft("stone"));
        Vec3 floor = k.ground();
        MotionArt.crack(k, 0, floor, radius * 0.5D, 0, BREAKFALL_TICKS, SkillMaterial.KINETICS_IMPACT.packed());
        Looks.wave(k, 1, floor.add(0.0D, 0.05D, 0.0D), 0.3D, radius, 0, BREAKFALL_RUN, BREAKFALL_TICKS - BREAKFALL_RUN,
                SkillMaterial.KINETICS_AIR.packed());
        Looks.wave(k, 2, floor.add(0.0D, 0.5D, 0.0D), 0.2D, radius * 0.6D, 1, BREAKFALL_RUN,
                BREAKFALL_TICKS - BREAKFALL_RUN, SkillMaterial.AGILITY_LEATHER.packed());
        if (k.at(0)) {
            k.ring(k.block(block), floor.add(0.0D, 0.1D, 0.0D), 0.6D, 12 + thrown, radius / 4.0D, 0.15D);
            k.sound("minecraft:item.mace.smash_ground_heavy", 0.9D, 0.9D);
        }
    }

    /**
     * Wall Run, at the foot on the wall: a small pressure scuff on the face and a puff of the wall's own block; the
     * kick-off scuffs wider, throws pale air off the wall and plays the wall block's step under a light breeze.
     */
    static void wallRun(CueKit k) {
        Vec3 normal = KineticsGround.level(k.vector("normal", null), k.heading());
        Id block = k.id("block", Id.minecraft("stone"));
        boolean kick = k.flag("kick");
        Vec3 wall = k.anchor();
        MotionArt.crack(k, 0, wall.add(normal.multiply(0.02D)), normal, kick ? 0.35D : 0.2D, 0, WALL_RUN_TICKS,
                SkillMaterial.KINETICS_AIR.packed());
        if (k.at(0)) {
            k.cone(k.block(block), wall, normal, 35.0D, kick ? 6 : 3, 0.03D, 0.08D);
            if (kick) {
                k.cone(k.dust(SkillMaterial.AGILITY_AIR, 0.6F), wall.add(0.0D, 0.4D, 0.0D), normal, 40.0D, 5, 0.08D, 0.18D);
                k.sound("minecraft:entity.breeze.jump", 0.4D, 1.1D);
                Id step = k.id("sound", null);
                if (step != null) {
                    k.sound(step, wall, 0.5D, 1.0D);
                }
            }
        }
    }

    /**
     * Skewer Slide, at the skewered creature: on the skewer a dust wake trails back from its feet with crits at its
     * body; at the end an orange impact on its leading side, and against a wall a crack on the face, the wall block's
     * chips and a heavy anvil thud.
     */
    static void skewerSlide(CueKit k) {
        int phase = Math.clamp(k.integer("phase", 0), 0, 2);
        Id block = k.id("block", Id.minecraft("stone"));
        Vec3 travel = KineticsGround.level(k.vector("direction", null), k.heading());
        Vec3 body = k.anchor().add(0.0D, 0.8D, 0.0D);
        if (phase == 0) {
            Vec3 floor = k.ground();
            KineticsGround.heels(k, 0, floor, travel.multiply(-1.0D), 0.8D * Shells.ease(MotionArt.through(k, 0, 4)),
                    0.12D, block, 0.7D * KineticsGround.fading(k, 4, SKEWER_TICKS));
            MotionArt.impact(k, 1, body, 0.4D, 0, 5, SkillMaterial.KINETICS_IMPACT.packed());
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:crit"), body, 6, 0.3D, 0.1D);
                k.sound("minecraft:item.trident.hit", 0.7D, 1.0D);
            }
            return;
        }
        Vec3 face = body.add(travel.multiply(0.4D));
        MotionArt.impact(k, 0, face, phase == 2 ? 0.7D : 0.45D, 0, 6, SkillMaterial.KINETICS_IMPACT.packed());
        if (phase == 2) {
            MotionArt.crack(k, 1, face.add(travel.multiply(0.05D)), travel.multiply(-1.0D), 0.5D, 0, SKEWER_TICKS,
                    SkillMaterial.AGILITY_LEATHER.packed());
        }
        if (k.at(0)) {
            k.cone(k.block(block), face, travel.multiply(-1.0D), 45.0D, phase == 2 ? 10 : 4, 0.05D, 0.15D);
            k.scatter(k.brush("minecraft:crit"), body, 5, 0.3D, 0.1D);
            if (phase == 2) {
                k.sound("minecraft:block.anvil.land", 0.5D, 0.8D);
            } else {
                k.sound("minecraft:entity.player.attack.strong", 0.7D, 0.9D);
            }
        }
    }

    /**
     * Water Skim, attached to the skimmer: each stride presses a pale ring into the water under the feet, where it stays
     * and spreads, and a short cyan wake with foam edges trails back from the heels. Nothing while standing still.
     */
    static void waterSkim(CueKit k) {
        Vec3 motion = CueKit.flat(k.motion());
        if (motion.length() <= SKIM_MOVING) {
            return;
        }
        Vec3 back = motion.normalize().multiply(-1.0D);
        Vec3 water = skimSurface(k);
        if (k.every(STRIDE)) {
            k.flourish(SKIM_RING, (int age) -> {
                double grown = Shells.ease((age + 1.0D) / SKIM_RING);
                return WorldMeshes.disc(MeshArt.RIPPLE, water, Math.max(0.0D, 0.2D + 0.5D * grown - 0.12D), 0.2D + 0.5D * grown)
                        .segments(32).tint(SkillMaterial.KINETICS_AIR.packed()).alpha(0.7D * MeshArt.fade(age, SKIM_RING));
            });
            CueKit.Brush splash = k.brush("minecraft:splash");
            for (int drop = 0; drop < 2; drop++) {
                k.point(splash, water.add(back.multiply(0.2D)), new Vec3(k.gauss(0.04D), 0.08D, k.gauss(0.04D)));
            }
            if (k.age() < STRIDE) {
                k.sound("minecraft:entity.player.splash", 0.4D, 1.3D);
            } else {
                k.sound("minecraft:entity.generic.splash", 0.15D, 1.4D);
            }
        }
        Vec3 heels = water.add(back.multiply(0.2D));
        Vec3 side = CueKit.side(back);
        k.mesh(0, WorldMeshes.card(FOAM, heels, new double[]{0.18D, 0.08D}, new double[]{1.2D, 0.0D}).axis(back).across(side)
                .fades(0.0D, 1.0D).tint(SkillMaterial.SEABORNE_FOAM.packed()).alpha(0.6D));
        k.mesh(1, WorldMeshes.card(FOAM, heels.add(0.0D, 0.005D, 0.0D), new double[]{0.11D, 0.05D}, new double[]{1.2D, 0.0D})
                .axis(back).across(side).fades(0.0D, 1.0D).tint(SkillMaterial.SEABORNE_WATER.packed()).alpha(0.8D));
    }

    /** The water's top under the skimmer: the source block's 8/9 height, in the feet's block or the one below. */
    static Vec3 skimSurface(CueKit k) {
        Vec3 feet = k.anchor();
        Id water = Id.minecraft("water");
        double cell = water.equals(k.fluid(feet)) ? Math.floor(feet.y()) : Math.floor(feet.y()) - 1.0D;
        return new Vec3(feet.x(), cell + 8.0D / 9.0D + CueKit.GROUND_LIFT, feet.z());
    }
}
