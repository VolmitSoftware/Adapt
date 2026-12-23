package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/** Taming's pair-ability cues and the pet beats drawn on the animal itself: paws, hide, leash, collar and mouth. */
final class TamingPairCues {
    static final Id PAWS = Shells.texture("paws");
    static final Id STREAK = Shells.texture("streak");
    static final Id SAND = Shells.texture("time_sand");
    static final Id SUSPENDED = Shells.texture("suspended_sand");
    static final Id RUNE_BAND = Shells.texture("rune_band");
    static final Id FOAM = Shells.texture("foam");
    static final Id FUR = Shells.texture("tint_band");
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final int HIDE = SkillMaterial.TAMING_HIDE.packed();
    private static final int GOLD = SkillMaterial.TAMING_GOLD.packed();
    private static final int BRASS = SkillMaterial.CHRONOS_BRASS.packed();
    private static final int SAND_TONE = SkillMaterial.CHRONOS_SAND.packed();
    private static final int STEEL = 0xA9B2B8;
    private static final int RUNE = 0x40E0D0;
    private static final int COPPER = 0xC47A48;
    private static final int BLOOD = 0x8A1E1E;
    private static final int STONE_SHADOW = 0x5A5A5A;
    private static final int STONE = 0x8F8F8F;
    private static final int LINEN = 0xE8E0D0;
    private static final int CREAM = 0xE6DCC8;
    private static final int FOAM_WHITE = 0xF0FAFF;
    private static final int XP_GREEN = 0xB5F05A;
    private static final int XP_CORE = 0xEFFF9A;
    private static final int OAK = 0xA07850;
    private static final int PRISMARINE = 0x5FA89A;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id TRIDENT = Id.minecraft("trident");
    private static final Id GRAVEL_STEP = Id.minecraft("block.gravel.step");
    private static final Map<Long, double[]> EASED = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, double[]> eldest) {
            return size() > 128;
        }
    };

    private TamingPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("debt_borrow", 10, TamingPairCues::debtBorrow);
        cues.cue("debt_dial", 1, TamingPairCues::debtDial);
        cues.cue("dosed_bite", 6, TamingPairCues::dosedBite);
        cues.cue("dosed_drip", 1, TamingPairCues::dosedDrip);
        cues.cue("second_pour", 12, TamingPairCues::secondPour);
        cues.cue("second_pour_carry", 1, TamingPairCues::secondPourCarry);
        cues.cue("carrier_fangs", 10, TamingPairCues::carrierFangs);
        cues.timed("frozen_quarry", 60, TamingPairCues::frozenQuarry);
        cues.cue("linger_hand", 1, TamingPairCues::lingerHand);
        cues.cue("scout_pace", 20, TamingPairCues::scoutPace);
        cues.cue("orb_carry", 1, TamingPairCues::orbCarry);
        cues.cue("orb_deliver", 7, TamingPairCues::orbDeliver);
        cues.cue("steed_mount", 12, TamingPairCues::steedMount);
        cues.cue("red_pulse", 12, TamingPairCues::redPulse);
        cues.cue("stone_back", 10, TamingPairCues::stoneBack);
        cues.cue("bubble_trail", 14, TamingPairCues::bubbleTrail);
        cues.cue("smoke_cover", 10, TamingPairCues::smokeCover);
        cues.cue("sharpen", 6, TamingPairCues::sharpen);
        cues.cue("fang_glint", 8, TamingPairCues::fangGlint);
        cues.hard("fang_nick", 6, TamingPairCues::fangNick);
        cues.hard("avenge_strike", 4, TamingPairCues::avengeStrike);
        cues.cue("guard_catch", 14, TamingPairCues::guardCatch);
        cues.cue("guard_hit", 4, TamingPairCues::guardHit);
        cues.cue("stable_bias", 14, TamingPairCues::stableBias);
    }

    static void debtBorrow(CueKit k) {
        Vec3 feet = k.anchor();
        if (k.at(0)) {
            ChronosArt.sandFall(k, feet.add(0.0D, 0.5D, 0.0D), 5, 0.15D);
            if (k.flag("sound")) {
                k.sound("minecraft:block.sand.fall", 0.4D, 1.2D);
                k.sound("minecraft:block.lever.click", 0.4D, 1.4D);
            }
        }
        double alpha = 0.8D * hold(k.age(), 2, 10);
        if (alpha > 0.0D) {
            Vec3 along = level(k.look());
            k.mesh(0, card(PAWS, feet.add(0.0D, 0.04D, 0.0D).subtract(along.multiply(0.125D)), along, 0.25D, 0.2D)
                    .tint(GOLD).alpha(alpha));
        }
    }

    static void debtDial(CueKit k) {
        double share = eased(k, clamp(k.number("share", 1.0D)), 4);
        if (share <= 0.0D) {
            return;
        }
        double strength = k.envelope(4, 6);
        Vec3 center = k.anchor().add(0.0D, 0.04D, 0.0D);
        k.mesh(0, WorldMeshes.disc(SAND, center, 0.45D, 0.55D).turn(-Math.PI * 0.5D).sweep(0.0D, Math.PI * 2.0D * share)
                .segments(Math.max(6, (int) Math.round(48.0D * share))).repeat(Math.max(1.0D, Math.round(12.0D * share)) * share)
                .tint(SAND_TONE).alpha(0.9D * strength));
        k.mesh(1, WorldMeshes.disc(MeshArt.BAND, center.add(0.0D, 0.005D, 0.0D), 0.55D, 0.57D).segments(48)
                .tint(BRASS).alpha(0.9D * strength));
    }

    static void dosedBite(CueKit k) {
        boolean harmful = k.flag("harmful");
        int colour = k.color("color", new Rgb(160, 110, 200)).packed();
        Vec3 mouth = k.anchor();
        Vec3 owner = k.entity("from");
        Vec3 toward = owner == null ? level(k.look()) : level(owner.subtract(mouth));
        Vec3 start = mouth.add(toward.multiply(0.5D)).add(0.0D, 0.25D, 0.0D);
        if (k.age() <= 5) {
            double drawn = Shells.ease((k.age() + 1.0D) / 2.0D);
            double drained = k.age() <= 2 ? 0.0D : (k.age() - 2.0D) / 3.0D;
            Vec3[] points = new Vec3[4];
            double[] widths = new double[4];
            for (int point = 0; point < 4; point++) {
                double t = drained + (1.0D - drained) * point / 3.0D;
                double along = 1.0D - (1.0D - t) * drawn;
                Vec3 at = start.add(mouth.subtract(start).multiply(along)).add(0.0D, Math.sin(along * Math.PI) * 0.08D, 0.0D);
                points[point] = at.subtract(start);
                widths[point] = 0.05D - 0.03D * point / 3.0D;
            }
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, start, points, widths).tint(colour).alpha(0.7D));
        }
        for (int drop = 0; drop < 3; drop++) {
            Vec3 from = start.add(mouth.subtract(start).multiply(0.3D + 0.2D * drop));
            BrewDrops.fling(k, 1 + drop, colour, from, mouth.subtract(from).multiply(0.25D), 0.035D, 0.0D, 2 + drop,
                    mouth.y() - 0.05D, 1, 0.9D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.empty", 0.5D, harmful ? 0.9D : 1.2D);
        }
        if (k.at(3)) {
            k.sound(eatSound(k.id("species", null)), k.anchor(), 0.5D, 1.0D);
        }
    }

    private static Id eatSound(Id species) {
        if (species != null && ("wolf".equals(species.path()) || "cat".equals(species.path()))) {
            return Id.minecraft("entity." + species.path() + ".eat");
        }
        return Id.minecraft("entity.generic.drink");
    }

    static void dosedDrip(CueKit k) {
        int colour = k.color("color", new Rgb(160, 110, 200)).packed();
        int start = k.age() - k.age() % 14;
        Vec3 jaw = k.anchor().add(level(k.look()).multiply(0.35D)).add(0.0D, 0.55D, 0.0D);
        BrewDrops.fling(k, (start / 14) % 2, colour, jaw, Vec3.ZERO, 0.03D, 0.06D, start, BrewDrops.floorY(k, jaw), 8,
                k.envelope(4, 6));
    }

    static void secondPour(CueKit k) {
        int colour = k.color("color", new Rgb(255, 120, 160)).packed();
        Vec3 base = k.anchor();
        if (k.flag("mark")) {
            double rise = Shells.ease((k.age() + 1.0D) / 8.0D);
            double alpha = 0.4D * (1.0D - k.age() / 12.0D);
            for (int wisp = 0; wisp < 2; wisp++) {
                Vec3[] points = new Vec3[4];
                for (int point = 0; point < 4; point++) {
                    double t = point / 3.0D;
                    double angle = k.age() * 0.3D + t * 2.4D + wisp * Math.PI;
                    points[point] = new Vec3(Math.cos(angle) * 0.4D, 0.1D + 0.7D * rise * t, Math.sin(angle) * 0.4D);
                }
                k.mesh(wisp, WorldMeshes.ribbon(MeshArt.BAND, base, points, new double[]{0.05D, 0.05D, 0.04D, 0.02D})
                        .fades(1.0D, 0.8D, 0.5D, 0.0D).tint(colour).alpha(alpha));
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 5.0D));
        double reach = radius * Shells.ease((k.age() + 1.0D) / 6.0D);
        Vec3 centre = base.add(0.0D, 0.05D, 0.0D);
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, centre, Math.max(0.0D, reach - 0.12D), reach).segments(40)
                .tint(colour).alpha(0.7D * k.envelope(3, 5)));
        for (int drop = 0; drop < 4; drop++) {
            double angle = drop * Math.PI * 0.5D + 0.4D;
            Vec3 from = base.add(0.0D, 0.3D, 0.0D);
            BrewDrops.fling(k, 1 + drop, colour, from, new Vec3(Math.cos(angle) * 0.08D, 0.28D, Math.sin(angle) * 0.08D), 0.04D,
                    0.25D, 0, BrewDrops.floorY(k, from), 6, 0.9D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.5D, 1.3D);
        }
    }

    static void secondPourCarry(CueKit k) {
        int colour = k.color("color", new Rgb(255, 120, 160)).packed();
        Vec3 base = k.anchor();
        double fade = 0.3D * k.envelope(4, 6);
        for (int wisp = 0; wisp < 2; wisp++) {
            Vec3[] points = new Vec3[4];
            for (int point = 0; point < 4; point++) {
                double t = point / 3.0D;
                double angle = k.age() * 0.12D + t * 2.4D + wisp * Math.PI;
                points[point] = new Vec3(Math.cos(angle) * 0.45D, 0.15D + 0.55D * t, Math.sin(angle) * 0.45D);
            }
            k.mesh(wisp, WorldMeshes.ribbon(MeshArt.BAND, base, points, new double[]{0.03D, 0.035D, 0.03D, 0.015D})
                    .fades(0.0D, 1.0D, 0.8D, 0.0D).tint(colour).alpha(fade));
        }
    }

    static void carrierFangs(CueKit k) {
        int colour = k.color("color", new Rgb(110, 190, 90)).packed();
        Vec3 start = k.anchor();
        Vec3 span = k.vector("to", start).subtract(start);
        double reach = Shells.ease((k.age() + 1.0D) / 6.0D);
        Vec3[] points = new Vec3[5];
        double[] widths = new double[5];
        for (int point = 0; point < 5; point++) {
            double t = point / 4.0D * reach;
            points[point] = span.multiply(t).add(0.0D, Math.sin(t * Math.PI) * 0.3D, 0.0D);
            widths[point] = 0.035D - 0.015D * point / 4.0D;
        }
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, start, points, widths).tint(colour).alpha(0.8D * k.envelope(3, 5)));
        if (k.at(0) && k.flag("sound")) {
            k.sound("minecraft:entity.witch.drink", 0.4D, 0.6D);
        }
    }

    static void frozenQuarry(CueKit k) {
        int ticks = Math.max(8, k.integer("ticks", k.lifetime()));
        Vec3 feet = k.anchor();
        if (k.at(0)) {
            ChronosArt.dial(k, feet, 0.9D, -0.03D);
            k.sound("minecraft:block.lever.click", 0.5D, 0.8D);
            k.sound("minecraft:block.copper.place", 0.4D, 0.9D);
        }
        if (k.age() >= 6) {
            double strength = 0.7D * k.envelope(4, 6);
            ChronosArt.heldDial(k, 0, feet, 0.6D, strength);
            if (k.age() < ticks - 6) {
                ChronosArt.hands(k, feet.add(0.0D, 0.05D, 0.0D), 0.45D, 1, 30.0D);
            }
        }
        java.util.Random shell = new java.util.Random(Double.doubleToLongBits(feet.x() * 31.0D + feet.z()));
        boolean falling = k.age() >= ticks - 6;
        for (int grain = 0; grain < 8; grain++) {
            Vec3 spoke = new Vec3(shell.nextGaussian(), Math.abs(shell.nextGaussian()), shell.nextGaussian());
            Vec3 at = feet.add(0.0D, 0.7D, 0.0D).add(spoke.normalize().multiply(0.55D));
            if (!falling) {
                k.mesh(1 + grain, WorldMeshes.sprite(SUSPENDED, at, 0.06D, 0.06D).tint(SAND_TONE)
                        .alpha(Shells.ease((k.age() + 1.0D) / 3.0D)));
            } else if (k.at(ticks - 6)) {
                ChronosArt.sandFall(k, at, 1, 0.02D);
            }
        }
        if (k.at(ticks - 1)) {
            k.sound("minecraft:block.sand.fall", 0.4D, 1.1D);
        }
    }

    static void lingerHand(CueKit k) {
        double share = eased(k, clamp(k.number("share", 1.0D)), 3);
        double strength = k.envelope(4, 6);
        if (strength <= 0.0D) {
            return;
        }
        Vec3 center = k.anchor().add(0.0D, 0.04D, 0.0D);
        k.mesh(0, WorldMeshes.card(Shells.texture("chrono_hand"), center, new double[]{0.045D, 0.045D},
                        new double[]{0.32D, 0.0D}).axis(ChronosArt.spoke(360.0D * share))
                .across(CueKit.side(ChronosArt.spoke(360.0D * share))).tint(BRASS).alpha(strength));
        if (k.every(10)) {
            int grains = (int) Math.round(2.0D * share);
            if (grains > 0) {
                ChronosArt.sandFall(k, k.anchor().add(0.0D, 0.5D, 0.0D), grains, 0.1D);
            }
        }
    }

    static void scoutPace(CueKit k) {
        Vec3 dash = k.heading();
        Vec3 across = CueKit.side(dash);
        Id texture = TradeArt.blockTexture(k.id("block", DIRT));
        double fade = 0.6D * (1.0D - k.age() / 20.0D);
        for (int hoof = 0; hoof < 4; hoof++) {
            Vec3 foot = k.anchor().add(dash.multiply(hoof < 2 ? 0.45D : -0.45D)).add(across.multiply(hoof % 2 == 0 ? 0.25D : -0.25D));
            Vec3 ground = k.groundAt(foot);
            Vec3 at = ground == null ? foot.add(0.0D, 0.02D, 0.0D) : ground;
            k.mesh(hoof, card(texture, at, dash.multiply(-1.0D), 0.22D, 0.12D).tint(0xB3B3B3).alpha(fade));
        }
        if (k.during(1, 7)) {
            for (int hoof = 0; hoof < 2; hoof++) {
                Vec3 front = k.anchor().add(dash.multiply(0.45D)).add(across.multiply(hoof == 0 ? 0.25D : -0.25D)).add(0.0D, 0.1D, 0.0D);
                k.point(k.brush("xp_glint").tint(SkillMaterial.DISCOVERY_GLINT), front, dash.multiply(-0.04D));
            }
        }
        if (k.at(0)) {
            k.sound(paceSound(k.id("species", null)), k.anchor(), 0.5D, 1.1D);
        }
    }

    /** A surging mount's footfall: a horse gallops, a camel dashes, the rest step. */
    static Id paceSound(Id species) {
        if (species != null && "horse".equals(species.path())) {
            return Id.minecraft("entity.horse.gallop");
        }
        if (species != null && "camel".equals(species.path())) {
            return Id.minecraft("entity.camel.dash");
        }
        return SpeciesSounds.of(species, SpeciesSounds.Voice.STEP).orElse(GRAVEL_STEP);
    }

    static Vec3 mouth(CueKit k, double drop, double forward) {
        Vec3 face = Vec3.fromRotation((float) k.bodyYaw(), 0.0F);
        return k.anchor().add(0.0D, 0.68D - drop, 0.0D).add(level(face).multiply(forward));
    }

    static double orbRadius(int points) {
        double steps = Math.min(6.0D, Math.log(Math.max(1, points)) / Math.log(2.0D));
        return 0.07D + 0.01D * steps;
    }

    static void orbCarry(CueKit k) {
        double strength = k.envelope(3, 4);
        double radius = orbRadius(k.integer("points", 1));
        double stride = Math.min(1.0D, CueKit.flat(k.motion()).length() * 6.0D);
        Vec3 at = mouth(k, 0.12D, 0.42D).add(0.0D, Math.sin(k.age() * 0.9D) * 0.02D * stride, 0.0D);
        k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, at, radius, 6, 0.0D, 1.0D).segments(10).tint(XP_GREEN).alpha(0.85D * strength));
        k.mesh(1, WorldMeshes.sphere(MeshArt.BAND, at, radius * 0.6D, 6, 0.0D, 1.0D).segments(10).tint(XP_CORE).alpha(strength));
        if (k.every(8)) {
            k.point(k.brush("xp_glint"), at, new Vec3(0.0D, 0.02D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.wolf.ambient", 0.3D, 1.3D);
        }
    }

    static void orbDeliver(CueKit k) {
        Vec3 owner = k.entity("to");
        if (owner == null) {
            return;
        }
        Vec3 from = k.anchor();
        Vec3 hip = owner.add(0.0D, 0.9D, 0.0D).add(CueKit.side(k.heading()).multiply(0.3D));
        double t = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
        Vec3 at = from.add(hip.subtract(from).multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.4D, 0.0D);
        double shrink = k.age() <= 3 ? 1.0D : Math.max(0.0D, (6.0D - k.age()) / 3.0D);
        double fade = k.nearCamera(at) * k.firstPersonFade(at);
        if (shrink > 0.0D && fade > 0.0D) {
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, at, 0.08D * shrink, 6, 0.0D, 1.0D).segments(10).tint(XP_GREEN)
                    .alpha(0.85D * fade));
        }
        if (k.at(6)) {
            k.sound(Id.minecraft("entity.experience_orb.pickup"), owner, 0.5D, 0.9D + k.random().nextDouble() * 0.2D);
        }
    }

    static void steedMount(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, 1.5D, 0.0D);
        double cinch = Shells.ease((k.age() + 1.0D) / 6.0D);
        TradeArt.strap(k, 0, chest, 0.75D - 0.13D * cinch, hold(k.age(), 6, 12));
        Vec3 front = level(Vec3.fromRotation((float) k.bodyYaw(), 0.0F));
        if (k.during(2, 9)) {
            double rune = Math.min(Shells.ease((k.age() - 1.0D) / 2.0D), hold(k.age(), 5, 9));
            Vec3 plate = k.anchor().add(0.0D, 2.7D * 0.62D, 0.0D).add(front.multiply(0.42D));
            Vec3 across = CueKit.side(front);
            k.mesh(1, card(RUNE_BAND, plate.subtract(across.multiply(0.3D)), across, 0.6D, 0.06D).tint(RUNE).alpha(0.6D * rune));
        }
        if (k.at(2)) {
            for (int fleck = 0; fleck < 3; fleck++) {
                Vec3 shoulder = k.anchor().add(0.0D, 2.4D, 0.0D).add(CueKit.side(front).multiply(fleck - 1.0D).multiply(0.45D));
                k.point(k.dust(Rgb.of(COPPER), 0.6F), shoulder, new Vec3(0.0D, -0.03D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.6D, 0.9D);
        }
        if (k.at(3)) {
            k.sound("minecraft:entity.iron_golem.step", 0.5D, 1.0D);
        }
    }

    static void redPulse(CueKit k) {
        Vec3 owner = k.entity("to");
        if (owner == null) {
            return;
        }
        Vec3 back = k.anchor().add(0.0D, 0.6D, 0.0D);
        Vec3 hip = owner.add(0.0D, 0.9D, 0.0D).add(level(back.subtract(owner)).multiply(0.3D));
        double near = k.nearCamera(hip);
        Vec3 end = back.add(hip.subtract(back).multiply(near < 1.0D ? 0.6D + 0.4D * near : 1.0D));
        double leash = k.age() < 8 ? 1.0D : Math.max(0.0D, (12.0D - k.age()) / 4.0D);
        if (leash > 0.0D) {
            NatureLooks.leash(k, 0, back, end, leash, HIDE);
        }
        if (k.during(1, 6)) {
            double t = (k.age() - 1.0D) / 4.0D;
            Vec3 bead = back.add(end.subtract(back).multiply(t));
            k.mesh(4, WorldMeshes.sphere(MeshArt.BAND, bead, 0.06D, 6, 0.0D, 1.0D).segments(10).tint(BLOOD).alpha(0.9D));
        }
        if (k.age() >= 5) {
            MotionArt.impact(k, 5, end, 0.25D * Math.max(0.3D, near), 5, 6, BLOOD);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.wolf.hurt", 0.4D, 0.8D);
        }
        if (k.at(5)) {
            k.sound(Id.minecraft("entity.warden.heartbeat"), owner, 0.6D, 1.0D);
        }
    }

    static void stoneBack(CueKit k) {
        Vec3 feet = k.anchor().add(0.0D, 0.03D, 0.0D);
        if (k.flag("resist")) {
            Looks.wave(k, 0, feet, 0.3D, 0.8D, STONE);
            if (k.at(0)) {
                k.sound("minecraft:block.deepslate.step", 0.4D, 1.0D);
            }
            return;
        }
        Vec3 along = level(k.look());
        double paws = 0.55D * hold(k.age(), 2, 10);
        if (paws > 0.0D) {
            k.mesh(0, card(PAWS, feet.add(along.multiply(0.15D)), along, 0.22D, 0.18D).tint(STONE_SHADOW).alpha(paws));
            k.mesh(1, card(PAWS, feet.subtract(along.multiply(0.4D)), along, 0.22D, 0.18D).tint(STONE_SHADOW).alpha(paws));
        }
        TradeArt.chipsOut(k, 2, feet, Vec3.UP, k.id("block", Id.minecraft("stone")),
                TradeArt.Chips.settle(3, 0.06D, 0.08D, feet.y()), k.age(), 10);
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.4D, 1.2D);
        }
    }

    static void bubbleTrail(CueKit k) {
        boolean petWet = k.flag("pet_wet");
        boolean ownerWet = k.flag("owner_wet");
        Vec3 span = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        Vec3 pet = k.anchor();
        if (petWet && ownerWet && span.lengthSquared() > 0.01D) {
            double drawn = Shells.ease((k.age() + 1.0D) / 4.0D);
            double fade = hold(k.age(), 8, 14);
            Vec3[] points = new Vec3[5];
            double[] widths = new double[5];
            double sag = Math.min(0.6D, span.length() * 0.08D);
            for (int point = 0; point < 5; point++) {
                double t = drawn * point / 4.0D;
                points[point] = span.multiply(t).add(0.0D, -Math.sin(t * Math.PI) * sag, 0.0D);
                widths[point] = 0.08D;
            }
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, pet, points, widths).tint(FOAM_WHITE).alpha(0.6D * fade));
            if (k.during(2, 11) && k.every(2)) {
                double t = (k.age() - 2.0D) / 8.0D;
                k.point(k.brush("bubble_stream"), pet.add(span.multiply(t)), new Vec3(0.0D, 0.05D, 0.0D));
            }
            if (k.age() >= 6) {
                k.mesh(1, WorldMeshes.disc(FOAM, pet.add(span), 0.0D, 0.3D).segments(20).tint(FOAM_WHITE)
                        .alpha(0.6D * MeshArt.fade(k.age() - 6, 8)));
            }
            if (k.at(6)) {
                k.sound(Id.minecraft("block.bubble_column.bubble_pop"), pet.add(span), 0.4D, 1.0D);
            }
        } else {
            double radius = petWet ? 0.35D : 0.3D;
            k.mesh(0, WorldMeshes.disc(FOAM, pet, 0.0D, radius).segments(20).tint(FOAM_WHITE).alpha(0.6D * MeshArt.fade(k.age(), 14)));
            if (petWet) {
                if (k.at(1) || k.at(4)) {
                    k.point(k.brush("bubble_stream"), pet, new Vec3(0.0D, 0.05D, 0.0D));
                }
            } else if (k.at(0)) {
                k.cone(k.brush("minecraft:splash"), pet, Vec3.UP, 60.0D, 6, 0.1D, 0.2D);
            }
            if (ownerWet && k.at(6)) {
                k.sound(Id.minecraft("block.bubble_column.bubble_pop"), pet.add(span), 0.4D, 1.0D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.dolphin.splash", 0.5D, 1.2D);
        }
    }

    static void smokeCover(CueKit k) {
        double height = Math.max(0.3D, k.number("height", 0.85D));
        Vec3 back = k.anchor().add(0.0D, height * 0.8D, 0.0D);
        Vec3 ground = k.ground();
        java.util.Random tufts = new java.util.Random(Double.doubleToLongBits(back.x() * 17.0D + back.z()));
        for (int tuft = 0; tuft < 4; tuft++) {
            Vec3 out = CueKit.turn(SOUTH, tufts.nextDouble() * 360.0D);
            double t = k.age();
            Vec3 at = back.add(out.multiply(0.06D * t)).add(0.0D, -0.004D * t * t, 0.0D);
            if (at.y() < ground.y() + 0.02D) {
                at = new Vec3(at.x(), ground.y() + 0.02D, at.z());
            }
            k.mesh(tuft, card(FUR, at, out, 0.08D, 0.05D).turn(t * 0.4D).tint(tuft == 0 ? GOLD : HIDE)
                    .alpha(MeshArt.fade(k.age(), 10)));
        }
        if (k.at(0)) {
            Id species = k.id("species", null);
            if (species != null && "wolf".equals(species.path())) {
                k.sound("minecraft:entity.wolf.shake", 0.5D, 1.0D);
            } else {
                SpeciesSounds.of(species, SpeciesSounds.Voice.AMBIENT).ifPresent((Id sound) -> k.sound(sound, k.anchor(), 0.3D, 1.0D));
            }
        }
    }

    static void sharpen(CueKit k) {
        Vec3 wheel = k.anchor();
        Vec3 facing = level(k.look());
        if (k.at(0) || k.at(4)) {
            Vec3 spoke = CueKit.side(facing).multiply(0.25D);
            k.cone(k.brush("steel_spark").tint(new Rgb(210, 222, 235)), wheel.add(spoke), CueKit.side(facing).add(0.0D, 0.6D, 0.0D),
                    30.0D, 3, 0.15D, 0.3D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.grindstone.use", 0.7D, 1.2D);
        }
    }

    static void fangGlint(CueKit k) {
        GearMeshes.glint(k, 0, 0xE8ECF0, k.anchor(), 0.06D, 0, 8);
        if (k.at(2)) {
            k.scatter(k.brush("steel_spark"), k.anchor(), 2, 0.03D, 0.02D);
        }
    }

    static void fangNick(CueKit k) {
        Vec3 bite = k.heading();
        Vec3 across = CueKit.side(bite);
        double fade = MeshArt.fade(k.age(), 6);
        Vec3 start = k.anchor().subtract(across.multiply(0.15D));
        k.mesh(0, card(GearMeshes.SLASH, start, across.add(0.0D, 0.25D, 0.0D), 0.3D, 0.03D).tint(STEEL).alpha(0.8D * fade));
        k.mesh(1, card(MeshArt.BAND, start.add(0.0D, 0.02D, 0.0D), across.add(0.0D, 0.25D, 0.0D), 0.3D, 0.008D).tint(0xE8D9A0)
                .alpha(0.7D * fade));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.nodamage", 0.3D, 1.5D);
        }
    }

    static void avengeStrike(CueKit k) {
        MotionArt.impact(k, 0, k.anchor(), 0.3D, 0, 4, LINEN);
        if (k.at(1)) {
            k.cone(k.brush("dustwave").tint(new Rgb(244, 230, 208)), k.anchor(), k.heading().multiply(-1.0D), 50.0D, 3, 0.05D, 0.1D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.7D, 0.9D);
            k.sound("minecraft:block.wool.hit", 0.4D, 1.0D);
        }
    }

    static void guardCatch(CueKit k) {
        Vec3 shot = k.heading();
        Id item = k.id("item", Id.minecraft("arrow"));
        furPuff(k, shot);
        Vec3 jaw = k.anchor().add(0.0D, 0.55D, 0.0D).add(shot.multiply(-0.35D));
        double floor = BrewDrops.floorY(k, jaw);
        if (k.age() >= 8) {
            int t = k.age() - 8;
            double fade = t < 2 ? 1.0D : MeshArt.fade(t - 2, 6);
            if (TRIDENT.equals(item)) {
                double y = Math.max(floor + 0.03D, jaw.y() - 0.04D * t * t);
                Quat lie = facing(shot);
                k.mesh(10, WorldMeshes.box(new Vec3(jaw.x(), y, jaw.z()), new Transform(Vec3.ZERO, lie,
                        new Vec3(0.04D, 0.04D, 0.5D), Quat.IDENTITY)).tint(PRISMARINE).alpha(fade));
            } else {
                for (int half = 0; half < 2; half++) {
                    Vec3 side = CueKit.side(shot).multiply(half == 0 ? 0.08D : -0.08D);
                    double y = Math.max(floor + 0.02D, jaw.y() - 0.04D * t * t);
                    Vec3 at = new Vec3(jaw.x() + side.x(), y, jaw.z() + side.z());
                    Quat spin = facing(CueKit.turn(shot, (half == 0 ? 40.0D : -40.0D) * Math.min(t, 4)));
                    k.mesh(10 + half, WorldMeshes.box(at, new Transform(Vec3.ZERO, spin, new Vec3(0.03D, 0.03D, 0.25D),
                            Quat.IDENTITY)).tint(half == 0 ? OAK : 0x8A8A8A).alpha(fade));
                }
            }
        }
        if (k.at(8)) {
            if (TRIDENT.equals(item)) {
                k.sound("minecraft:item.trident.hit_ground", 0.4D, 1.0D);
            } else {
                k.sound("minecraft:block.bamboo.break", 0.3D, 1.6D);
            }
        }
    }

    static void guardHit(CueKit k) {
        furPuff(k, k.heading());
    }

    private static void furPuff(CueKit k, Vec3 shot) {
        if (k.at(0)) {
            Vec3 chest = k.anchor().add(0.0D, 0.5D, 0.0D);
            for (int tuft = 0; tuft < 4; tuft++) {
                k.point(k.brush("dustwave").tint(Rgb.of(tuft % 2 == 0 ? HIDE : CREAM)), chest,
                        shot.multiply(0.06D).add(k.gauss(0.02D), 0.01D, k.gauss(0.02D)));
            }
            Id hurt = SpeciesSounds.of(k.id("species", null), SpeciesSounds.Voice.HURT).orElse(Id.minecraft("entity.wolf.hurt"));
            k.sound(hurt, k.anchor(), 0.5D, 1.3D);
        }
    }

    static void stableBias(CueKit k) {
        double height = k.number("height", 0.85D);
        double width = k.number("width", 0.6D);
        Vec3 neck = k.anchor().add(0.0D, height * 0.75D, 0.0D).add(level(k.look()).multiply(width * 0.35D));
        double cinch = Shells.ease((k.age() + 1.0D) / 4.0D);
        double radius = Math.max(0.12D, width * (0.6D - 0.15D * cinch));
        NatureLooks.collar(k, 0, neck, radius, 0.8D * hold(k.age(), 8, 14), GOLD);
        if (k.at(3)) {
            k.scatter(k.brush("sawdust").tint(Rgb.of(CREAM)), neck, 2, radius * 0.5D, 0.01D);
        }
        if (k.at(0)) {
            contentSound(k.id("species", null)).ifPresent((Id sound) -> k.sound(sound, k.anchor(), 0.4D, 1.0D));
        }
    }

    /** A shaped animal's contented sound: a horse breathes, a cat purrs, the rest use their ambient call. */
    static java.util.Optional<Id> contentSound(Id species) {
        if (species != null && "horse".equals(species.path())) {
            return java.util.Optional.of(Id.minecraft("entity.horse.breathe"));
        }
        if (species != null && "cat".equals(species.path())) {
            return java.util.Optional.of(Id.minecraft("entity.cat.purr"));
        }
        return SpeciesSounds.of(species, SpeciesSounds.Voice.AMBIENT);
    }

    /** 1 until {@code from}, easing to 0 by {@code until}. */
    static double hold(int age, int from, int until) {
        if (age < from) {
            return 1.0D;
        }
        return age >= until ? 0.0D : Shells.ease((until - age) / (double) Math.max(1, until - from));
    }

    private static double clamp(double share) {
        return Math.max(0.0D, Math.min(1.0D, share));
    }

    /** The value a held cue shows, easing over {@code ticks} to {@code target} each time the server moves it. */
    private static double eased(CueKit k, double target, int ticks) {
        synchronized (EASED) {
            double[] state = EASED.get(k.seed());
            if (state == null) {
                EASED.put(k.seed(), new double[]{target, target, target, k.age()});
                return target;
            }
            double shown = state[0] + (state[1] - state[0]) * Math.min(1.0D, (k.age() - state[3]) / ticks);
            if (target != state[1]) {
                state[0] = shown;
                state[1] = target;
                state[3] = k.age();
            }
            double share = Math.min(1.0D, (k.age() - state[3]) / ticks);
            return state[0] + (state[1] - state[0]) * Shells.ease(share);
        }
    }

    static Vec3 level(Vec3 direction) {
        Vec3 flat = CueKit.flat(direction);
        return flat.lengthSquared() < 1.0E-6D ? SOUTH : flat.normalize();
    }

    private static Quat facing(Vec3 forward) {
        Vec3 ahead = forward.lengthSquared() < 1.0E-6D ? SOUTH : forward.normalize();
        Vec3 side = Math.abs(ahead.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP.cross(ahead).normalize();
        Vec3 up = ahead.cross(side).normalize();
        return DisplayRig.basis(side, up, ahead);
    }

    /** A flat card {@code length} long from {@code start} along {@code along}, {@code width} across. */
    static WorldMeshes.Mesh card(Id texture, Vec3 start, Vec3 along, double length, double width) {
        Vec3 axis = along.lengthSquared() < 1.0E-6D ? SOUTH : along.normalize();
        Vec3 across = Math.abs(axis.y()) > 0.95D ? new Vec3(1.0D, 0.0D, 0.0D) : CueKit.side(axis);
        double half = width * 0.5D;
        return WorldMeshes.card(texture, start, new double[]{half, half}, new double[]{length, 0.0D}).axis(axis).across(across);
    }
}
