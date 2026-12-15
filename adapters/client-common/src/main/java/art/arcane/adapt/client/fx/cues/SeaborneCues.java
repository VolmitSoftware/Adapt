package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne's coded cues. */
public final class SeaborneCues {
    private static final int SEEK_TIDE = 0x5CBEE6;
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
            Vec3 axis = k.vector("direction", back.lengthSquared() > 1.0E-6D ? k.motion() : k.look()).multiply(-1);
            SeaFoam.FLUKE.draw(k, 0, k.at(0, .4, 0), axis, k.progress(), 0xCFEFFF);
            if (k.at(0)) {
                k.sound("minecraft:entity.dolphin.swim", 0.6D, 1.2D);
            }
            if (k.during(1, 5) && k.every(2)) {
                k.point(k.brush("minecraft:bubble"), k.at(k.gauss(0.2D), 0.4D, k.gauss(0.2D)), back.multiply(0.2D));
            }
        });
        cues.cue("tide_dash", 10, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            Vec3 axis = k.vector("direction", back.lengthSquared() > 1.0E-6D ? k.motion() : k.look()).multiply(-1);
            Vec3 chest = k.at(0.0D, 0.6D, 0.0D);
            SeaFoam.DASH.draw(k, 0, chest, axis, k.progress(), 0x9FE8FF);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.swim", 0.7D, 1.4D);
            }
        });
        cues.cue("breach", 12, (CueKit k) -> {
            double life = (k.age() + 1.0D) / k.lifetime();
            ElementLooks.splash(k, 0, k.anchor(), 0.45D + 0.4D * life, 1.3D * Math.sin(Math.PI * Math.min(1.0D, life * 1.3D)),
                    Shells.ease((k.lifetime() - k.age()) / 6.0D));
            if (k.at(0)) {
                k.cone(k.brush("minecraft:bubble"), k.anchor(), Vec3.UP, 20.0D, 6, 0.2D, 0.5D);
                k.sound("minecraft:entity.player.splash.high_speed", 0.8D, 1.0D);
            }
        });
        cues.cue("jet", 10, (CueKit k) -> {
            if (k.every(2)) {
                k.cone(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(0.0D, 0.4D, 0.0D), k.vector("direction", k.heading()).multiply(-1), 12.0D, 1, 0.15D, 0.28D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.whirlpool_inside", 0.6D, 1.4D);
            }
            Vec3 heading = k.vector("direction", k.heading());
            SeaFoam.JET.draw(k, 0, k.at(0, .4, 0), heading.multiply(-1), k.progress(), 0xE4F4FF);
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
        cues.cue("current_wind", 10, (CueKit k) -> {
            SeaFoam.WIND.draw(k, 0, k.at(0, .1, 0), k.heading(), k.progress(), 0x8FD8F0);
            if (k.at(0)) {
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
            Looks.wave(k, 0, k.anchor(), 0.4D, radius, 0, 10, 9, 0x6FBF6A);
            if (k.at(0)) {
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
            Looks.gather(k, 0, k.at(0.0D, -0.2D, 0.0D), 0.8D, 1.1D, 0x5CBEE6);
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
            if (target == null) {
                return;
            }
            Looks.tether(k, 0, k.anchor(), target.add(0.0D, 1.0D, 0.0D), 0.04D, 0.8D * Looks.strength(k, 4.0D, 10.0D), SEEK_TIDE);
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
            double strike = ElementLooks.strike(k, 2);
            if (a.distanceSquared(b) > 0.6D) {
                ElementLooks.bolt(k, 0, a, b, 0.045D, strike, ElementLooks.STORM);
            }
            Vec3 feet = to == null ? k.at(0.0D, 0.0D, 0.0D) : to;
            ElementLooks.bolt(k, ElementLooks.BOLT_SLOTS, feet.add(0.0D, 3.2D, 0.0D), b, 0.05D, strike, ElementLooks.STORM);
            ElementLooks.scorch(k, 2 * ElementLooks.BOLT_SLOTS, feet, 0.35D + 0.5D * Shells.ease((k.age() + 1.0D) / 4.0D), 0.35D, strike * 0.8D);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), b, 4, 0.25D, 0.05D);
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
            if (k.age() >= 8) {
                double after = (k.age() - 7.0D) / 6.0D;
                ElementLooks.splash(k, 0, k.at(0.0D, -0.3D, 0.0D), 0.3D + 0.3D * after, 0.6D * Math.sin(Math.PI * Math.min(1.0D, after * 1.2D)),
                        Shells.ease((k.lifetime() - k.age()) / 4.0D));
            }
            if (k.at(8)) {
                k.sound("minecraft:item.trident.hit", 0.6D, 1.4D);
            }
        });
        cues.cue("frozen_bolt", 16, (CueKit k) -> {
            double rise = ElementLooks.stand(k, 3.0D, 6.0D);
            ElementLooks.spikes(k, 0, k.at(0.0D, -0.6D, 0.0D), ElementLooks.ICE_TEXTURE, 0.75D, 1.1D * rise, 0.45D, 0.9D,
                    Math.min(1.0D, rise * 2.0D), 0xFFFFFF);
            if (k.at(0)) {
                k.sound("minecraft:block.glass.place", 0.5D, 0.7D);
            }
        });
        cues.cue("riptide_cut", 6, (CueKit k) -> {
            Vec3 heading = k.vector("heading", k.look());
            double swing = Shells.ease((k.age() + 1.0D) / 4.0D);
            ElementLooks.slash(k, 0, k.anchor(), Vec3.UP, CueKit.flat(heading), 1.4D, 0.5D, Math.toRadians(-50.0D + 100.0D * swing),
                    Looks.strength(k, 1.0D, 3.0D), 0xCFEFFF);
            if (k.at(0)) {
                k.sound("minecraft:item.trident.riptide_1", 0.6D, 1.3D);
            }
        });
        cues.cue("pearl_ride", 12, (CueKit k) -> {
            Vec3 from = k.vector("from", k.at(0.0D, 0.0D, -3.0D));
            SeaFoam.PEARL.draw(k, 0, k.anchor(), k.anchor().subtract(from), k.progress(), 0x2FC9A8);
            if (k.at(0)) {
                k.cone(k.brush("minecraft:splash"), k.anchor(), Vec3.UP, 40.0D, 3, 0.1D, 0.18D);
                k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.2D);
            }
        });
        cues.cue("rift_hook", 10, (CueKit k) -> {
            SeaFoam.HOOK.draw(k, 0, k.anchor(), k.heading(), k.progress(), 0xA060D8);
            SeaFoam.HOOK.draw(k, 1, k.vector("exit", k.anchor()), k.heading().multiply(-1), 1 - k.progress(), 0x79DFCA);
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.5D);
            }
        });
        cues.cue("prow_guard", 8, (CueKit k) -> {
            Vec3 to = k.at(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
            SeaFoam.PROW.draw(k, 2, k.anchor(), k.heading(), k.progress(), 0xCDEEFF);
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.5D, 1.3D);
            }
            if (k.flag("beam")) {
                Looks.tether(k, 0, k.anchor(), to, 0.06D, Looks.strength(k, 1.0D, 5.0D), 0xCDEEFF);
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
            double reach = Shells.ease((k.age() + 1.0D) / 10.0D);
            Looks.tether(k, 0, k.anchor(), k.anchor().add(chest.subtract(k.anchor()).multiply(reach)), 0.05D,
                    Looks.strength(k, 1.0D, 4.0D), BLOOD.packed());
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
            if (k.anchor().distanceSquared(mouth) > 0.2D) {
                ElementLooks.bolt(k, 0, mouth, k.anchor(), 0.035D, ElementLooks.strike(k, 2), ElementLooks.STORM);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.lightning_bolt.impact", 0.3D, 1.8D);
            }
        });
        cues.cue("thunder_fist", 8, (CueKit k) -> {
            double strike = ElementLooks.strike(k, 2);
            ElementLooks.bolt(k, 0, k.at(0.0D, 2.8D, 0.0D), k.anchor(), 0.045D, strike, ElementLooks.STORM);
            SeaFoam.FIST.draw(k, ElementLooks.BOLT_SLOTS, k.anchor(), k.look(), k.progress(), 0xDCE8FF);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), k.anchor(), 4, 0.2D, 0.08D);
                k.sound("minecraft:entity.lightning_bolt.impact", 0.4D, 1.6D);
            }
        });
        cues.cue("tide_mend", 14, (CueKit k) -> {
            Vec3 from = k.entity("source");
            Vec3 start = from == null ? k.at(0.0D, 1.0D, 0.0D) : from.add(0.0D, 1.0D, 0.0D);
            double t = Math.min(1.0D, k.age() / 8.0D);
            if (k.age() < 9) {
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), start.add(k.anchor().subtract(start).multiply(t)), Vec3.ZERO);
            } else {
                double after = (k.age() - 8.0D) / 5.0D;
                SeaFoam.MEND.draw(k, 0, k.at(0, -.5, 0), k.heading(), after, TIDE.packed());
            }
            if (k.at(8)) {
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
                        SeaFoam.CATCH.draw(k, 0, at, chest.subtract(k.anchor()), close, ENDER.packed());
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
        cues.cue("pond_ripple", 14, (CueKit k) -> {
            for (int wave = 0; wave < 2; wave++) {
                int age = k.age() - wave * 4;
                if (age >= 0 && age < 10) {
                    SeaFoam.RIPPLE.draw(k, wave, k.anchor(), k.heading().multiply(wave == 0 ? 1 : -1), age / 10.0, ARCHITECT.packed());
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.fishing_bobber.splash", 0.5D, 1.2D);
            }
        });
        cues.cue("coral_grow", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:happy_villager"), k.at(0, 0.25, 0), new Vec3(0, 0.02, 0));
            }
        });
        cues.cue("crack_bubbles", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:bubble"), k.at(0, 0.08, 0), new Vec3(-0.03, 0.09, 0));
            }
        });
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
        cues.cue("study_glyph", 12, (CueKit k) -> {
            double rise = Shells.ease((k.age() + 1.0D) / k.lifetime());
            k.mesh(0, Shells.hoop(Shells.texture("rune_band"), k.at(0.0D, 0.2D * rise, 0.0D), 0.5D).turn(k.age() * 0.05D)
                    .tint(0x9FD8F0).alpha(Looks.strength(k, 2.0D, 6.0D)));
        });
        cues.cue("wet_splash", 1, (CueKit k) -> { });
        cues.cue("rain_feed", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:splash"), k.at(0, 0.08, 0), new Vec3(0.02, 0.03, 0));
            }
        });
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
            double rise = 0.3D + 0.9D * Shells.ease((k.age() + 1.0D) / k.lifetime());
            Looks.swirl(k, 0, k.anchor(), 0.75D, rise, k.age() * 0.05D, Looks.strength(k, 3.0D, 5.0D), 0xB8E0F0);
        });
        cues.cue("brine_sheen", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor(), Vec3.ZERO);
            }
        });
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
