package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Chronos: Build Memory, Echo Mason and Held Moment. */
final class ArchitectChronosCues {
    static final int MEMORY_TICKS = 400;
    static final int MASON_TICKS = 12;
    static final int HELD_TICKS = 60;
    private static final Id STONE = Id.minecraft("stone");
    private static final int STILL_GREY = 0x9A9A9A;
    private static final Vec3[] FACES = {Vec3.UP, new Vec3(0.0D, -1.0D, 0.0D), new Vec3(1.0D, 0.0D, 0.0D),
            new Vec3(-1.0D, 0.0D, 0.0D), new Vec3(0.0D, 0.0D, 1.0D), new Vec3(0.0D, 0.0D, -1.0D)};

    private ArchitectChronosCues() {
    }

    static void register(CueSet cues) {
        cues.timed("build_memory", MEMORY_TICKS, ArchitectChronosCues::buildMemory);
        cues.timed("echo_mason", MASON_TICKS, ArchitectChronosCues::echoMason);
        cues.timed("held_moment", HELD_TICKS, ArchitectChronosCues::heldMoment);
    }

    /**
     * Build Memory at a lost block's centre. While it waits, a faint outline of the block's own {@code block} texture
     * holds on its six faces; with flag {@code back} the block's crumbs gather into the spot from all sides, a few brass
     * sand grains settle on it, and its place {@code sound} plays under one quiet clock tick.
     */
    static void buildMemory(CueKit k) {
        Id block = k.id("block", STONE);
        Vec3 center = k.anchor();
        if (k.flag("back")) {
            if (k.at(0)) {
                CueKit.Brush crumbs = k.block(block);
                int count = k.count(10);
                for (int crumb = 0; crumb < count; crumb++) {
                    Vec3 out = new Vec3(k.gauss(1.0D), k.gauss(1.0D), k.gauss(1.0D));
                    Vec3 from = center.add(out.lengthSquared() > 1.0E-6D ? out.normalize().multiply(0.9D) : Vec3.UP);
                    k.point(crumbs, from, center.subtract(from).multiply(0.18D));
                }
                k.sound(k.id("sound", Id.minecraft("block.stone.place")), center, 0.8D, 1.0D);
                k.sound("minecraft:block.note_block.hat", 0.2D, 1.5D);
            }
            if (k.at(2)) {
                ChronosArt.sandFall(k, center.add(0.0D, 0.55D, 0.0D), 3, 0.3D);
            }
            return;
        }
        double alpha = 0.3D * k.envelope(4, 6);
        Id texture = TradeArt.blockTexture(block);
        for (int face = 0; face < FACES.length; face++) {
            TradeArt.frame(k, face, texture, center.add(FACES[face].multiply(0.502D)), FACES[face], 4, 0.5D, 0.08D, 0.0D,
                    alpha, 0xFFFFFF);
        }
        if (k.every(20)) {
            k.point(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.4F), center.add(k.gauss(0.3D), 0.5D, k.gauss(0.3D)),
                    new Vec3(0.0D, -0.01D, 0.0D));
        }
    }

    /**
     * Echo Mason. Mode {@code place}: a faint tick and a puff of chalk off the block just recorded. Modes {@code start}
     * and {@code stop}: a brass dial opens or closes at the feet with a clock click. Mode {@code replay}: a chalk
     * blueprint frame {@code width} across lies on the anchor while the brass hands wind backward for the run; with
     * flag {@code rush} sand streams off the dial and a rising chime plays.
     */
    static void echoMason(CueKit k) {
        String mode = k.args().text("mode", "replay");
        Vec3 at = k.anchor();
        switch (mode) {
            case "place" -> {
                if (k.at(0)) {
                    k.scatter(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.5F), at, k.count(4), 0.3D, 0.01D);
                    k.sound("minecraft:block.note_block.hat", 0.15D, 1.8D);
                }
            }
            case "start", "stop" -> {
                boolean opening = "start".equals(mode);
                double share = opening ? k.progress() : 1.0D - k.progress();
                ChronosArt.heldDial(k, 0, at.add(0.0D, 0.02D, 0.0D), 0.25D + 0.35D * share, k.envelope(2, 5));
                if (k.at(0)) {
                    k.sound("minecraft:block.lever.click", 0.4D, opening ? 1.6D : 1.1D);
                }
            }
            default -> {
                double width = Math.clamp(k.number("width", 3.0D), 1.0D, 16.0D);
                double strength = k.envelope(4, 6);
                TradeArt.blueprint(k, 0, at.add(0.0D, 0.03D, 0.0D), Vec3.UP, width / 2.0D, 0.5D * strength,
                        SkillMaterial.ARCHITECT_CHALK.packed());
                ChronosArt.hands(k, at.add(0.0D, 0.05D, 0.0D), Math.min(1.5D, width / 2.0D), 2, -k.age() * 9.0D);
                if (k.flag("rush")) {
                    if (k.every(2)) {
                        ChronosArt.sandFall(k, at.add(0.0D, 1.2D, 0.0D), 2, width / 4.0D);
                    }
                    if (k.at(0)) {
                        k.sound("minecraft:block.note_block.chime", 0.4D, 0.9D);
                    }
                    if (k.at(3)) {
                        k.sound("minecraft:block.note_block.chime", 0.4D, 1.3D);
                    }
                    if (k.at(6)) {
                        k.sound("minecraft:block.note_block.chime", 0.4D, 1.7D);
                    }
                } else if (k.at(0)) {
                    k.sound("minecraft:block.lever.click", 0.3D, 1.2D);
                }
            }
        }
    }

    /**
     * Held Moment. With flag {@code mob}: a still grey shell {@code height} tall stands round the frozen mob for its
     * hold, faded in over four ticks and out over six. Without it: a ring of clock ticks on the placed block, as wide as
     * the {@code radius} the freeze reached, and one low bell note.
     */
    static void heldMoment(CueKit k) {
        if (k.flag("mob")) {
            double height = Math.clamp(k.number("height", 1.8D), 0.5D, 4.0D);
            Looks.shell(k, 0, k.anchor().add(0.0D, height * 0.5D, 0.0D), Math.max(0.5D, height * 0.6D), false,
                    0.35D * k.envelope(4, 6), STILL_GREY);
            return;
        }
        if (k.at(0)) {
            double radius = Math.clamp(k.number("radius", 2.0D), 0.5D, 6.0D);
            k.ring(ChronosArt.sprite(k, ChronosArt.RING), k.anchor(), Math.min(1.0D, radius * 0.3D), k.count(12), 0.08D, 0.0D);
            k.ring(k.dust(SkillMaterial.CHRONOS_BRASS, 0.5F), k.anchor(), radius, k.count(16), 0.0D, 0.0D);
            k.sound("minecraft:block.bell.use", 0.5D, 0.6D);
        }
    }
}
