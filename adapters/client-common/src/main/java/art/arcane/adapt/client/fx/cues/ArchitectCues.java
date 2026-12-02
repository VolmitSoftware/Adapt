package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Architect's coded cues. */
public final class ArchitectCues {
    private static final String BLUEPRINT = "adapt:architect/blueprint";
    private static final String CHALK = "adapt:architect/chalk_dust";
    private static final String MORTAR = "adapt:architect/mortar";
    private static final Rgb SIGNAL = new Rgb(255, 40, 40);
    private static final Rgb PALE_BLUE = new Rgb(191, 232, 255);
    private static final Rgb STONE_DUST = new Rgb(216, 208, 192);

    private ArchitectCues() {
    }

    public static void register(CueSet cues) {
        building(cues);
        machines(cues);
        erasing(cues);
        thrown(cues);
        pairs(cues);
        ArchitectHitCues.register(cues);
    }

    private static void building(CueSet cues) {
        cues.cue("foundation_form", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("adapt:architect.foundation_place", 0.7D, k.number("pitch", 1.2D));
            }
        });
        cues.cue("foundation_fade", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.deepslate.break", 0.6D, 1.0D);
            }
        });
        cues.cue("foundation_spent", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.deactivate", 1.0D, 2.0D);
                k.sound("minecraft:block.sculk_catalyst.break", 1.0D, 0.81D);
            }
        });
        cues.cue("foundation_ready", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.activate", 1.0D, 2.0D);
                k.sound("minecraft:block.respawn_anchor.charge", 1.0D, 0.81D);
            }
        });
        cues.cue("rotate", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.axe.strip", 0.4D, 1.9D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.wooden_button.click_on", 0.4D, 1.4D);
            }
        });
        cues.cue("scaffold_set", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.deepslate.place", 0.5D, 1.6D);
            }
        });
        cues.cue("scaffold_dissolve", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:rock_chip"), k.anchor(), 3, 0.25D, 0.03D);
                k.sound("minecraft:block.deepslate.break", 0.35D, 1.4D);
            }
            if (k.at(7)) {
                k.sound("minecraft:block.scaffolding.break", 0.45D, 1.2D);
            }
        });
        cues.cue("refund_glint", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.6D);
            }
        });
        cues.cue("steady_chalk", 10, (CueKit k) -> {
        });
        cues.cue("fill_wave", 20, (CueKit k) -> {
            if (k.during(0, 8) && k.every(2)) {
                double radius = 0.3D + 0.225D * k.age();
                k.ring(k.brush(BLUEPRINT), k.anchor(), radius, 8 + (int) (radius * 9.0D), 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.place", 0.4D, 1.1D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.amethyst_block.place", 0.3D, 1.35D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.25D, 1.7D);
            }
        });
        cues.cue("placement_land", 8, (CueKit k) -> {
            if (k.at(2)) {
                k.ring(k.brush(CHALK).tint(new Rgb(232, 228, 218)), k.at(0.0D, -0.48D, 0.0D), 0.55D, 12, 0.07D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.place", 0.5D, k.number("pitch", 1.2D));
            }
        });
        cues.cue("undo", 20, (CueKit k) -> {
            if (k.during(0, 8) && k.every(2)) {
                double radius = 2.0D - 0.22D * k.age();
                k.ring(k.brush(CHALK).tint(new Rgb(201, 216, 255)), k.at(0.0D, -0.8D + 0.09D * k.age(), 0.0D), radius,
                        6 + (int) (radius * 8.0D), -0.12D, 0.03D);
            }
            if (k.at(9)) {
                k.sound("minecraft:block.amethyst_block.place", 0.4D, 0.8D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.6D, 0.6D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.beacon.deactivate", 0.25D, 1.8D);
            }
        });
        cues.cue("ghost_refill", 40, (CueKit k) -> {
            if (k.at(0) || k.at(8)) {
                outline(k, k.brush(BLUEPRINT), k.anchor(), 0.51D, Math.max(1, k.count(2)));
            }
            if (k.at(16)) {
                k.sound("minecraft:block.amethyst_block.place", 0.5D, 1.2D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.ambient", 0.25D, 1.8D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.amethyst_cluster.step", 0.35D, 1.3D);
            }
        });
        cues.cue("glass_lift", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.large_amethyst_bud.break", 0.6D, 1.0D);
            }
        });
        cues.cue("savant_blade", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.grindstone.use", 0.6D, 1.5D);
            }
        });
        cues.cue("supply_flick", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bundle.remove_one", 0.5D, 1.3D);
            }
        });
        cues.cue("cutting_on_the_fly", 24, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:ui.stonecutter.take_result", 0.6D, 1.3D);
            }
        });
    }

    private static void machines(CueSet cues) {
        cues.cue("signal_arc", 12, (CueKit k) -> {
            Vec3 remote = k.anchor().add(k.number("dx", 0.0D), k.number("dy", 1.0D), k.number("dz", 0.0D));
            Vec3 full = k.anchor().subtract(remote);
            double length = Math.sqrt(full.lengthSquared());
            Vec3 start = length > 1.0E-6D ? remote.add(full.multiply(Math.min(0.5D, 1.0D / length))) : remote;
            Vec3 path = k.anchor().subtract(start);
            if (k.at(0)) {
                k.line(k.dust(new Rgb(122, 16, 16), 0.5F), start, k.anchor(), 14, Vec3.ZERO);
                k.sound("minecraft:block.redstone_torch.burnout", 0.15D, 1.8D);
            }
            if (k.during(0, 3)) {
                Vec3 head = start.add(path.multiply(k.age() / 4.0D));
                Vec3 ahead = path.lengthSquared() > 1.0E-6D ? path.normalize().multiply(0.15D) : Vec3.ZERO;
                k.point(k.dust(SIGNAL, 0.9F), head, ahead);
            }
            if (k.during(4, 6)) {
                double radius = 0.3D + 0.25D * (k.age() - 4);
                k.ring(k.dust(SIGNAL, 1.1F - 0.2F * (k.age() - 4)), k.anchor(), radius, 10 + 4 * (k.age() - 4), 0.05D, 0.0D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.beacon.power_select", 0.3D, 1.6D);
                k.sound("minecraft:block.lever.click", 0.5D, 0.7D);
            }
        });
        cues.cue("signal_bind", 12, (CueKit k) -> {
            Vec3 remote = k.anchor().add(k.number("dx", 0.0D), k.number("dy", 1.0D), k.number("dz", 0.0D));
            if (k.during(0, 2)) {
                Vec3 sag = new Vec3(0.0D, -0.03D, 0.0D);
                k.line(k.dust(SIGNAL, 0.6F), remote, k.anchor(), 20, sag);
            }
            if (k.at(1)) {
                corners(k, k.dust(SIGNAL, 1.1F), k.at(0.0D, 0.5D, 0.0D), 0.45D, 0.0D);
                k.sound("minecraft:block.beacon.power_select", 0.4D, 1.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.ender_eye.death", 0.2D, 0.5D);
            }
        });
        cues.cue("remote_spark", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.pling", 0.5D, 2.0D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.lever.click", 0.3D, 1.8D);
            }
        });
        cues.cue("fuse", 40, (CueKit k) -> {
            double length = Math.min(0.9D, Math.max(0.4D, k.number("length", 0.9D)));
            Vec3 heading = CueKit.flat(k.heading());
            Vec3 forward = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            Vec3 base = k.anchor().add(CueKit.side(forward).multiply(0.6D)).add(forward.multiply(0.3D)).add(0.0D, 0.1D, 0.0D);
            Vec3 top = base.add(0.0D, length, 0.0D);
            if (k.at(0)) {
                k.line(k.brush("adapt:ash_fall"), base, top, 6, Vec3.ZERO);
                k.sound("minecraft:entity.tnt.primed", 0.3D, 1.6D);
            }
            if (k.during(0, 35)) {
                Vec3 spark = top.add(0.0D, -length * k.age() / 36.0D, 0.0D);
                k.point(k.brush("minecraft:small_flame"), spark, new Vec3(k.gauss(0.01D), 0.01D, k.gauss(0.01D)));
            }
            if (k.at(14) || k.at(28)) {
                k.sound("minecraft:block.fire.ambient", 0.3D, 1.8D);
            }
            if (k.at(37)) {
                k.ring(k.dust(SIGNAL, 0.9F), k.at(0.0D, 0.05D, 0.0D), 0.35D, 10, 0.06D, 0.0D);
                k.sound("minecraft:block.lever.click", 0.5D, 0.8D);
            }
        });
        cues.cue("lift", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush(CHALK).tint(PALE_BLUE), k.at(0.0D, 0.05D, 0.0D), 0.5D, 10, 0.08D, 0.0D);
                k.sound("adapt:architect.elevator_hum", 0.5D, 1.2D);
                k.sound("minecraft:block.amethyst_block.resonate", 0.3D, 1.6D);
            }
        });
        cues.cue("lift_arrive", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.power_select", 0.3D, 1.5D);
            }
        });
        cues.cue("bubble_shaft", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.upwards_ambient", 0.6D, 1.2D);
            }
            if (k.at(10)) {
                k.sound("minecraft:entity.player.breath", 0.3D, 1.3D);
            }
        });
        cues.cue("rift_seam", 14, (CueKit k) -> {
            Vec3 heading = CueKit.flat(k.heading());
            Vec3 forward = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            Vec3 side = CueKit.side(forward);
            Vec3 foot = k.anchor().add(forward.multiply(0.8D));
            double open = k.age() < 4 ? k.age() / 4.0D : Math.max(0.0D, (10 - k.age()) / 6.0D);
            if (k.during(0, 10)) {
                for (int i = 0; i < k.count(4, Math.max(0.2D, open)); i++) {
                    double y = 1.4D * k.random().nextDouble();
                    double bulge = 0.18D * open * Math.sin(Math.PI * y / 1.4D);
                    Vec3 base = foot.add(0.0D, y, 0.0D);
                    k.point(k.brush("adapt:pocket_rift"), base.add(side.multiply(bulge)), side.multiply(0.01D));
                    k.point(k.brush("adapt:tear_edge"), base.subtract(side.multiply(bulge)), side.multiply(-0.01D));
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.35D, 1.7D);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.enderman.teleport", 0.25D, 1.8D);
            }
        });
    }

    private static void erasing(CueSet cues) {
        cues.cue("slide_burst", 9, (CueKit k) -> {
            Vec3 ahead = k.heading();
            Vec3 side = CueKit.side(ahead);
            CueKit.Brush grit = k.block(k.id("block", null));
            if (k.at(0)) {
                k.cone(grit, k.anchor(), ahead.add(0.0D, 0.35D, 0.0D), 35.0D, 8, 0.18D, 0.42D);
                k.point(k.brush("adapt:rock_chip"), k.anchor().add(side.multiply(0.4D)), side.multiply(0.2D).add(0.0D, 0.1D, 0.0D));
                k.point(k.brush("adapt:rock_chip"), k.anchor().add(side.multiply(-0.4D)), side.multiply(-0.2D).add(0.0D, 0.1D, 0.0D));
                k.sound("minecraft:block.stone.break", 0.7D, 0.8D);
                k.sound("minecraft:entity.player.attack.sweep", 0.35D, 0.6D);
            }
        });
        cues.cue("demolish_pop", 8, (CueKit k) -> {
            if (k.at(0)) {
                for (int i = 0; i < 4; i++) {
                    Vec3 corner = CueKit.turn(new Vec3(0.6D, 0.0D, 0.0D), 90.0D * i + 45.0D);
                    k.point(k.brush("adapt:rock_chip"), k.anchor().add(corner).add(0.0D, 0.5D, 0.0D),
                            corner.multiply(0.15D).add(0.0D, 0.12D, 0.0D));
                }
                k.sound("minecraft:block.stone.break", 0.6D, 1.0D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.anvil.land", 0.12D, 1.7D);
            }
        });
        cues.cue("glyph_stream", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.15D, 1.9D);
            }
        });
        cues.cue("erase_scrape", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.hit", 0.3D, 1.4D);
            }
        });
        cues.cue("face_carve", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.hit", 0.4D, 0.9D);
            }
        });
        cues.cue("crumble", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.break", 0.5D, 1.2D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.gravel.step", 0.3D, 0.9D);
            }
        });
        cues.cue("kiln_glow", 14, (CueKit k) -> {
            if (k.at(9)) {
                k.sound("minecraft:block.lava.extinguish", 0.2D, 1.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.furnace.fire_crackle", 0.6D, 1.2D);
            }
        });
        cues.cue("knuckle_pop", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.break", 0.6D, 1.3D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.player.attack.crit", 0.3D, 1.8D);
            }
        });
        cues.cue("mortar_puff", 20, (CueKit k) -> {
            double radius = k.number("radius", 2.0D);
            double strength = k.envelope(2, 8);
            if (k.every(2)) {
                k.ring(k.brush(CHALK).tint(STONE_DUST), k.at(0.0D, 0.6D - 0.04D * k.age(), 0.0D), radius * (0.6D + 0.02D * k.age()),
                        k.count(18, strength), 0.02D, -0.02D);
            }
            if (k.at(0)) {
                k.scatter(k.brush(CHALK).tint(STONE_DUST), k.at(0.0D, 0.6D, 0.0D), 10, radius * 0.4D, 0.03D);
                k.sound("minecraft:block.gravel.break", 0.8D, 0.7D);
            }
            if (k.at(8)) {
                k.ring(k.brush(MORTAR), k.anchor(), radius * 0.8D, 14, 0.01D, 0.0D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.sand.fall", 0.4D, 0.6D);
            }
        });
    }

    private static void thrown(CueSet cues) {
        cues.cue("brick_launch", 6, (CueKit k) -> {
            Vec3 heading = k.heading();
            CueKit.Brush block = k.block(k.id("block", Id.minecraft("stone")));
            if (k.at(0)) {
                k.cone(block, k.anchor(), heading, 18.0D, k.count(4), 0.15D, 0.3D);
                k.sound("minecraft:entity.snowball.throw", 0.7D, 0.55D);
            }
        });
        cues.cue("brick_impact", 10, (CueKit k) -> {
            CueKit.Brush block = k.block(k.id("block", Id.minecraft("stone")));
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.cone(block, k.anchor(), heading.multiply(-1.0D), 70.0D, k.count(14), 0.12D, 0.32D);
                k.ring(k.brush("adapt:dustwave"), k.anchor(), 0.3D, k.count(10), 0.12D, 0.02D);
                k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.7D);
            }
            if (k.at(1)) {
                k.disc(k.brush("adapt:rock_chip"), k.anchor(), heading, 0.25D, k.count(6), 0.16D, -0.05D);
            }
        });
        cues.cue("brick_embers", 1, (CueKit k) -> {
            if (k.random().nextDouble() < k.envelope(3, 0)) {
                k.point(k.brush("adapt:ember", "minecraft:small_flame"), k.anchor().add(k.gauss(0.08D), k.gauss(0.08D), k.gauss(0.08D)),
                        new Vec3(k.gauss(0.01D), 0.03D, k.gauss(0.01D)));
            }
        });
        cues.cue("brick_wake", 1, (CueKit k) -> {
            Vec3 back = k.heading().multiply(-0.08D);
            if (k.every(2) && k.envelope(3, 0) >= 1.0D) {
                k.point(k.brush("adapt:speedline", "minecraft:cloud"), k.anchor(), back);
            }
        });
        cues.cue("brick_chips", 1, (CueKit k) -> {
            int chips = Math.max(1, k.integer("chips", 1));
            if (k.every(Math.max(1, 4 - chips)) && k.envelope(3, 0) >= 1.0D) {
                k.point(k.brush("adapt:rock_chip"), k.anchor().add(k.gauss(0.1D), k.gauss(0.1D), k.gauss(0.1D)),
                        new Vec3(k.gauss(0.02D), -0.02D, k.gauss(0.02D)));
            }
        });
        cues.cue("combo_pop", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:impact_ring"), k.anchor(), 0.3D, 8, 0.0D, 0.0D);
                k.sound("minecraft:entity.player.attack.crit", 0.5D, 1.6D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.note_block.hat", 0.35D, 1.8D);
            }
        });
        cues.cue("stone_chip", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("adapt:rock_chip"), k.anchor(), 0.15D, 7, 0.16D, false);
                k.ring(k.brush("adapt:impact_ring"), k.anchor(), 0.3D, 8, 0.0D, 0.0D);
                k.sound("minecraft:block.stone.hit", 0.7D, 1.0D);
                k.sound("minecraft:block.deepslate_bricks.break", 0.3D, 1.6D);
            }
        });
        cues.cue("splinter", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("adapt:woodchip"), k.anchor(), 0.15D, 8, 0.18D, false);
                k.ring(k.brush("adapt:bark"), k.anchor(), 0.45D, 8, 0.08D, 0.03D);
                k.sound("minecraft:block.wood.break", 0.8D, 0.7D);
            }
            if (k.at(1)) {
                k.sound("minecraft:item.axe.strip", 0.4D, 0.9D);
            }
            if (k.at(2)) {
                k.scatter(k.brush("adapt:sawdust"), k.anchor(), 5, 0.3D, 0.01D);
            }
        });
        cues.cue("ember_trail", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("adapt:ember"), k.anchor(), 0.15D, 10, 0.14D, true);
                k.ring(k.brush("adapt:brimstone"), k.anchor(), 0.4D, 10, 0.1D, 0.0D);
                k.sound("minecraft:item.firecharge.use", 0.6D, 1.1D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.fire.ambient", 0.5D, 1.2D);
            }
        });
        cues.cue("speed_streak", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:impact_ring"), k.anchor(), 0.35D, 10, 0.0D, 0.0D);
                k.sound("minecraft:entity.player.attack.knockback", 0.8D, 1.2D);
            }
            if (k.at(1)) {
                k.cone(k.brush("adapt:speedline"), k.anchor(), k.heading(), 30.0D, 6, 0.3D, 0.5D);
                k.sound("minecraft:entity.phantom.flap", 0.3D, 1.8D);
            }
        });
        cues.cue("sound_ring", 12, (CueKit k) -> {
            if (k.during(0, 8) && k.every(2)) {
                double radius = 0.5D + 0.3D * k.age();
                k.ring(k.brush("adapt:impact_ring"), k.at(0.0D, 0.1D, 0.0D), radius, k.count(8 + (int) (radius * 6.0D), 1.0D - k.progress()),
                        0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip"), k.anchor(), Vec3.UP, 70.0D, 4, 0.06D, 0.12D);
                k.sound("minecraft:block.stone.fall", 0.8D, 0.7D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.stone.fall", 0.4D, 0.6D);
            }
        });
    }

    private static void pairs(CueSet cues) {
        cues.cue("slab_ripple", 10, (CueKit k) -> {
            if (k.at(1)) {
                k.sound("minecraft:block.amethyst_block.step", 0.5D, 1.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.slime_block.fall", 0.7D, 1.1D);
            }
        });
        cues.cue("strap_fade", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.chain.place", 0.6D, 1.0D);
            }
        });
        cues.cue("bubble_pocket", 40, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.bubble_pop", 0.4D, 1.3D);
            }
            if (k.at(30)) {
                k.sound("minecraft:block.bubble_column.bubble_pop", 0.3D, 0.9D);
            }
        });
        cues.cue("drain", 30, (CueKit k) -> {
            if (k.during(0, 16) && k.every(4)) {
                k.ring(k.brush("adapt:brewing/drip"), k.at(0.0D, 1.6D - 0.1D * k.age(), 0.0D), 1.4D, 22, -0.02D, -0.04D);
            }
            if (k.during(2, 14) && k.every(4)) {
                k.cone(k.brush("adapt:bubble_stream"), k.at(0.0D, 1.4D - 0.1D * k.age(), 0.0D), Vec3.UP, 35.0D, 5, 0.08D, 0.16D);
            }
            if (k.at(18)) {
                k.scatter(k.brush("adapt:brewing/bubble_pop"), k.anchor(), 6, 0.7D, 0.0D);
                k.sound("minecraft:block.fire.extinguish", 0.3D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.upwards_inside", 0.6D, 0.8D);
            }
            if (k.at(8)) {
                k.sound("minecraft:item.bucket.fill", 0.4D, 0.8D);
            }
        });
        cues.cue("grip_notch", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.hit", 0.5D, 1.5D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.calcite.hit", 0.4D, 1.8D);
            }
        });
        cues.cue("cyclone_arc", 8, (CueKit k) -> {
            if (k.during(0, 3)) {
                Vec3 facing = CueKit.turn(k.heading(), 120.0D * k.age());
                k.arc(k.brush("adapt:swords/slash"), k.at(0.0D, 1.2D - 0.4D * k.age(), 0.0D), facing, 1.2D - 0.1D * k.age(), 120.0D, 10,
                        0.04D, -0.08D);
            }
            if (k.at(3)) {
                k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.8D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.8D, 0.7D);
            }
        });
        cues.cue("bar_ring", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.line(k.brush("adapt:steel_spark"), k.at(0.0D, -0.5D, 0.0D), k.at(0.0D, 0.5D, 0.0D), 6, Vec3.ZERO);
                k.ring(k.brush("adapt:steel_spark"), k.anchor(), 0.15D, 8, 0.18D, 0.0D);
                k.sound("minecraft:block.chain.hit", 0.7D, 1.6D);
                k.sound("minecraft:block.anvil.land", 0.12D, 2.0D);
            }
            if (k.at(2)) {
                k.scatter(k.brush("adapt:blood_drop"), k.at(0.0D, 0.3D, 0.0D), 2, 0.15D, 0.0D);
            }
        });
        cues.cue("basalt_crust", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("adapt:nether.crust_step", 0.5D, 1.2D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.basalt.place", 0.4D, 1.3D);
            }
        });
        cues.cue("marrow_knit", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bone_block.place", 0.6D, 0.9D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.bone_block.hit", 0.4D, 1.4D);
            }
        });
        cues.cue("lapis_feed", 12, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:block.enchantment_table.use", 0.25D, 1.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.step", 0.4D, 1.6D);
            }
        });
        cues.cue("seam_close", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.place", 0.6D, 0.9D);
            }
            if (k.at(7)) {
                k.sound("minecraft:entity.iron_golem.repair", 0.7D, 1.1D);
            }
        });
        cues.cue("golem_bind", 16, (CueKit k) -> {
            if (k.at(0) || k.at(4)) {
                k.spiral(k.brush(BLUEPRINT), k.at(0.0D, -1.0D, 0.0D), Vec3.UP, 0.7D, 2.0D, 2.0D, 30, 180.0D * (k.age() / 4), 0.0D, 0.0D);
            }
            if (k.at(8)) {
                corners(k, k.brush(CHALK).tint(PALE_BLUE), k.anchor(), 0.8D, 0.03D);
                k.sound("minecraft:block.stone.place", 0.5D, 0.7D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.7D, 0.8D);
            }
        });
        cues.cue("shape_tween", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:ui.stonecutter.take_result", 0.6D, 1.2D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.grindstone.use", 0.3D, 1.7D);
            }
        });
        cues.cue("bramble", 20, (CueKit k) -> {
            if (k.at(0) || k.at(8)) {
                k.scatter(k.brush("adapt:leaf_fall"), k.at(0.0D, 0.4D, 0.0D), k.at(0) ? 5 : 3, 0.3D, 0.0D);
            }
            if (k.at(0)) {
                k.cone(k.brush("adapt:spore"), k.at(0.0D, 0.3D, 0.0D), Vec3.UP, 50.0D, 3, 0.01D, 0.03D);
                k.sound("minecraft:block.sweet_berry_bush.break", 0.4D, 0.8D);
            }
            if (k.at(4)) {
                k.ring(k.brush("adapt:bark"), k.at(0.0D, 0.05D, 0.0D), 0.35D, 6, 0.03D, 0.0D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.grass.break", 0.3D, 0.7D);
            }
        });
        cues.cue("tincture_stain", 20, (CueKit k) -> {
            if (k.at(8)) {
                k.sound("minecraft:block.pointed_dripstone.drip_water", 0.4D, 1.2D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.5D);
            }
        });
        cues.cue("ward_overlay", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.set_spawn", 0.25D, 1.6D);
            }
        });
        cues.cue("sight_cut", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.wool.place", 0.5D, 0.8D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.phantom.flap", 0.2D, 1.6D);
            }
        });
        cues.cue("rope_snare", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush(MORTAR), k.at(0.0D, 0.4D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D), 45.0D, 8, 0.05D, 0.12D);
                k.sound("minecraft:block.scaffolding.break", 0.6D, 0.8D);
            }
            if (k.during(1, 5) && k.age() % 2 == 1) {
                k.spiral(k.brush("adapt:thread"), k.anchor(), Vec3.UP, 0.55D - 0.07D * k.age(), 1.2D, 2.0D, 14, 90.0D * k.age(), 0.0D,
                        -0.03D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.tripwire.click_on", 0.6D, 0.8D);
            }
            if (k.at(5)) {
                k.sound("minecraft:entity.leash_knot.place", 0.5D, 1.1D);
            }
        });
        cues.cue("kennel_rest", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.pant", 0.2D, 1.3D);
            }
        });
        cues.cue("ground_pluck", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.break", 0.6D, 1.1D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.4D, 1.3D);
            }
        });
        cues.cue("thorn_prick", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:enchant.thorns.hit", 0.4D, 1.2D);
            }
        });
        cues.cue("quarry_focus", 8, (CueKit k) -> {
            if (k.at(0) || k.at(2)) {
                k.ring(k.dust(new Rgb(192, 48, 48), 0.8F), k.anchor(), 0.7D - 0.125D * k.age(), 12, -0.05D, 0.0D);
            }
            if (k.at(3)) {
                k.scatter(k.brush("adapt:rock_chip"), k.anchor(), 2, 0.1D, 0.05D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.stone.hit", 0.4D, 1.6D);
            }
        });
        cues.cue("bark_thicken", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.axe.wax_off", 0.4D, 0.8D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.wood.place", 0.4D, 1.1D);
            }
        });
        cues.cue("field_notes", 12, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.7D, 1.3D);
            }
        });
    }

    /** Four particles at the corners of a block-sized square centred on {@code center}, moving out at {@code outward}. */
    private static void corners(CueKit k, CueKit.Brush brush, Vec3 center, double radius, double outward) {
        for (int i = 0; i < 4; i++) {
            Vec3 spoke = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), 90.0D * i + 45.0D);
            k.point(brush, center.add(spoke.multiply(radius)), spoke.multiply(outward));
        }
    }

    /** The twelve edges of a cube of half size {@code half} around {@code center}, {@code perEdge} points apart. */
    private static void outline(CueKit k, CueKit.Brush brush, Vec3 center, double half, int perEdge) {
        double[] signs = {-half, half};
        for (double a : signs) {
            for (double b : signs) {
                k.line(brush, center.add(-half, a, b), center.add(half, a, b), perEdge + 1, Vec3.ZERO);
                k.line(brush, center.add(a, -half, b), center.add(a, half, b), perEdge + 1, Vec3.ZERO);
                k.line(brush, center.add(a, b, -half), center.add(a, b, half), perEdge + 1, Vec3.ZERO);
            }
        }
    }
}
