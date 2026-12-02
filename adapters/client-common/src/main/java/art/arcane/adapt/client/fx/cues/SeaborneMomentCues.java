package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne's secondary moments: hits, procs, pulses and pickups that ride beside its main effects. */
final class SeaborneMomentCues {
    private static final Rgb FOAM = new Rgb(220, 240, 250);
    private static final Rgb DEEP = new Rgb(30, 90, 140);
    private static final Rgb GOLD = new Rgb(250, 210, 110);
    private static final Rgb SOUL_INK = new Rgb(60, 70, 110);
    private static final Rgb FROST = new Rgb(200, 230, 255);
    private static final Rgb STEAM = new Rgb(235, 235, 240);
    private static final Rgb BREW = new Rgb(170, 90, 210);
    private static final Rgb COPPER = new Rgb(225, 130, 80);
    private static final Rgb STORM = new Rgb(170, 210, 255);
    private static final Rgb MAGMA = new Rgb(255, 120, 30);

    private SeaborneMomentCues() {
    }

    static void register(CueSet cues) {
        breath(cues);
        swim(cues);
        reef(cues);
        tridents(cues);
        jets(cues);
        storms(cues);
    }

    /** Diving in, surfacing and the breaths between. */
    private static void breath(CueSet cues) {
        cues.cue("surface_gasp", 1, (CueKit k) -> { });
        cues.cue("dive_seal", 1, (CueKit k) -> { });
        cues.cue("breath_column", 1, (CueKit k) -> { });
        cues.cue("turtle_dive", 1, (CueKit k) -> { });
        cues.cue("turtle_counter", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.6D);
            }
        });
    }

    /** Swimming with Dolphin's Grace and the creatures that swim with you. */
    private static void swim(CueSet cues) {
        cues.cue("grace_entry", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.dolphin.swim", 0.45D, 1.3D);
            }
        });
        cues.cue("grace_trail", 1, (CueKit k) -> { });
        cues.cue("fish_nudge", 1, (CueKit k) -> { });
        cues.cue("dolphin_rush", 1, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 along = k.vector("direction", Vec3.ZERO);
                Vec3 forward = along.lengthSquared() > 1.0E-6D ? along.normalize() : CueKit.flat(k.look());
                k.cone(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(0.0D, 0.3D, 0.0D), forward.multiply(-1.0D), 18.0D, 5, 0.08D, 0.18D);
                k.sound("minecraft:entity.dolphin.swim", 0.4D, 1.4D);
            }
        });
        cues.cue("pod_bond", 14, (CueKit k) -> {
            if (k.at(0) || k.at(4)) {
                k.ring(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.anchor(), 0.5D + k.age() * 0.08D, 10, 0.03D, 0.03D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.dolphin.play", 0.6D, 1.2D);
            }
            Vec3 owner = k.entity("target");
            if (owner != null && k.during(2, 12)) {
                Vec3 chest = owner.add(0.0D, 1.1D, 0.0D);
                double t = (k.age() - 2) / 9.0D;
                Vec3 at = k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.7D, 0.0D);
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), at, Vec3.ZERO);
                if (k.at(11)) {
                    k.point(k.brush("minecraft:heart"), chest.add(0.0D, 0.9D, 0.0D), Vec3.ZERO);
                }
            }
        });
        cues.cue("cat_gift", 14, (CueKit k) -> {
            if (k.age() < 8) {
                double t = k.age() / 7.0D;
                Vec3 at = k.at(0.0D, 0.2D + Math.sin(Math.PI * t) * 0.6D, 0.0D).add(CueKit.flat(k.look()).multiply(0.3D * t));
                k.point(k.dust(new Rgb(180, 190, 200), 0.9F), at, Vec3.ZERO);
                k.point(k.brush("minecraft:dripping_water"), at, Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.cat.purreow", 0.4D, 1.4D);
            }
            if (k.at(8)) {
                k.ring(k.brush("minecraft:splash"), k.anchor(), 0.25D, 6, 0.06D, 0.08D);
                k.sound("minecraft:entity.fishing_bobber.splash", 0.4D, 1.5D);
            }
        });
    }

    /** Coral, wards, shrines and the sea's treasure. */
    private static void reef(CueSet cues) {
        cues.cue("coral_bloom", 12, (CueKit k) -> {
            Id block = k.id("block", Id.minecraft("tube_coral_block"));
            if (k.at(0)) {
                k.cone(k.block(block), k.at(0.0D, -0.5D, 0.0D), Vec3.UP, 35.0D, 6, 0.06D, 0.14D);
                k.sound("minecraft:block.coral_block.place", 0.6D, 1.2D);
            }
            if (k.during(1, 9) && k.every(2)) {
                double t = k.age() / 8.0D;
                for (int arm = 0; arm < 3; arm++) {
                    double angle = Math.toRadians(arm * 120.0D + k.age() * 12.0D);
                    double reach = 0.15D + 0.35D * t;
                    k.point(k.brush("adapt:sprout", "minecraft:happy_villager"), k.at(Math.cos(angle) * reach, -0.5D + 0.9D * t, Math.sin(angle) * reach), Vec3.ZERO);
                }
            }
            if (k.at(10)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
            }
        });
        cues.cue("coral_set", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.block(k.id("block", Id.minecraft("tube_coral_block"))), k.anchor(), 0.5D, 6, -0.04D, 0.0D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.coral_block.break", 0.4D, 1.8D);
            }
        });
        cues.cue("ward_raise", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.conduit.activate", 0.45D, 1.4D);
            }
        });
        cues.cue("ward_burst", 8, (CueKit k) -> {
            if (k.at(0)) {
                for (int i = 0; i < 10; i++) {
                    double yaw = Math.toRadians(i * 36.0D + k.gauss(12.0D));
                    double pitch = Math.toRadians(-20.0D + (i % 3) * 25.0D + k.gauss(8.0D));
                    Vec3 normal = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
                    k.point(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor().add(normal.multiply(0.75D)),
                            normal.multiply(0.14D).add(new Vec3(0.0D, -0.02D, 0.0D)));
                }
                k.sound("minecraft:block.conduit.deactivate", 0.3D, 1.2D);
                k.sound("minecraft:block.glass.break", 0.15D, 1.8D);
            }
            if (k.during(1, 6)) {
                double drop = (k.age() - 1) * 0.18D;
                for (int i = 0; i < 8; i++) {
                    double angle = Math.toRadians(i * 45.0D + k.age() * 9.0D);
                    k.point(k.dust(FOAM, 0.7F), k.at(Math.cos(angle) * 0.6D, 0.4D - drop, Math.sin(angle) * 0.6D),
                            new Vec3(0.0D, -0.1D, 0.0D));
                }
            }
        });
        cues.cue("shrine_bounds", 16, (CueKit k) -> {
            double radius = Math.max(0.5D, k.number("radius", 4.0D));
            int points = (int) Math.min(48.0D, 12.0D + radius * 4.0D);
            if (k.age() < 10 && k.every(2)) {
                double reach = 0.4D + (radius - 0.4D) * (k.age() / 8.0D);
                k.ring(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.anchor(), reach, Math.max(6, (int) (points * reach / radius)), 0.0D, 0.02D);
            }
            if (k.at(8)) {
                k.ring(k.brush("adapt:tide_glint", "minecraft:glow").always(), k.anchor(), radius, points, 0.0D, 0.0D);
                k.sound("minecraft:block.conduit.ambient.short", 0.4D, 1.3D);
            }
        });
        cues.cue("fortune_shimmer", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.25D, 1.6D);
            }
        });
        cues.cue("fortune_catch", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor(), Vec3.UP, 20.0D, 6, 0.15D, 0.25D);
                k.sound("minecraft:entity.fishing_bobber.retrieve", 0.4D, 1.5D);
            }
            if (k.during(3, 12) && k.every(2)) {
                k.point(k.dust(GOLD, 0.7F), k.at(k.gauss(0.3D), 1.4D - (k.age() - 3) * 0.1D, k.gauss(0.3D)), new Vec3(0.0D, -0.02D, 0.0D));
            }
            if (k.at(10)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.8D);
            }
        });
        cues.cue("wreck_salvage", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.line(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.anchor(), k.at(0.0D, 1.2D, 0.0D), 6, new Vec3(0.0D, 0.05D, 0.0D));
                k.sound("minecraft:block.chest.open", 0.35D, 0.8D);
            }
            if (k.during(2, 12)) {
                k.spiral(k.brush("adapt:ore_glint", "minecraft:wax_on").tint(GOLD), k.at(0.0D, (k.age() - 2) * 0.12D, 0.0D), Vec3.UP,
                        0.35D, 0.1D, 0.25D, 2, k.age() * 45.0D, 0.02D, 0.0D);
            }
            if (k.at(10)) {
                k.sound("minecraft:item.armor.equip_chain", 0.4D, 1.4D);
            }
        });
        cues.cue("chart_unfurl", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.7D, 1.0D);
            }
        });
    }

    /** Trident returns, hits, ricochets and harpoon lines. */
    private static void tridents(CueSet cues) {
        cues.cue("trident_wake", 6, (CueKit k) -> {
            if (!k.at(0)) {
                return;
            }
            if (k.flag("vortex")) {
                k.spiral(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.anchor(), Vec3.UP, 0.3D, 0.2D, 0.75D, 3,
                        k.random().nextDouble() * 360.0D, 0.02D, -0.03D);
            } else {
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor(), Vec3.ZERO);
                k.point(k.brush("minecraft:bubble"), k.anchor().add(k.gauss(0.08D), k.gauss(0.08D), k.gauss(0.08D)), new Vec3(0.0D, 0.03D, 0.0D));
            }
            if (k.flag("chime")) {
                k.sound("minecraft:item.trident.return", 0.2D, 1.5D);
            }
        });
        cues.cue("trident_strike", 10, (CueKit k) -> {
            Vec3 along = k.vector("direction", Vec3.ZERO);
            Vec3 through = along.lengthSquared() > 1.0E-6D ? along.normalize() : CueKit.flat(k.look());
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), through, 35.0D, 7, 0.15D, 0.35D);
                k.arc(k.brush("minecraft:splash"), k.anchor(), CueKit.turn(through, 90.0D), 0.45D, 120.0D, 6, 0.08D, 0.05D);
                k.sound("minecraft:item.trident.hit", 0.5D, 1.2D);
            }
            if (k.flag("vortex") && k.age() < 6 && k.every(2)) {
                k.spiral(k.brush("minecraft:splash"), k.at(0.0D, -0.8D, 0.0D), Vec3.UP, 0.8D - k.age() * 0.1D, 1.4D, 1.0D, 5,
                        k.age() * 60.0D, 0.0D, -0.02D);
            }
        });
        cues.cue("seek_strike", 8, (CueKit k) -> {
            Vec3 to = k.vector("to", k.anchor());
            if (k.age() < 4) {
                double t = (k.age() + 1) / 4.0D;
                Vec3 head = k.anchor().add(to.subtract(k.anchor()).multiply(t));
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), head, Vec3.ZERO);
                k.point(k.brush("minecraft:bubble"), k.anchor().add(to.subtract(k.anchor()).multiply(t - 0.12D)), Vec3.ZERO);
            }
            if (k.at(4)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), to, to.subtract(k.anchor()), 50.0D, 5, 0.1D, 0.25D);
                k.sound(Id.minecraft("item.trident.hit"), to, 0.4D, 1.6D);
            }
        });
        cues.cue("harpoon_reel", 10, (CueKit k) -> {
            Vec3 owner = k.entity("source");
            Vec3 chest = owner == null ? k.anchor() : owner.add(0.0D, 1.0D, 0.0D);
            Vec3 span = chest.subtract(k.anchor());
            Vec3 pull = span.lengthSquared() > 1.0E-6D ? span.normalize() : Vec3.UP;
            if (k.at(0)) {
                k.sound("minecraft:item.trident.return", 0.5D, 0.8D);
            }
            if (k.age() < 8 && k.every(2)) {
                double t = k.age() / 8.0D;
                k.point(k.brush("adapt:thread", "minecraft:crit").tint(new Rgb(200, 200, 190)), k.anchor().add(span.multiply(t)), Vec3.ZERO);
                k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.anchor().add(span.multiply(t * 0.5D)), pull.multiply(0.25D));
            }
        });
        cues.cue("pin_snag", 10, (CueKit k) -> {
            Vec3 owner = k.entity("source");
            Vec3 toward = owner == null ? CueKit.flat(k.look()) : owner.add(0.0D, 1.0D, 0.0D).subtract(k.anchor());
            Vec3 pull = toward.lengthSquared() > 1.0E-6D ? toward.normalize() : Vec3.UP;
            if (k.at(0)) {
                k.line(k.brush("adapt:thread", "minecraft:crit").tint(new Rgb(200, 200, 190)), k.anchor(), k.anchor().add(pull.multiply(1.6D)), 6, Vec3.ZERO);
                k.ring(k.brush("adapt:impact_ring", "minecraft:crit"), k.anchor(), 0.3D, 1, 0.0D, 0.0D);
                k.sound("minecraft:entity.fishing_bobber.retrieve", 0.5D, 0.7D);
            }
            if (k.during(1, 6)) {
                k.point(k.brush("minecraft:bubble"), k.anchor().add(k.gauss(0.2D), k.gauss(0.2D), k.gauss(0.2D)), pull.multiply(-0.06D));
            }
        });
        cues.cue("ore_strike", 10, (CueKit k) -> {
            if (k.age() < 3) {
                double depth = 0.9D - k.age() * 0.3D;
                for (int tine = -1; tine <= 1; tine++) {
                    k.point(k.brush("adapt:tide_glint", "minecraft:glow"), k.at(tine * 0.18D, depth, 0.0D), Vec3.ZERO);
                }
            }
            if (k.at(3)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.at(0.0D, 0.5D, 0.0D), Vec3.UP, 60.0D, 7, 0.1D, 0.22D);
                k.cone(k.brush("adapt:ore_glint", "minecraft:wax_on"), k.at(0.0D, 0.5D, 0.0D), Vec3.UP, 45.0D, 3, 0.05D, 0.1D);
                k.sound("minecraft:block.stone.break", 0.8D, 1.1D);
            }
        });
        cues.cue("steam_burst", 18, (CueKit k) -> {
            double radius = Math.max(0.5D, k.number("radius", 2.0D));
            double strength = k.envelope(2, 10);
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.8D, 0.9D);
            }
            if (k.every(2) && k.count(5, strength) > 0) {
                double reach = 0.3D + radius * 0.5D * Math.min(1.0D, k.age() / 10.0D);
                k.ring(k.dust(STEAM, 1.6F), k.at(0.0D, -0.4D + k.age() * 0.06D, 0.0D), reach, k.count(5, strength), 0.02D, 0.04D);
            }
            if (k.at(2)) {
                k.cone(k.brush("minecraft:cloud"), k.anchor(), Vec3.UP, 40.0D, 4, 0.04D, 0.1D);
            }
        });
        cues.cue("potion_coat", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.empty", 0.4D, 1.3D);
            }
        });
    }

    /** Hydro Jet contacts and the wakes, lunges and breaches it ends in. */
    private static void jets(CueSet cues) {
        cues.cue("lance_impact", 10, (CueKit k) -> {
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.line(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor().subtract(heading.multiply(0.8D)), k.anchor().add(heading.multiply(0.9D)), 7, Vec3.ZERO);
                k.cone(k.brush("minecraft:splash"), k.anchor().add(heading.multiply(0.4D)), heading, 25.0D, 9, 0.2D, 0.45D);
                k.sound("minecraft:item.trident.hit", 0.9D, 0.7D);
            }
            if (k.during(1, 6)) {
                k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.anchor().add(heading.multiply(0.3D * k.age())), heading.multiply(0.05D));
            }
        });
        cues.cue("jet_punch_impact", 8, (CueKit k) -> {
            Vec3 heading = k.heading();
            Vec3 face = k.anchor().subtract(heading.multiply(0.35D));
            if (k.at(0)) {
                k.disc(k.brush("adapt:impact_ring", "minecraft:crit"), face, heading, 0.1D, 1, 0.0D, 0.0D);
                k.disc(k.brush("adapt:bubble_stream", "minecraft:bubble"), face, heading, 0.2D, 12, 0.22D, 0.04D);
                k.sound("minecraft:entity.player.attack.strong", 0.9D, 0.8D);
            }
            if (k.at(2)) {
                k.disc(k.brush("adapt:knuckle_spark", "minecraft:crit"), face, heading, 0.45D, 6, 0.05D, 0.0D);
            }
        });
        cues.cue("ram_impact", 10, (CueKit k) -> {
            Vec3 heading = k.heading();
            Vec3 face = k.anchor().subtract(heading.multiply(0.4D));
            if (k.at(0)) {
                k.disc(k.brush("minecraft:splash"), face, heading, 0.7D, 16, 0.18D, 0.2D);
                k.sound("minecraft:item.shield.block", 0.9D, 0.7D);
            }
            if (k.at(2) || k.at(4)) {
                k.disc(k.dust(FOAM, 1.0F), face.add(heading.multiply(k.age() * 0.15D)), heading, 0.5D + k.age() * 0.12D, 10, 0.0D, 0.0D);
            }
        });
        cues.cue("wake_share", 12, (CueKit k) -> {
            Rgb color = k.color("color", BREW);
            Vec3 owner = k.entity("source");
            if (owner != null && k.age() < 6) {
                Vec3 from = owner.add(0.0D, 1.0D, 0.0D);
                double t = (k.age() + 1) / 6.0D;
                k.point(k.dust(color, 0.9F), from.add(k.anchor().subtract(from).multiply(t)), Vec3.ZERO);
                k.point(k.brush("minecraft:bubble"), from.add(k.anchor().subtract(from).multiply(Math.max(0.0D, t - 0.15D))), Vec3.ZERO);
            }
            if (k.at(owner == null ? 0 : 6)) {
                k.ring(k.dust(color, 0.8F), k.anchor(), 0.45D, 10, 0.03D, 0.02D);
                k.sound("minecraft:block.brewing_stand.brew", 0.35D, 1.6D);
            }
        });
        cues.cue("maelstrom_surge", 10, (CueKit k) -> {
            Vec3 heading = k.vector("direction", k.look());
            Vec3 along = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : k.look();
            if (k.age() < 5) {
                k.spiral(k.brush("minecraft:splash"), k.anchor().add(along.multiply(1.2D + k.age() * 0.5D)), along, 0.5D - k.age() * 0.06D, 0.4D,
                        0.5D, 4, k.age() * 72.0D, 0.05D, -0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.trident.riptide_3", 0.5D, 1.3D);
            }
        });
        cues.cue("surface_launch", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.dust(FOAM, 1.1F), k.anchor(), 0.4D, 12, 0.1D, 0.0D);
                k.sound("minecraft:entity.dolphin.splash", 0.8D, 1.1D);
            }
            if (k.age() < 6) {
                for (int spike = 0; spike < 6; spike++) {
                    if ((spike + k.age()) % 2 != 0) {
                        continue;
                    }
                    double angle = Math.toRadians(spike * 60.0D);
                    k.point(k.brush("minecraft:splash"), k.at(Math.cos(angle) * 0.55D, k.age() * 0.15D, Math.sin(angle) * 0.55D),
                            new Vec3(Math.cos(angle) * 0.04D, 0.18D, Math.sin(angle) * 0.04D));
                }
            }
            if (k.during(3, 10) && k.every(2)) {
                k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(k.gauss(0.15D), -0.3D, k.gauss(0.15D)), new Vec3(0.0D, 0.12D, 0.0D));
            }
        });
        cues.cue("breach_landing", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("minecraft:splash"), k.at(0.0D, 0.1D, 0.0D), 0.3D, 10, 0.18D, 0.03D);
                k.sound("minecraft:entity.player.splash", 0.35D, 1.4D);
            }
            if (k.at(2) || k.at(5)) {
                k.ring(k.dust(new Rgb(210, 200, 180), 1.3F), k.at(0.0D, 0.05D, 0.0D), 0.35D + k.age() * 0.12D, 8, 0.03D, 0.01D);
            }
        });
        cues.cue("lava_haul", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.lava.pop", 0.7D, 1.2D);
            }
            if (k.age() < 8) {
                double t = k.age() / 7.0D;
                for (int drop = 0; drop < 3; drop++) {
                    double angle = Math.toRadians(drop * 120.0D + 30.0D);
                    k.point(k.brush("adapt:ember", "minecraft:flame"), k.at(Math.cos(angle) * 0.35D, 1.3D - 1.2D * t, Math.sin(angle) * 0.35D), Vec3.ZERO);
                }
            }
            if (k.at(8)) {
                k.ring(k.dust(MAGMA, 0.9F), k.at(0.0D, -0.4D, 0.0D), 0.3D, 8, 0.06D, 0.0D);
                k.cone(k.brush("minecraft:smoke"), k.at(0.0D, -0.3D, 0.0D), Vec3.UP, 25.0D, 3, 0.02D, 0.05D);
                k.sound("minecraft:block.fire.extinguish", 0.25D, 1.7D);
            }
        });
    }

    /** Lightning, frost, soul-ink and rift moments. */
    private static void storms(CueSet cues) {
        cues.cue("thunder_dash_strike", 10, (CueKit k) -> {
            if (k.age() < 3) {
                Vec3 last = k.at(0.0D, 6.0D, 0.0D);
                for (int index = 1; index <= 6; index++) {
                    double drop = 6.0D - index;
                    Vec3 next = k.at(index < 6 ? k.gauss(0.3D) : 0.0D, drop, index < 6 ? k.gauss(0.3D) : 0.0D);
                    k.line(k.brush("adapt:shock_arc", "minecraft:electric_spark"), last, next, 3, Vec3.ZERO);
                    last = next;
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:item.trident.thunder", 0.4D, 1.5D);
            }
            if (k.at(2)) {
                k.sphere(k.dust(STORM, 1.0F), k.anchor(), 0.5D, 12, 0.12D, false);
                k.ring(k.brush("minecraft:splash"), k.at(0.0D, -0.9D, 0.0D), 0.4D, 10, 0.15D, 0.05D);
            }
        });
        cues.cue("storm_chain", 8, (CueKit k) -> {
            Vec3 to = k.vector("to", k.at(0.0D, 0.0D, 1.0D));
            if (k.age() < 3) {
                Vec3 span = to.subtract(k.anchor());
                Vec3 side = CueKit.side(span);
                Vec3 last = k.anchor();
                for (int index = 1; index <= 5; index++) {
                    Vec3 next = k.anchor().add(span.multiply(index / 5.0D)).add(side.multiply(index < 5 ? k.gauss(0.25D) : 0.0D))
                            .add(0.0D, index < 5 ? k.gauss(0.2D) : 0.0D, 0.0D);
                    k.line(k.brush("adapt:shock_arc", "minecraft:electric_spark"), last, next, 3, Vec3.ZERO);
                    last = next;
                }
            }
            if (k.at(2)) {
                k.sphere(k.dust(COPPER, 0.8F), to, 0.4D, 8, 0.06D, false);
                k.sound(Id.minecraft("block.copper_bulb.turn_on"), to, 0.5D, 1.3D);
            }
        });
        cues.cue("sunder_shred", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.block(Id.minecraft("iron_block")), k.anchor(), Vec3.UP, 80.0D, 6, 0.08D, 0.16D);
                k.arc(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), k.look(), 0.4D, 160.0D, 5, 0.12D, 0.0D);
                k.sound("minecraft:item.shield.break", 0.35D, 1.5D);
            }
            if (k.during(2, 7) && k.every(2)) {
                k.point(k.brush("minecraft:bubble"), k.anchor().add(k.gauss(0.2D), 0.0D, k.gauss(0.2D)), new Vec3(0.0D, 0.05D, 0.0D));
            }
        });
        cues.cue("frost_lock", 12, (CueKit k) -> {
            if (k.age() < 6) {
                k.ring(k.brush("minecraft:snowflake"), k.anchor(), 0.9D - k.age() * 0.1D, 10, -0.02D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.powder_snow.place", 0.5D, 0.8D);
            }
            if (k.at(6)) {
                k.sphere(k.dust(FROST, 0.9F), k.anchor(), 0.55D, 14, 0.0D, false);
                k.sound("minecraft:block.glass.place", 0.5D, 0.7D);
            }
        });
        cues.cue("frailty_curse", 16, (CueKit k) -> {
            double strength = k.envelope(2, 8);
            if (k.age() < 12 && k.every(2) && k.count(8, strength) > 0) {
                double reach = 0.5D + k.age() * 0.2D;
                k.ring(k.brush("adapt:soul_wisp", "minecraft:soul"), k.at(0.0D, -0.8D, 0.0D), reach, k.count(8, strength), 0.0D, -0.01D);
                k.point(k.dust(SOUL_INK, 1.4F), k.at(k.gauss(reach * 0.6D), -0.6D, k.gauss(reach * 0.6D)), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.7D, 0.8D);
            }
        });
        cues.cue("rift_exit", 10, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.age() < 7) {
                double open = 0.6D * (1.0D - k.age() / 7.0D);
                k.disc(k.brush("adapt:tear_edge", "minecraft:reverse_portal"), k.anchor(), facing, Math.max(0.05D, open), 10, -0.02D, 0.0D);
            }
            if (k.at(0)) {
                k.cone(k.brush("adapt:pocket_rift", "minecraft:reverse_portal"), k.anchor(), facing, 40.0D, 5, 0.05D, 0.12D);
                k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.4D);
            }
            if (k.at(7)) {
                k.point(k.dust(DEEP, 1.0F), k.anchor(), Vec3.ZERO);
            }
        });
    }
}
