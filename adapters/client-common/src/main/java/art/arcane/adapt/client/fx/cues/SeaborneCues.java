package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne's coded cues. */
public final class SeaborneCues {
    private static final Rgb TIDE = new Rgb(70, 180, 230);
    private static final Rgb FOAM = new Rgb(220, 240, 250);
    private static final Rgb INK = new Rgb(25, 25, 40);
    private static final Rgb BLOOD = new Rgb(160, 20, 30);
    private static final Rgb MUD = new Rgb(90, 70, 50);
    private static final Rgb ARCHITECT = new Rgb(200, 170, 120);
    private static final Rgb ENDER = new Rgb(40, 160, 130);

    private SeaborneCues() {
    }

    public static void register(CueSet cues) {
        lava(cues);
        motion(cues);
        tridents(cues);
        fishing(cues);
        shells(cues);
        SeaborneMomentCues.register(cues);
    }

    /** Fishing in lava: a bobber riding the surface and a catch arcing out of it. */
    private static void lava(CueSet cues) {
        cues.cue("lava_bobber", 600, (CueKit k) -> {
            if (k.every(10)) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), k.at(k.gauss(0.08D), 0.1D, k.gauss(0.08D)), new Vec3(0.0D, 0.03D, 0.0D));
            }
            if (k.age() > 40 && k.random().nextInt(70) == 0) {
                k.cone(k.brush("adapt:ember", "minecraft:lava"), k.anchor(), Vec3.UP, 30.0D, 4, 0.08D, 0.18D);
                k.sound("minecraft:block.lava.pop", 0.5D, 1.3D);
            }
        });
        cues.cue("lava_catch", 12, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.0D, 0.0D);
            double t = k.progress();
            Vec3 at = k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 1.2D, 0.0D);
            k.point(k.brush("adapt:ember", "minecraft:flame"), at, new Vec3(0.0D, 0.02D, 0.0D));
            k.point(k.brush("minecraft:flame"), at, Vec3.ZERO);
            if (k.at(0)) {
                k.cone(k.brush("adapt:ember", "minecraft:lava"), k.anchor(), Vec3.UP, 35.0D, 8, 0.1D, 0.25D);
                k.sound("minecraft:block.lava.pop", 0.8D, 1.1D);
            }
        });
        cues.cue("lava_jet", 10, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            k.cone(k.brush("adapt:ember", "minecraft:lava"), k.at(0.0D, 0.4D, 0.0D), back, 15.0D, 3, 0.15D, 0.3D);
            if (k.at(0)) {
                k.sound("minecraft:block.lava.extinguish", 0.6D, 1.4D);
            }
        });
        cues.cue("quench", 1, (CueKit k) -> {
            double radius = FieldLookCues.radius(k);
            if (k.every(2)) {
                for (int puff = 0; puff < k.count(FieldLookCues.across(k, 1.0D, 1, 5)); puff++) {
                    k.point(k.dust(new Rgb(230, 230, 235), 1.2F), k.anchor().add(k.gauss(radius * 0.4D), k.gauss(radius * 0.3D),
                            k.gauss(radius * 0.4D)), new Vec3(0.0D, 0.06D, 0.0D));
                }
            }
            if (k.every(10)) {
                k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
            }
        });
    }

    /** Swimming kernels: kicks, dashes, breaches and jets. */
    private static void motion(CueSet cues) {
        cues.cue("swim", 10, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            k.cone(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(0.0D, 0.4D, 0.0D), back, 20.0D, 2, 0.05D, 0.12D);
        });
        cues.cue("dolphin_kick", 10, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            if (k.at(0)) {
                k.disc(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(0.0D, 0.4D, 0.0D), back, 0.4D, 10, 0.12D, 0.1D);
                k.sound("minecraft:entity.dolphin.swim", 0.6D, 1.2D);
            }
            if (k.during(1, 5) && k.every(2)) {
                k.point(k.brush("minecraft:bubble"), k.at(k.gauss(0.2D), 0.4D, k.gauss(0.2D)), back.multiply(0.2D));
            }
        });
        cues.cue("tide_dash", 10, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            if (k.during(0, 5)) {
                k.line(k.brush("adapt:tide_glint", "minecraft:glow"), k.at(0.0D, 0.6D, 0.0D), k.at(0.0D, 0.6D, 0.0D).add(back.multiply(1.5D)), 3, Vec3.ZERO);
            }
            if (k.at(0)) {
                k.disc(k.brush("minecraft:splash"), k.at(0.0D, 0.6D, 0.0D), back, 0.5D, 10, 0.15D, 0.05D);
                k.sound("minecraft:entity.player.swim", 0.7D, 1.4D);
            }
        });
        cues.cue("breach", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("minecraft:splash"), k.anchor(), 0.5D, 12, 0.2D, 0.3D);
                k.cone(k.brush("minecraft:bubble"), k.anchor(), Vec3.UP, 20.0D, 6, 0.2D, 0.5D);
                k.sound("minecraft:entity.player.splash.high_speed", 0.8D, 1.0D);
            }
            if (k.at(3) || k.at(6)) {
                k.ring(k.dust(FOAM, 1.0F), k.anchor(), 0.5D + k.age() * 0.25D, 10, 0.0D, 0.0D);
            }
        });
        cues.cue("jet", 10, (CueKit k) -> {
            if (k.every(2)) {
                k.cone(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(0.0D, 0.4D, 0.0D), k.motion().multiply(-1.0D), 12.0D, 3, 0.25D, 0.45D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.whirlpool_inside", 0.6D, 1.4D);
            }
            if (k.at(0) || k.at(4)) {
                Vec3 heading = k.heading();
                k.disc(k.dust(FOAM, 0.9F), CueMotifs.ahead(k, 1.7D, 0.9D), heading, 0.35D, 10, 0.05D, -0.15D);
            }
        });
        cues.cue("jet_wake", 1, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(k.gauss(0.15D), 0.3D, k.gauss(0.15D)), back.multiply(0.3D));
            if (k.every(3)) {
                k.point(k.dust(FOAM, 0.8F), k.at(0.0D, 0.3D, 0.0D), Vec3.ZERO);
            }
        });
        cues.cue("jet_decoy", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.upwards_ambient", 0.4D, 1.2D);
            }
        });
        cues.cue("current_wind", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:tide_glint", "minecraft:glow"), k.at(0.0D, 0.1D, 0.0D), 0.5D, 10, 0.08D, 0.02D);
                k.sound("minecraft:item.trident.riptide_1", 0.4D, 1.6D);
            }
        });
        cues.cue("breath_bank", 1, (CueKit k) -> { });
        cues.cue("ink_veil", 1, (CueKit k) -> {
            if (k.every(2)) {
                k.scatter(k.brush("adapt:ink", "minecraft:squid_ink"), k.at(0.0D, 1.0D, 0.0D), 3, 0.8D, 0.01D);
                k.point(k.dust(INK, 1.2F), k.at(k.gauss(0.8D), 1.0D + k.gauss(0.5D), k.gauss(0.8D)), Vec3.ZERO);
            }
        });
        cues.cue("kelp_garden", 20, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            if (k.at(0)) {
                k.ring(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor(), radius, (int) Math.min(40, 10 + radius * 4), 0.0D, 0.05D);
                k.sound("minecraft:block.wet_grass.place", 0.6D, 1.0D);
            }
            if (k.flag("grow") && k.age() < 14 && k.every(2)) {
                k.point(k.brush("adapt:sprout", "minecraft:happy_villager"), k.at(k.gauss(radius * 0.5D), k.age() * 0.1D, k.gauss(radius * 0.5D)), Vec3.ZERO);
            }
            if (k.flag("harvest") && k.at(4)) {
                k.cone(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.anchor(), Vec3.UP, 30.0D, 10, 0.1D, 0.25D);
            }
        });
        cues.cue("salvage", 14, (CueKit k) -> {
            if (k.at(0) || k.at(3) || k.at(6)) {
                k.ring(k.brush("adapt:tide_glint", "minecraft:glow"), k.at(0.0D, 0.3D, 0.0D), 0.8D - k.age() * 0.08D, 8, 0.0D, 0.05D);
            }
            if (k.at(8)) {
                k.cone(k.brush("adapt:ore_glint", "minecraft:wax_on"), k.at(0.0D, 0.5D, 0.0D), Vec3.UP, 30.0D, 5, 0.06D, 0.12D);
                k.sound("minecraft:item.armor.equip_chain", 0.6D, 1.3D);
            }
        });
    }

    /** Tridents: their trails, returns, harpoons and storms. */
    private static void tridents(CueSet cues) {
        cues.cue("recall", 120, (CueKit k) -> {
            if (k.every(3)) {
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor(), k.motion().multiply(-0.5D));
            }
        });
        cues.cue("tipped_trident", 100, (CueKit k) -> {
            if (k.every(2)) {
                k.point(k.dust(k.color("color", new Rgb(150, 80, 200)), 0.9F), k.anchor(), k.motion().multiply(-0.4D));
            }
        });
        cues.cue("seek_line", 60, (CueKit k) -> {
            Vec3 target = k.entity("target");
            if (target == null || !k.every(5)) {
                return;
            }
            k.line(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor(), target.add(0.0D, 1.0D, 0.0D), 6, Vec3.ZERO);
        });
        cues.cue("harpoon", 1, (CueKit k) -> {
            Vec3 from = k.entity("from");
            Vec3 to = k.entity("to");
            if (from == null || to == null) {
                return;
            }
            Vec3 a = from.add(0.0D, 1.2D, 0.0D);
            Vec3 b = to.add(0.0D, 0.8D, 0.0D);
            double sag = Math.min(1.0D, a.subtract(b).lengthSquared() / 100.0D) * 0.5D;
            for (int index = 0; index <= 10; index++) {
                double t = index / 10.0D;
                k.point(k.brush("adapt:thread", "minecraft:crit").tint(new Rgb(200, 200, 190)), a.add(b.subtract(a).multiply(t)).add(0.0D, -Math.sin(Math.PI * t) * sag, 0.0D), Vec3.ZERO);
            }
        });
        cues.cue("storm", 8, (CueKit k) -> {
            Vec3 from = k.entity("from");
            Vec3 to = k.entity("to");
            Vec3 a = from == null ? k.anchor() : from.add(0.0D, 1.0D, 0.0D);
            Vec3 b = to == null ? k.at(0.0D, 1.0D, 0.0D) : to.add(0.0D, 1.0D, 0.0D);
            if (to != null && k.age() < 3) {
                Vec3 feet = to.add(0.0D, 0.1D, 0.0D);
                k.line(k.brush("adapt:shock_arc", "minecraft:electric_spark"), feet.add(k.gauss(0.15D), 2.6D, k.gauss(0.15D)), b, 6, Vec3.ZERO);
                k.ring(k.brush("adapt:shock_arc", "minecraft:electric_spark"), feet, 0.4D + 0.2D * k.age(), 8, 0.04D, 0.0D);
            }
            if (k.age() < 4) {
                Vec3 span = b.subtract(a);
                Vec3 side = CueKit.side(span);
                Vec3 last = a;
                for (int index = 1; index <= 6; index++) {
                    Vec3 next = a.add(span.multiply(index / 6.0D)).add(side.multiply(index < 6 ? k.gauss(0.25D) : 0.0D)).add(0.0D, index < 6 ? k.gauss(0.2D) : 0.0D, 0.0D);
                    k.line(k.brush("adapt:shock_arc", "minecraft:electric_spark"), last, next, 3, Vec3.ZERO);
                    last = next;
                }
            }
            if (k.at(0)) {
                k.sound(k.flag("thunder") ? "minecraft:entity.lightning_bolt.thunder" : "minecraft:entity.lightning_bolt.impact", 0.5D, 1.4D);
            }
        });
        cues.cue("echo_trident", 14, (CueKit k) -> {
            Vec3 from = k.vector("from", k.at(0.0D, 1.0D, 3.0D));
            if (k.age() < 8) {
                double t = k.age() / 7.0D;
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), from.add(k.anchor().subtract(from).multiply(t)), Vec3.ZERO);
            }
            if (k.at(8)) {
                k.sphere(k.brush("minecraft:bubble"), k.anchor(), 0.4D, 12, 0.1D, false);
                k.sound("minecraft:item.trident.hit", 0.6D, 1.4D);
            }
        });
        cues.cue("frozen_bolt", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("minecraft:snowflake"), k.at(0.0D, 0.2D, 0.0D), 0.5D, 8, 0.0D, 0.01D);
                k.sound("minecraft:block.glass.place", 0.5D, 0.7D);
            }
        });
        cues.cue("riptide_cut", 6, (CueKit k) -> {
            Vec3 heading = k.vector("heading", k.look());
            if (k.age() < 4) {
                k.arc(k.brush("minecraft:splash"), k.anchor(), CueKit.turn(heading, -40.0D + k.age() * 26.0D), 1.4D, 40.0D, 8, 0.1D, 0.04D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.trident.riptide_1", 0.6D, 1.3D);
            }
        });
        cues.cue("pearl_ride", 12, (CueKit k) -> {
            Vec3 from = k.vector("from", k.at(0.0D, 0.0D, -3.0D));
            if (k.age() < 6) {
                k.disc(k.brush("adapt:pocket_rift", "minecraft:portal"), k.anchor(), k.anchor().subtract(from), 0.3D + k.age() * 0.1D, 12, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.cone(k.brush("minecraft:splash"), k.anchor(), Vec3.UP, 40.0D, 8, 0.1D, 0.25D);
                k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.2D);
            }
        });
        cues.cue("rift_hook", 10, (CueKit k) -> {
            if (k.every(2)) {
                double open = Math.sin(Math.PI * k.progress());
                k.disc(k.brush("adapt:tear_edge", "minecraft:portal"), k.anchor(), k.look(), 0.2D + 0.4D * open, 8, 0.0D, 0.0D);
                k.disc(k.brush("adapt:tear_edge", "minecraft:portal"), k.vector("exit", k.anchor()), k.look(), 0.2D + 0.4D * open, 8, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.5D);
            }
        });
        cues.cue("prow_guard", 8, (CueKit k) -> {
            Vec3 to = k.at(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
            if (k.at(0)) {
                k.disc(k.brush("minecraft:bubble"), k.anchor(), k.look(), 0.5D, 14, 0.08D, 0.0D);
                k.sound("minecraft:item.shield.block", 0.5D, 1.3D);
            }
            if (k.flag("beam") && k.age() < 4) {
                k.line(k.brush("minecraft:bubble_pop"), k.anchor(), to, 8, Vec3.ZERO);
            }
        });
        cues.cue("tide_shrine", 1, (CueKit k) -> {
            double radius = FieldLookCues.radius(k);
            k.mesh(0, Shells.dome(Shells.texture("ripple"), k.anchor(), radius).scroll(k.age() * 0.002D, -k.age() * 0.003D)
                    .tint(0x6FD3EE).alpha(0.75D * FieldLookCues.rise(k)));
            if (k.every(6)) {
                double spread = radius * 0.4D;
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), k.at(k.gauss(spread), 0.5D + k.random().nextDouble() * spread * 2.0D,
                        k.gauss(spread)), new Vec3(0.0D, 0.02D, 0.0D));
            }
        });
        cues.cue("blood_return", 14, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.1D, 0.0D);
            if (k.age() <= 10 && k.every(2)) {
                double t = k.age() / 10.0D;
                k.line(k.dust(BLOOD, 0.5F), k.anchor(), k.anchor().add(chest.subtract(k.anchor()).multiply(t)), 5, Vec3.ZERO);
            }
            if (k.at(11)) {
                k.point(k.brush("minecraft:heart"), chest.add(0.0D, 0.6D, 0.0D), new Vec3(0.0D, 0.03D, 0.0D));
            }
        });
        cues.cue("trident_wrench", 12, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.1D, 0.0D);
            double t = k.progress();
            Vec3 at = k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.6D, 0.0D);
            k.point(k.brush("adapt:tide_glint", "minecraft:glow"), at, Vec3.ZERO);
            k.point(k.brush("minecraft:bubble"), at, Vec3.ZERO);
            if (k.at(0)) {
                k.cone(k.brush("minecraft:splash"), k.anchor(), Vec3.UP, 50.0D, 6, 0.1D, 0.2D);
                k.sound("minecraft:item.trident.return", 0.6D, 1.1D);
            }
        });
        cues.cue("ink_trail", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.dust(INK, 0.7F), k.anchor(), 5, 0.15D, 0.0D);
            }
        });
        cues.cue("storm_bite", 8, (CueKit k) -> {
            Vec3 pet = k.entity("source");
            Vec3 mouth = pet == null ? k.at(0.0D, 0.5D, 1.0D) : pet.add(0.0D, 0.6D, 0.0D);
            if (k.age() < 3) {
                Vec3 span = k.anchor().subtract(mouth);
                Vec3 side = CueKit.side(span);
                Vec3 last = mouth;
                for (int index = 1; index <= 4; index++) {
                    Vec3 next = mouth.add(span.multiply(index / 4.0D)).add(side.multiply(index < 4 ? k.gauss(0.2D) : 0.0D));
                    k.line(k.brush("adapt:shock_arc", "minecraft:electric_spark"), last, next, 3, Vec3.ZERO);
                    last = next;
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.lightning_bolt.impact", 0.3D, 1.8D);
            }
        });
        cues.cue("thunder_fist", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("adapt:shock_arc", "minecraft:electric_spark"), k.anchor(), 0.35D, 8, 0.2D, false);
                k.sound("minecraft:entity.lightning_bolt.impact", 0.4D, 1.6D);
            }
        });
        cues.cue("tide_mend", 12, (CueKit k) -> {
            Vec3 from = k.entity("source");
            Vec3 start = from == null ? k.at(0.0D, 1.0D, 0.0D) : from.add(0.0D, 1.0D, 0.0D);
            double t = Math.min(1.0D, k.age() / 8.0D);
            k.point(k.brush("adapt:tide_glint", "minecraft:glow"), start.add(k.anchor().subtract(start).multiply(t)), Vec3.ZERO);
            if (k.at(8)) {
                k.sphere(k.dust(TIDE, 0.7F), k.anchor(), 0.25D, 8, 0.04D, false);
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
            }
        });
    }

    /** Fishing catches and the water around them. */
    private static void fishing(CueSet cues) {
        cues.cue("catch_fly", 14, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            int kind = k.integer("kind", 0);
            Vec3 chest = to.add(0.0D, 1.0D, 0.0D);
            double t = k.progress();
            Vec3 at = k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 1.0D, 0.0D);
            switch (kind) {
                case 1 -> {
                    k.point(k.dust(t < 0.5D ? new Rgb(120, 110, 100) : new Rgb(230, 230, 235), 1.1F), at, Vec3.ZERO);
                    if (k.at(6)) {
                        k.scatter(k.brush("adapt:forge_spark", "minecraft:electric_spark"), at, 4, 0.1D, 0.04D);
                    }
                }
                case 2 -> {
                    k.point(k.brush("adapt:glyph", "minecraft:enchant"), k.anchor().add(chest.subtract(k.anchor()).multiply(1.0D - t)), Vec3.ZERO);
                }
                case 3 -> {
                    if (t > 0.6D) {
                        double close = (t - 0.6D) / 0.4D;
                        k.disc(k.dust(ENDER, 0.8F), at, chest.subtract(k.anchor()), 0.4D * (1.0D - close), 8, 0.0D, 0.0D);
                    } else {
                        k.point(k.brush("adapt:tide_glint", "minecraft:glow"), at, Vec3.ZERO);
                    }
                }
                case 4 -> {
                    Vec3 side = CueKit.side(chest.subtract(k.anchor()));
                    double split = t < 0.4D ? 0.0D : (t - 0.4D) * 0.5D;
                    k.point(k.dust(new Rgb(200, 120, 100), 0.9F), at.add(side.multiply(split)), Vec3.ZERO);
                    k.point(k.dust(new Rgb(230, 210, 180), 0.9F), at.add(side.multiply(-split)), Vec3.ZERO);
                }
                case 5 -> {
                    k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), at.add(0.0D, -0.3D, 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
                }
                default -> {
                    k.point(k.brush("adapt:tide_glint", "minecraft:glow"), at, Vec3.ZERO);
                    k.point(k.brush("minecraft:dripping_water"), at, Vec3.ZERO);
                }
            }
            if (k.at(0)) {
                k.cone(k.brush("minecraft:splash"), k.anchor(), Vec3.UP, 40.0D, 6, 0.1D, 0.2D);
            }
        });
        cues.cue("mud_cloud", 16, (CueKit k) -> {
            double strength = k.envelope(3, 8);
            if (k.every(2) && k.count(3, strength) > 0) {
                k.point(k.dust(MUD, 1.2F), k.at(k.gauss(0.5D), -1.0D + k.age() * 0.03D, k.gauss(0.5D)), new Vec3(0.0D, 0.03D, 0.0D));
                k.point(k.brush("adapt:mud", "minecraft:mycelium"), k.at(k.gauss(0.4D), -0.8D, k.gauss(0.4D)), new Vec3(0.0D, 0.04D, 0.0D));
            }
        });
        cues.cue("chum_sink", 16, (CueKit k) -> {
            if (k.every(2)) {
                k.point(k.dust(new Rgb(140, 90, 60), 0.9F), k.at(0.0D, -k.age() * 0.06D, 0.0D), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.fishing_bobber.splash", 0.4D, 0.9D);
            }
        });
        cues.cue("pond_ripple", 10, (CueKit k) -> {
            if (k.at(0) || k.at(4) || k.at(8)) {
                k.ring(k.dust(ARCHITECT, 0.8F), k.anchor(), 0.3D + k.age() * 0.12D, 10, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.fishing_bobber.splash", 0.5D, 1.2D);
            }
        });
        cues.cue("coral_grow", 1, (CueKit k) -> { });
        cues.cue("crack_bubbles", 1, (CueKit k) -> { });
        cues.cue("air_rise", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.bubble_pop", 0.6D, 1.2D);
            }
        });
        cues.cue("brine_drops", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.8D);
            }
        });
        cues.cue("relic_glow", 14, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                if (k.at(0)) {
                    k.cone(k.brush("adapt:ore_glint", "minecraft:wax_on"), k.anchor(), Vec3.UP, 30.0D, 6, 0.04D, 0.1D);
                }
                return;
            }
            Vec3 chest = to.add(0.0D, 1.0D, 0.0D);
            double t = k.progress();
            Vec3 at = k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.8D, 0.0D);
            k.point(k.brush("adapt:ore_glint", "minecraft:wax_on").tint(new Rgb(250, 220, 120)), at, Vec3.ZERO);
            k.point(k.dust(new Rgb(250, 230, 150), 1.0F), at, Vec3.ZERO);
        });
        cues.cue("study_glyph", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:glyph", "minecraft:enchant"), k.anchor(), 0.5D, 6, 0.0D, 0.0D);
            }
        });
        cues.cue("wet_splash", 1, (CueKit k) -> { });
        cues.cue("rain_feed", 1, (CueKit k) -> { });
    }

    /** Water shells, sheens and the moments that thicken them. */
    private static void shells(CueSet cues) {
        cues.cue("shell_thicken", 10, (CueKit k) -> {
            Vec3 from = k.entity("source");
            if (from != null && k.age() < 8) {
                double t = k.age() / 7.0D;
                Vec3 start = from.add(0.0D, 1.0D, 0.0D);
                k.point(k.brush("minecraft:bubble"), start.add(k.at(0.0D, 1.0D, 0.0D).subtract(start).multiply(t)), Vec3.ZERO);
            }
            if (k.at(from == null ? 0 : 8)) {
                k.sound("minecraft:block.bubble_column.upwards_inside", 0.4D, 1.3D);
            }
        });
        cues.cue("tide_spiral", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.conduit.ambient.short", 0.4D, 1.2D);
            }
            if (k.every(2)) {
                double height = k.age() * 0.07D;
                k.spiral(k.brush("minecraft:splash"), k.anchor(), Vec3.UP, 0.7D, height, 1.0D, 3, k.age() * 30.0D, 0.0D, -0.01D);
            }
        });
        cues.cue("brine_sheen", 1, (CueKit k) -> { });
        cues.cue("lucky_bite", 1, (CueKit k) -> { });
        cues.cue("arrow_return", 12, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.1D, 0.0D);
            double t = k.progress();
            Vec3 at = k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.5D, 0.0D);
            k.point(k.brush("adapt:fletch", "minecraft:crit"), at, Vec3.ZERO);
            k.point(k.brush("minecraft:dripping_water"), at, Vec3.ZERO);
        });
        cues.cue("reef_shards", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.block(Id.minecraft("prismarine")), k.anchor(), Vec3.UP, 70.0D, 8, 0.08D, 0.2D);
                k.cone(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor(), Vec3.UP, 60.0D, 4, 0.06D, 0.14D);
            }
        });
    }
}
