package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Taming's coded cues. */
public final class TamingCues {
    static final Rgb BOND = new Rgb(255, 179, 90);
    static final Rgb WARM = new Rgb(255, 210, 122);
    static final Rgb BLOOD = new Rgb(176, 24, 24);
    static final Rgb STONE = new Rgb(150, 146, 138);
    static final Rgb STEEL = new Rgb(210, 222, 235);
    static final Rgb GROWTH = new Rgb(143, 209, 106);
    static final Rgb TOTEM = new Rgb(245, 230, 99);
    static final Rgb MUD = new Rgb(214, 200, 170);
    static final Rgb WARD = new Rgb(176, 124, 255);

    private TamingCues() {
    }

    public static void register(CueSet cues) {
        bonds(cues);
        pack(cues);
        lines(cues);
        TamingHitCues.register(cues);
    }

    private static void bonds(CueSet cues) {
        cues.cue("recall", 16, (CueKit k) -> {
            if (k.flag("arrive")) {
                if (k.age() < 12) {
                    double spread = Shells.ease((k.age() + 1.0D) / 8.0D);
                    NatureLooks.paws(k, 0, k.at(0.0D, 0.02D, 0.0D), 0.6D + 0.5D * spread, Looks.strength(k, 2.0D, 4.0D), BOND.packed());
                }
                if (k.at(4)) {
                    k.sound("minecraft:entity.wolf.ambient", 0.6D, 1.2D);
                    k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.4D);
                }
                return;
            }
            if (k.age() < 10) {
                NatureLooks.paws(k, 0, k.at(0.0D, 0.02D, 0.0D), 0.7D, Math.min(Shells.ease((k.age() + 1.0D) / 2.0D),
                        Shells.ease((10.0D - k.age()) / 4.0D)), BOND.packed());
            }
            if (k.at(0)) {
                k.scatter(k.brush("bond").tint(BOND), k.at(0.0D, 0.6D, 0.0D), 4, 0.2D, 0.04D);
                k.sound("minecraft:entity.wolf.whine", 0.6D, 1.4D);
            }
            Vec3 to = k.vector("to", null);
            if (to != null && k.age() >= 3) {
                double strength = Math.min(Shells.ease((k.age() - 2.0D) / 2.0D), Shells.ease((16.0D - k.age()) / 6.0D));
                NatureLooks.leash(k, 2, k.anchor().add(0.0D, 0.6D, 0.0D), to.add(0.0D, 0.6D, 0.0D), strength);
            }
        });
        cues.cue("tether", 10, (CueKit k) -> {
            Vec3 to = target(k);
            Rgb tint = k.color("tint", null);
            Vec3 from = k.anchor().add(0.0D, 0.6D, 0.0D);
            Vec3 end = to.add(0.0D, 0.6D, 0.0D);
            NatureLooks.leash(k, 0, from, from.add(end.subtract(from).multiply(Shells.ease((k.age() + 1.0D) / 3.0D))),
                    Looks.strength(k, 1.0D, 4.0D), tint == null ? 0xFFFFFF : tint.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.hurt", 0.4D, 1.4D);
            }
            if (k.at(3)) {
                k.scatter(k.brush("bond").tint(tint == null ? BOND : tint), end, 3, 0.15D, 0.03D);
            }
        });
        cues.cue("bond_flare", 10, (CueKit k) -> {
            double cinch = Shells.ease((k.age() + 1.0D) / 4.0D);
            NatureLooks.collar(k, 0, k.at(0.0D, 0.6D, 0.0D), 0.5D - 0.15D * cinch, Looks.strength(k, 1.0D, 4.0D), WARM.packed());
        });
        cues.cue("intercept", 8, (CueKit k) -> {
            Vec3 to = target(k);
            Vec3 along = to.subtract(k.anchor());
            if (k.at(0)) {
                k.cone(k.brush("dustwave"), k.at(0.0D, 0.1D, 0.0D), along.multiply(-1.0D), 40.0D, 6, 0.1D, 0.2D);
                k.sound("minecraft:entity.wolf.growl", 0.6D, 1.4D);
            }
            if (k.during(0, 4)) {
                k.point(k.brush("speedline").tint(BOND), k.at(0.0D, 0.5D, 0.0D), CueKit.flat(along).normalize().multiply(-0.15D));
            }
        });
        cues.cue("totem", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("bond").tint(TOTEM), k.anchor(), 6, 0.3D, 0.1D);
                k.sound("minecraft:item.totem.use", 0.6D, 1.3D);
            }
            Looks.gather(k, 0, k.at(0.0D, -1.0D, 0.0D), 0.8D, 2.0D, TOTEM.packed());
        });
        cues.cue("mend", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:happy_villager"), k.at(0, 0.5, 0), new Vec3(0, 0.035, 0));
            }
        });
        cues.cue("calm", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:heart"), k.at(0, 0.08, 0), new Vec3(0, 0.035, 0));
            }
        });
        cues.cue("vigor", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:heart"), k.at(0, 0.38, 0), new Vec3(0, 0.035, 0));
            }
        });
        cues.cue("stable_bias", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.horse.breathe", 0.4D, 1.2D);
            }
        });
        cues.cue("pack_might", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:wax_on"), k.at(0, 0.24, 0), new Vec3(0, 0.035, 0));
            }
        });
    }

    private static void pack(CueSet cues) {
        cues.cue("aura", 1, FieldLookCues::aura);
        cues.cue("breath", 1, FieldLookCues::breath);
        cues.cue("charge", 8, (CueKit k) -> {
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("dustwave"), k.at(0.0D, 0.1D, 0.0D), heading.multiply(-1.0D), 35.0D, 8, 0.12D, 0.25D);
                k.sound("minecraft:entity.horse.gallop", 0.7D, 1.1D);
            }
            if (k.during(1, 6)) {
                k.point(k.brush("speedline").tint(BOND), k.at(k.gauss(0.3D), 1.0D, k.gauss(0.3D)), heading.multiply(-0.2D));
            }
        });
        cues.cue("command", 12, (CueKit k) -> {
            if (k.flag("ping")) {
                if (k.at(0)) {
                    k.cone(k.brush("paw").tint(BOND), k.at(0.0D, 2.4D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D), 5.0D, 4, 0.1D, 0.15D);
                    k.sound("minecraft:entity.wolf.ambient", 0.5D, 1.6D);
                }
                if (k.age() >= 3) {
                    double spread = Shells.ease((k.age() - 2.0D) / 7.0D);
                    NatureLooks.paws(k, 0, k.at(0.0D, 0.02D, 0.0D), 0.6D + 0.6D * spread, Looks.strength(k, 4.0D, 4.0D), BOND.packed());
                }
                return;
            }
            if (k.at(0)) {
                k.sound("minecraft:item.goat_horn.sound.0", 0.3D, 1.6D);
            }
        });
        cues.cue("growl", 10, (CueKit k) -> {
            Vec3 at = k.entity("at");
            Vec3 head = k.at(0.0D, 0.7D, 0.0D);
            Vec3 toward = at != null ? at.subtract(head) : k.look();
            if (k.at(0)) {
                k.cone(k.brush("paw").tint(new Rgb(230, 80, 60)), head, toward, 25.0D, 5, 0.1D, 0.2D);
                k.sound("minecraft:entity.wolf.growl", 0.8D, 0.9D);
            }
            if (k.age() >= 2) {
                double push = Shells.ease((k.age() - 1.0D) / 6.0D);
                NatureLooks.crescentWall(k, 0, head.add(0.0D, -0.15D, 0.0D), 0.35D + 0.5D * push, 0.0D, 0.3D,
                        NatureLooks.angle(toward) - Math.PI / 4.0D, Looks.strength(k, 3.0D, 4.0D), 0xE6503C);
            }
        });
        cues.cue("pack_of_iron", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("impact_ring"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:entity.iron_golem.attack", 0.7D, 1.2D);
            }
        });
        cues.cue("rift_tear", 14, BlockingCues::riftTear);
        cues.cue("dig", 16, (CueKit k) -> {
            if (k.every(4) && k.age() <= 12) {
                k.sound("minecraft:block.gravel.hit", 0.5D, 0.9D + k.age() * 0.03D);
            }
            if (k.at(14)) {
                k.cone(k.brush("dirt_clod"), k.at(0.0D, -0.4D, 0.0D), Vec3.UP, 30.0D, 6, 0.15D, 0.25D);
                k.sound("minecraft:item.brush.brushing.generic", 0.6D, 1.0D);
            }
        });
        cues.cue("splat", 40, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("mud").tint(MUD), k.at(0.0D, 1.0D, 0.0D), 6, 0.2D, 0.08D);
                k.sound("minecraft:entity.llama.spit", 0.8D, 0.8D);
                k.sound("minecraft:block.slime_block.place", 0.6D, 0.8D);
            }
            NatureLooks.creep(k, 0, k.anchor(), 0.2D + 0.35D * Shells.ease((k.age() + 1.0D) / 6.0D), Looks.strength(k, 2.0D, 10.0D),
                    MUD.packed());
        });
        cues.cue("assemble", 16, (CueKit k) -> {
            Vec3 servant = k.entity("servant");
            Vec3 into = servant != null ? servant.add(0.0D, 0.6D, 0.0D) : k.anchor();
            if (k.at(0)) {
                k.scatter(k.brush("bone_shard"), k.anchor(), 5, 0.3D, 0.06D);
                k.sound("minecraft:entity.skeleton.death", 0.4D, 1.4D);
            }
            if (k.at(6) || k.at(12)) {
                Vec3 from = k.anchor().add(k.gauss(0.6D), 0.4D, k.gauss(0.6D));
                k.point(k.brush("bone_shard"), from, into.subtract(from).multiply(0.15D));
                k.sound("minecraft:entity.skeleton.step", 0.4D, 1.2D + (k.age() - 4) / 30.0D);
            }
        });
        cues.cue("sharpen", 6, (CueKit k) -> {
            if (k.at(0) || k.at(4)) {
                Vec3 wheel = k.anchor().add(CueKit.flat(k.look()).multiply(0.6D));
                Vec3 spoke = CueKit.side(k.look()).multiply(0.25D);
                k.cone(k.brush("steel_spark").tint(STEEL), wheel.add(spoke), CueKit.side(k.look()).add(0.0D, 0.6D, 0.0D), 30.0D, 3, 0.15D, 0.3D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.grindstone.use", 0.7D, 1.2D);
            }
        });
        cues.cue("growth", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:happy_villager"), k.at(0, 0.26, 0), new Vec3(0, 0.035, 0));
            }
        });
        cues.cue("reap", 1, (CueKit k) -> {
        });
        cues.cue("stone_back", 1, (CueKit k) -> {
        });
        cues.cue("ward_glyph", 10, (CueKit k) -> {
            int protection = Math.max(1, Math.min(16, k.integer("protection", 4)));
            double radius = 0.45D + protection * 0.025D;
            Looks.gather(k, 0, k.at(0.0D, 0.3D, 0.0D), radius, 0.7D, WARD.packed());
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.6D);
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.3D);
            }
        });
        cues.cue("blade_streak", 6, (CueKit k) -> {
            Vec3 bite = Vec3.fromRotation((float) k.number("yaw", 0.0D), 0.0F);
            Vec3 side = CueKit.side(bite);
            Vec3 start = k.anchor().add(side.multiply(0.4D)).add(0.0D, 0.3D, 0.0D);
            Vec3 end = k.anchor().add(side.multiply(-0.4D)).add(0.0D, -0.1D, 0.0D);
            double reach = Shells.ease((k.age() + 1.0D) / 2.0D);
            Looks.tether(k, 0, start, start.add(end.subtract(start).multiply(reach)), 0.025D, Looks.strength(k, 1.0D, 3.0D),
                    STEEL.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.6D);
            }
        });
        cues.cue("cook_smoke", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
            }
        });
        cues.cue("splash_leap", 10, (CueKit k) -> {
            Vec3 to = target(k);
            Vec3 along = to.subtract(k.anchor());
            if (k.at(0)) {
                k.cone(k.brush("dustwave"), k.anchor(), along.multiply(-1.0D), 35.0D, 6, 0.1D, 0.2D);
                k.sound("minecraft:entity.wolf.ambient", 0.6D, 1.5D);
            }
            if (k.during(0, 5)) {
                double t = k.age() / 5.0D;
                k.point(k.brush("speedline").tint(BOND), k.anchor().add(along.multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 1.0D, 0.0D), Vec3.ZERO);
            }
        });
    }

    private static void lines(CueSet cues) {
        cues.cue("stone_flecks", 1, (CueKit k) -> chime(k, "minecraft:block.stone.hit", 0.5D, 0.8D));
        cues.cue("bubble_trail", 1, (CueKit k) -> chime(k, "minecraft:entity.dolphin.splash", 0.5D, 1.2D));
        cues.cue("red_pulse", 1, (CueKit k) -> chime(k, "minecraft:entity.wolf.hurt", 0.4D, 0.8D));
        cues.cue("glyph_lift", 16, (CueKit k) -> {
            Vec3 span = UnarmedCues.offset(k);
            if (k.at(0)) {
                k.cone(k.brush("glyph").tint(WARD), k.anchor(), Vec3.UP, 25.0D, k.count(6), 0.03D, 0.08D);
                k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.3D);
            }
            if (k.during(1, 14)) {
                double t = (k.age() - 1) / 13.0D;
                Vec3 at = k.anchor().add(span.multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.6D, 0.0D);
                int glyphs = k.count(2, k.envelope(3, 4));
                for (int glyph = 0; glyph < glyphs; glyph++) {
                    k.point(k.brush("glyph").tint(WARD), at.add(new Vec3(k.gauss(0.08D), k.gauss(0.08D), k.gauss(0.08D))),
                            span.multiply(0.01D));
                }
            }
            if (k.at(15)) {
                k.scatter(k.brush("lapis_mote"), k.anchor().add(span), k.count(4), 0.12D, 0.02D);
                k.sound("minecraft:item.book.page_turn", 0.7D, 1.0D);
            }
        });
    }

    private static void chime(CueKit k, String sound, double volume, double pitch) {
        if (k.at(0)) {
            k.sound(sound, volume, pitch);
        }
    }

    /** Entity or vector argument {@code to}, else the offset, else the anchor. */
    private static Vec3 target(CueKit k) {
        return k.anchor().add(UnarmedCues.offset(k));
    }
}
