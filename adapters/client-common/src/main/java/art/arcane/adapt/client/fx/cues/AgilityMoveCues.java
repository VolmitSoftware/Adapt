package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility's kernel and adaptation cues: latches, kicks, jumps, dashes, slides, rolls and the run ramp. */
final class AgilityMoveCues {
    private static final Id QUILL = Shells.texture("skyrunner_quill");

    private AgilityMoveCues() {
    }

    static void register(CueSet cues) {
        cues.cue("wall_latch", 1, AgilityMoveCues::wallLatch);
        cues.cue("wall_kick", 1, AgilityMoveCues::wallKick);
        cues.cue("super_jump_charge", 16, AgilityMoveCues::superJumpCharge);
        cues.cue("sky_fold", 10, k -> wings(k, true));
        cues.cue("sky_beat", 11, k -> wings(k, false));
        cues.cue("super_jump", 22, AgilityMoveCues::superJump);
        cues.cue("dash", 12, AgilityMoveCues::dash);
        cues.cue("slide", 24, AgilityMoveCues::slide);
        cues.cue("ladder_slide", 1, AgilityMoveCues::ladderSlide);
        cues.cue("vault", 6, AgilityMoveCues::vault);
        cues.cue("kip_up", 1, AgilityMoveCues::kipUp);
        cues.cue("roll", 1, AgilityMoveCues::roll);
        cues.cue("wind_up", 8, AgilityMoveCues::windUp);
        cues.cue("dodge", 9, AgilityMoveCues::dodge);
        cues.cue("footfall", 1, AgilityMoveCues::footfall);
        cues.cue("air_jump", 8, AgilityMoveCues::airJump);
        cues.cue("grapple_fire", 8, AgilityMoveCues::grappleFire);
        cues.cue("grapple_release", 1, AgilityMoveCues::grappleRelease);
        cues.cue("plates_shed", 14, AgilityMoveCues::platesShed);
        cues.cue("fearless_roll", 26, AgilityMoveCues::fearlessRoll);
        cues.cue("wind_ignite", 4, AgilityMoveCues::windIgnite);
        cues.cue("wind_down", 1, AgilityMoveCues::windDown);
    }

    private static void wallLatch(CueKit k) {
        k.sound("minecraft:item.armor.equip_leather", 0.12D, 0.85D);
    }

    private static void wallKick(CueKit k) {
        Vec3 normal = k.vector("normal", k.heading().multiply(-1.0D));
        Vec3 toe = k.flag("contact") ? k.anchor() : k.at(0, 0.22, 0).subtract(normal.multiply(0.26));
        // Capture the contact once. The player is already moving away by the next frame.
        k.flourish(5, age -> {
            double size = 0.27D * (1 - age / 5D);
            return WorldMeshes.sprite(Shells.texture("star"), toe, size, size).turn(0.28D + age * 0.13D)
                    .tint(0xFFFFFF).alpha(1 - age / 5D);
        });
        k.sound("minecraft:item.armor.equip_leather", 0.22D, 1.1D);
    }

    private static void superJumpCharge(CueKit k) {
        // Loose grit draws under the soles as the legs load.
        Vec3 side = CueKit.side(k.heading());
        for (int i = 0; i < 5; i++) {
            double t = Shells.ease((k.age() + 1 - i) / 12.0);
            Vec3 toe = side.multiply(i % 2 == 0 ? 0.15 : -0.15);
            Vec3 grit = toe.multiply(1 + (1 - t) * (2 + i * 0.6))
                    .add(k.heading().multiply((i - 2) * 0.22 * (1 - t))).add(0, 0.05 + 0.08 * Math.sin(t * Math.PI), 0);
            double size = 0.095 * (1 - t);
            k.mesh(i, WorldMeshes.sprite(Shells.texture("star"), k.anchor().add(grit), size, size * 0.7)
                    .turn(i + t * 3).tint(0xDAC7AB));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.35D, 0.5D);
        }
        if (k.at(12)) {
            k.sound("minecraft:block.wool.step", 0.3D, 1.6D);
        }
    }

    private static void superJump(CueKit k) {
        Vec3 ground = k.vector("ground", k.anchor());
        double radius = k.number("radius", 1.2D);
        MotionArt.crack(k, 0, ground, Math.min(1.6D, radius), 0, 22, MotionArt.WHITE);
        if (k.at(0)) {
            k.scatter(k.block(k.id("floor", Id.minecraft("stone"))), ground.add(0, 0.09, 0), 7, 0.22, 0.12);
            k.sound("minecraft:entity.breeze.jump", 0.8D, 1.0D + 0.1D * k.number("apex", 2.0D));
        }
        if (k.during(1, 7) && k.every(2) && k.motion().y() > 0.05D) {
            Vec3 front = CueMotifs.ahead(k, 1.5D, 1.0D);
            Vec3 side = CueKit.side(k.heading()).multiply(0.6D);
            Vec3 streak = new Vec3(0.0D, -0.45D - k.motion().y(), 0.0D);
            k.point(k.brush("speedline"), front.add(side), streak);
            k.point(k.brush("speedline"), front.subtract(side), streak);
        }
    }

    /** Three primaries fan out from each heel. The outer feather lags the ankle on the downstroke. */
    static void wings(CueKit k, boolean fold) {
        Vec3 forward = k.heading();
        Vec3 side = CueKit.side(forward);
        boolean air = k.flag("air");
        if (k.at(0)) {
            k.sound(fold ? "minecraft:item.armor.equip_elytra" : "minecraft:entity.phantom.flap",
                    fold ? 0.16 : 0.28, air ? 1.75 : 1.4);
        }
        for (int i = 0; i < 6; i++) {
            int feather = i % 3;
            int sign = i < 3 ? -1 : 1;
            double t = Shells.ease((k.age() + 1 - feather * 0.6) / (k.lifetime() - 1.2));
            if (t >= 1) continue;
            double spread = fold ? (1 - t) * 0.48 : Math.sin(Math.PI * Math.pow(t, 0.72));
            double lift = fold ? 0.42 * (1 - t) : (0.73 - 1.38 * t) * (air ? 1.16 : 0.87);
            // Fan along the stride as well as across it so the vanes separate in profile.
            double fan = spread * (1 - 0.19 * feather);
            double sweep = fold ? 0.35 : 0.54 + 0.28 * feather + 0.42 * t;
            double opacity = 1 - Shells.ease((t - 0.48) / 0.52);
            Vec3[] points = new Vec3[9];
            double[] widths = new double[points.length];
            for (int j = 0; j < points.length; j++) {
                double u = j / 8.0;
                double bend = u * (1 - u);
                double x = 0.13 + u * (0.09 + fan * (air ? 0.98 : 0.8)) + 0.4 * bend * fan;
                double y = 0.11 + u * (lift + 0.16 * u - spread * 0.34 * feather) - bend * fan * 0.6;
                double back = 0.07 + u * (sweep + 0.28 * u);
                points[j] = side.multiply(sign * x).subtract(forward.multiply(back)).add(0, y, 0);
                widths[j] = 0.001 + (fold ? 0.082 : 0.195) * Math.sin(Math.PI * u) * Math.sqrt(opacity);
            }
            k.mesh(i, WorldMeshes.ribbon(QUILL, k.anchor(), points, widths)
                    .tint(feather == 0 ? 0xFFFCED : 0xC9EFFF).alpha(opacity));
        }
    }

    private static void dash(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 stay = k.motion().multiply(-1.0D).subtract(heading.multiply(0.02D));
        Vec3 back = heading.multiply(-1);
        Vec3 feet = k.anchor().add(back.multiply(0.45D));
        MotionArt.afterimage(k, 0, feet, stay, 0, 8, 0xC2DAEF);
        Vec3 side = CueKit.side(heading).multiply(0.34D);
        Vec3 shoulder = feet.add(0, 1.24D, 0);
        Vec3 ankle = feet.add(0, 0.28D, 0);
        double reach = Math.min(1.8D, 0.6D + k.motion().length());
        MotionArt.thrust(k, 1, shoulder.add(side).add(back.multiply(reach)), shoulder.add(side), 0.035D, 0, 6, 0xD6F5FF);
        MotionArt.thrust(k, 2, ankle.subtract(side).add(back.multiply(reach * 0.7D)), ankle.subtract(side), 0.025D, 1, 6, 0xAAD2FC);
        if (k.at(0)) {
            k.sound("minecraft:entity.phantom.flap", 0.6D, 1.4D);
            k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.7D);
        }
    }

    private static void slide(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 flat = CueKit.flat(k.motion());
        if (k.at(0)) {
            k.sound("adapt:agility.slide", 0.7D, 1.0D);
        }
        if (k.age() > 2 && flat.length() < 0.06D) {
            return;
        }
        if (k.every(2)) {
            double strength = k.envelope(2, 6) * Math.min(1.0D, flat.length() / 0.4D + 0.3D);
            Vec3 heel = k.anchor().subtract(heading.multiply(0.6D)).add(0.0D, 0.05D, 0.0D);
            CueKit.Brush grit = CueMotifs.ground(k, "floor", "scuff");
            k.cone(grit, heel, heading.multiply(-1.0D).add(0.0D, 0.8D, 0.0D), 30.0D,
                    (int) Math.round(3 * strength), 0.08D, 0.2D);
            k.cone(grit, CueMotifs.ahead(k, 1.3D, 0.05D), heading.add(0.0D, 1.2D, 0.0D), 25.0D,
                    (int) Math.round(2 * strength), 0.08D, 0.16D);
        }
        if (k.every(6)) {
            k.sound("minecraft:block.gravel.step", 0.2D, 1.3D);
        }
    }

    private static void ladderSlide(CueKit k) {
        if (k.flag("down")) {
            k.sound("minecraft:block.ladder.step", 0.6D, 0.6D);
            k.sound("minecraft:block.wood.hit", 0.35D, 1.8D);
        } else {
            k.sound("minecraft:block.ladder.step", 0.5D, 1.2D);
        }
    }

    private static void vault(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 top = k.anchor().subtract(k.motion().multiply(k.age())).add(heading.multiply(0.8D)).add(0.0D, k.number("height", 1.0D), 0.0D);
        MotionArt.gust(k, 0, top, 0.1D, 0.7D, 0, 6, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("adapt:agility.vault", 0.6D, 1.3D);
        }
    }

    private static void kipUp(CueKit k) {
        CueMotifs.kickUp(k, CueMotifs.ground(k, "floor", "scuff"), k.anchor(), 6, 0.2D);
        k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.8D);
        k.sound("minecraft:block.wool.step", 0.4D, 1.4D);
    }

    private static void roll(CueKit k) {
        Vec3 heading = k.heading();
        k.cone(CueMotifs.ground(k, "floor", "scuff"), k.at(0.0D, 0.05D, 0.0D),
                heading.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 40.0D, 8, 0.1D, 0.25D);
        k.sound("adapt:agility.roll", 0.8D, 1.0D);
    }

    private static void windUp(CueKit k) {
        int bracket = Math.max(1, Math.min(4, k.integer("bracket", 1)));
        MotionArt.gust(k, 0, k.anchor(), 1.5D - 0.2D * bracket, 0.4D, 0, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.4D, 0.6D + 0.2D * bracket);
        }
    }

    private static void dodge(CueKit k) {
        Vec3 direction = k.vector("direction", Vec3.ZERO);
        Vec3 side = direction.lengthSquared() < 1.0E-6D ? CueKit.side(k.heading()) : direction.normalize();
        MotionArt.afterimage(k, 0, k.anchor().subtract(side.multiply(0.4D)), k.motion().multiply(-1.0D)
                .subtract(side.multiply(0.03D)), 0, 9, 0xD8E8FF);
        if (k.at(0)) {
            k.sound("minecraft:entity.breeze.slide", 0.6D, 1.5D);
        }
    }

    private static void footfall(CueKit k) {
    }

    private static void airJump(CueKit k) {
        int left = k.integer("left", 1);
        MotionArt.gust(k, 0, k.at(0.0D, -0.1D, 0.0D).subtract(k.motion().multiply(k.age())), Vec3.UP, 0.2D, 1.1D, 0, 8,
                MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.breeze.jump", 0.6D, 1.4D + 0.12D * Math.max(0, 3 - left));
        }
    }

    private static void grappleFire(CueKit k) {
        Vec3 anchor = k.vector("anchor", null);
        if (anchor == null) {
            return;
        }
        if (k.at(0)) {
            k.sound("adapt:agility.hook_fire", 0.8D, 1.0D);
        }
        MotionArt.impact(k, 0, anchor, 0.7D, 2, 6, MotionArt.WHITE);
        if (k.at(2)) {
            k.cone(k.brush("scuff"), anchor, k.at(0.0D, 1.3D, 0.0D).subtract(anchor), 50.0D, 5, 0.05D, 0.12D);
            k.sound(Id.minecraft("block.chain.place"), anchor, 0.6D, 1.3D);
        }
    }

    private static void grappleRelease(CueKit k) {
        k.sound("adapt:agility.hook_reel", 0.6D, 1.4D);
    }

    private static void platesShed(CueKit k) {
        if (k.flag("don")) {
            int bracket = Math.max(1, Math.min(4, k.integer("bracket", 4)));
            double close = Shells.ease(MotionArt.through(k, 0, 6));
            Looks.shell(k, 0, k.at(0.0D, 0.95D, 0.0D), 1.1D - 0.45D * close, false,
                    MotionArt.strength(k, 0, bracket == 4 ? 14 : 9, 0.5D) * (0.3D + 0.1D * bracket), 0xC8CCD4);
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_iron", 0.4D, 0.7D + 0.15D * bracket);
            }
            return;
        }
        if (k.at(0)) {
            k.cone(k.brush("afterimage"), k.at(0.0D, 1.1D, 0.0D), k.heading().multiply(-1.0D).add(0.0D, 0.2D, 0.0D), 30.0D,
                    4, 0.08D, 0.16D);
            k.sound("minecraft:item.armor.equip_leather", 0.3D, 0.5D);
        }
        Looks.shell(k, 0, k.at(0.0D, 0.95D, 0.0D), 0.6D + 0.6D * MotionArt.through(k, 0, 8), false,
                MotionArt.strength(k, 0, 8, 0.7D) * 0.5D, 0xC8CCD4);
    }

    private static void fearlessRoll(CueKit k) {
        Vec3 ground = k.anchor();
        double scale = Math.min(1.5D, Math.max(1.0D, k.number("fall", 30.0D) / 30.0D));
        MotionArt.crack(k, 0, ground, 1.5D * scale, 0, 26, MotionArt.WHITE);
        MotionArt.gust(k, 1, ground, 0.5D, 2.4D * scale, 0, 9, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.pling", 0.4D, 1.5D);
            k.sound("minecraft:entity.breeze.land", 0.6D, 0.8D);
        }
    }

    private static void windIgnite(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.sound("minecraft:entity.blaze.shoot", 0.3D, 0.7D);
            k.sound("minecraft:block.fire.ambient", 0.4D, 1.4D);
        }
        if (k.at(0) || k.at(3)) {
            double foot = k.age() == 0 ? 0.15D : -0.15D;
            k.cone(k.brush("forge_spark", "minecraft:small_flame"),
                    k.at(0.0D, 0.05D, 0.0D).add(CueKit.side(heading).multiply(foot)),
                    heading.multiply(-1.0D).add(0.0D, 0.6D, 0.0D), 30.0D, 4, 0.12D, 0.24D);
        }
    }

    private static void windDown(CueKit k) {
        k.sound("minecraft:item.armor.equip_leather", 0.3D, 0.5D);
    }
}
