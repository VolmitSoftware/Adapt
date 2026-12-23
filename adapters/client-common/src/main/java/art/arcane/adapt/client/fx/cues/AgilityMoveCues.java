package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility's kernel and adaptation cues: latches, kicks, jumps, dashes, slides, rolls and the run ramp. */
final class AgilityMoveCues {
    private static final Id QUILL = Shells.texture("skyrunner_quill");
    private static final Id OAK_FENCE = Id.minecraft("oak_fence");
    private static final Id LEATHER_EQUIP =Id.minecraft("item.armor.equip_leather");
    private static final double[] STRAP_HEIGHTS = {1.05D, 1.3D, 0.85D, 1.05D};
    static final double STRAP_RADIUS = 0.3D;
    private static final double STRAP_LOOSE = 0.36D;
    private static final double STRAP_WIDTH = 0.1D;
    private static final double STRAP_EDGE = 0.025D;
    private static final double STRAP_ALPHA = 0.95D;
    /** The part of the band's texture that is solid; below it the texture thins out to nothing. */
    private static final double STRAP_SOLID_ROWS = 0.45D;
    private static final double SHOULDER_OPEN = Math.toRadians(110.0D);
    private static final double DIAGONAL = Math.toRadians(35.0D);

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
        cues.cue("vault", 10, AgilityMoveCues::vault);
        cues.cue("kip_up", 1, AgilityMoveCues::kipUp);
        cues.cue("roll", 1, AgilityMoveCues::roll);
        cues.cue("wind_up", 8, AgilityMoveCues::windUp);
        cues.cue("dodge", 9, AgilityMoveCues::dodge);
        cues.cue("footfall", 1, AgilityMoveCues::footfall);
        cues.cue("air_jump", 8, AgilityMoveCues::airJump);
        cues.cue("grapple_fire", 8, AgilityMoveCues::grappleFire);
        cues.cue("grapple_release", 1, AgilityMoveCues::grappleRelease);
        cues.cue("plates_shed", 9, AgilityMoveCues::platesShed);
        cues.cue("wind_straps", 6, AgilityMoveCues::windStraps);
        cues.cue("fearless_roll", 16, AgilityMoveCues::fearlessRoll);
        cues.cue("wind_ignite", 8, AgilityMoveCues::windIgnite);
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

    /**
     * Vault: a leather palm print lands on the rail top, chips of the rail kick back off it and a thin air streak arcs
     * over it along the vault. The server sends the rail it planted on; a kernel vault sends only the obstacle height.
     */
    static void vault(CueKit k) {
        Vec3 heading = k.heading();
        double height = k.number("height", 1.5D);
        Vec3 rail = k.vector("rail", null);
        if (rail == null) {
            rail = k.anchor().subtract(k.motion().multiply(k.age())).add(heading.multiply(0.8D))
                    .add(0.0D, Math.min(height, 1.0D), 0.0D);
        }
        Id block = k.id("block", height > 1.2D ? OAK_FENCE : AgilityArt.STONE);
        double seen = k.firstPersonFade(rail);
        double plant = 0.85D * AgilityArt.fade(k.age(), 4, 9) * seen;
        if (plant > 0.0D) {
            Vec3 palm = rail.add(k.handSide(true).multiply(0.08D)).add(0.0D, 0.012D, 0.0D);
            k.mesh(0, AgilityArt.flat(AgilityArt.SOLID, palm, heading, 0.2D, 0.065D).tint(AgilityArt.LEATHER).alpha(plant));
        }
        Vec3 floor = k.groundAt(rail.subtract(heading.multiply(0.4D)));
        Vec3 kick = heading.multiply(-1.0D).add(0.0D, 0.35D, 0.0D).normalize();
        TradeArt.chipsOut(k, 1, rail, kick, block,
                TradeArt.Chips.thrown(4, 0.1D).floor(floor == null ? rail.y() - 1.0D : floor.y()), k.age(), k.lifetime());
        double streak = 0.5D * AgilityArt.fade(k.age(), 2, 7) * seen;
        if (streak > 0.0D) {
            Vec3 over = heading.multiply(1.1D * Shells.ease(Math.min(1.0D, (k.age() + 1) / 3.0D)));
            k.mesh(10, WorldMeshes.ribbon(AgilityArt.STREAK, rail.add(0.0D, 0.25D, 0.0D).subtract(heading.multiply(0.3D)),
                    new Vec3[]{Vec3.ZERO, over.multiply(0.5D).add(0.0D, 0.35D, 0.0D), over.add(0.0D, 0.2D, 0.0D)},
                    new double[]{0.001D, 0.035D, 0.001D}).tint(AgilityArt.AIR).alpha(streak));
        }
        if (k.at(0)) {
            k.sound(LEATHER_EQUIP, rail, 0.6D, 1.25D);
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

    /**
     * Armor-Up's plating: one leather strap with a pale air edge per bracket, wrapped on the torso. The newest
     * strap draws tight as it arrives. Nothing in first person; the armour bar is that read.
     */
    static void windStraps(CueKit k) {
        if (k.firstPersonActor()) {
            return;
        }
        int bracket = bracket(k);
        double drift = CueKit.flat(k.motion()).length() > 0.05D ? k.age() * 0.05D : 0.0D;
        for (int i = 0; i < bracket; i++) {
            double tighten = i == bracket - 1 ? Math.min(1.0D, k.age() / 4.0D) : 1.0D;
            strap(k, i, STRAP_RADIUS + (STRAP_LOOSE - STRAP_RADIUS) * (1.0D - tighten), 0.0D, STRAP_ALPHA, drift);
        }
    }

    /** The plating decays: every strap slips down and loosens as it fades, and a breath of air leaves behind. */
    static void platesShed(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.3D, 0.5D);
        }
        if (k.firstPersonActor()) {
            return;
        }
        double t = Math.min(1.0D, k.age() / 8.0D);
        for (int i = 0; i < bracket(k); i++) {
            strap(k, i, STRAP_RADIUS + (STRAP_LOOSE + 0.02D - STRAP_RADIUS) * t, 0.3D * t, STRAP_ALPHA * (1.0D - t), 0.0D);
        }
        Vec3 back = AgilityArt.flatUnit(k.vector("direction", Vec3.ZERO), k.heading()).multiply(-1.0D);
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        MotionArt.thrust(k, 8, chest.add(back.multiply(1.0D)), chest, 0.04D, 0, 8, AgilityArt.AIR);
    }

    private static int bracket(CueKit k) {
        return Math.max(1, Math.min(4, k.integer("bracket", 1)));
    }

    /**
     * Strap {@code index} on the torso: chest, shoulders open across the front, waist, then a diagonal from shoulder to
     * hip. Two slots each, the leather and its scrolling air edge.
     */
    private static void strap(CueKit k, int index, double radius, double drop, double alpha, double drift) {
        double yaw = Math.toRadians(k.bodyYaw());
        Vec3 facing = new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw));
        Vec3 axis = index == 3 ? Vec3.UP.multiply(Math.cos(DIAGONAL)).add(CueKit.side(facing).multiply(Math.sin(DIAGONAL)))
                : Vec3.UP;
        double back = Math.atan2(facing.z(), -facing.x());
        double from = index == 1 ? back - SHOULDER_OPEN : 0.0D;
        double to = index == 1 ? back + SHOULDER_OPEN : Math.PI * 2.0D;
        Vec3 centre = k.at(0.0D, STRAP_HEIGHTS[index] - drop, 0.0D);
        k.mesh(index * 2, WorldMeshes.arcBand(AgilityArt.SOLID, centre, radius, -STRAP_WIDTH * 0.5D, STRAP_WIDTH * 0.5D, from, to)
                .axis(axis).rows(0.0D, STRAP_SOLID_ROWS).tint(AgilityArt.LEATHER).alpha(alpha));
        k.mesh(index * 2 + 1, WorldMeshes.arcBand(AgilityArt.STREAK, centre, radius + 0.004D, STRAP_WIDTH * 0.5D - STRAP_EDGE,
                STRAP_WIDTH * 0.5D, from, to).axis(axis).scroll(drift, 0.0D).tint(AgilityArt.AIR).alpha(alpha));
    }

    /** A big roll's scuff: a long tapering card of the floor laid along the path with a low air skirt at each side. */
    static void fearlessRoll(CueKit k) {
        Id floor = k.id("floor", AgilityArt.STONE);
        Vec3 heading = AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 side = CueKit.side(heading);
        double length = scuffLength(k.number("fall", 30.0D));
        Vec3 ground = k.ground();
        k.mesh(0, WorldMeshes.card(TradeArt.blockTexture(floor), ground, new double[]{0.025D, 0.175D}, new double[]{length, 0.0D})
                .axis(heading).across(side).tint(0xFFFFFF).alpha(0.7D * AgilityArt.fade(k.age(), 6, 16)));
        double spread = 0.4D * Math.min(1.0D, k.age() / 6.0D);
        double skirt = 0.35D * AgilityArt.fade(k.age(), 3, 9);
        if (skirt > 0.0D) {
            for (int i = 0; i < 2; i++) {
                Vec3 out = side.multiply(i == 0 ? 1.0D : -1.0D);
                Vec3 centre = ground.add(heading.multiply(length * 0.4D)).add(out.multiply(0.2D + spread)).add(0.0D, 0.075D, 0.0D);
                k.mesh(1 + i, AgilityArt.card(AgilityArt.SOLID, centre, heading, Vec3.UP, 1.2D, 0.075D).tint(AgilityArt.AIR)
                        .alpha(skirt));
            }
        }
        if (k.at(0) || k.at(3)) {
            Vec3 beat = ground.add(heading.multiply(length * (k.age() == 0 ? 0.25D : 0.65D)));
            k.cone(k.block(floor), beat, heading.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 35.0D, 5, 0.08D, 0.2D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.big_fall", 0.7D, 1.1D);
        }
    }

    /** 2.2 blocks at a 30 block drop, growing with the fall to 3.3 at 45 blocks and over. */
    static double scuffLength(double fall) {
        return 2.2D * Math.min(1.5D, Math.max(1.0D, fall / 30.0D));
    }

    /** Top speed: torn-air streaks peel back off alternating heels with a kick of floor grit. */
    static void windIgnite(CueKit k) {
        Id floor = k.id("floor", AgilityArt.STONE);
        Vec3 heading = AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 back = heading.multiply(-1.0D);
        Vec3 side = CueKit.side(heading);
        for (int i = 0; i < 2; i++) {
            Vec3 heel = k.at(0.0D, 0.05D, 0.0D).add(side.multiply(i == 0 ? 0.15D : -0.15D));
            MotionArt.thrust(k, i, heel.add(back.multiply(1.1D)).add(0.0D, 0.1D, 0.0D), heel, 0.035D, i * 3, 5, AgilityArt.AIR);
            if (k.at(i * 3)) {
                k.cone(k.block(floor), heel, back.add(0.0D, 0.6D, 0.0D), 30.0D, 3, 0.06D, 0.14D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.35D, 1.5D);
        }
    }

    private static void windDown(CueKit k) {
        k.sound("minecraft:item.armor.equip_leather", 0.3D, 0.5D);
    }
}
