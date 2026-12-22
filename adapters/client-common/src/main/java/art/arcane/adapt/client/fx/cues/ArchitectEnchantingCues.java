package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Enchanting: Grand Library, Enchanted Paving and Inscribed Halls. */
final class ArchitectEnchantingCues {
    static final int LIBRARY_TICKS = 16;
    static final int STREAM_TICKS = 8;
    static final int MAX_STREAMS = 12;
    static final int PAVING_TICKS = 20;
    static final int HALL_TICKS = 30;
    static final int HALL_REACH_TICKS = 12;
    static final int DRIFT_TICKS = 40;
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final double MAX_HALF = 24.0D;

    private ArchitectEnchantingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("grand_library", LIBRARY_TICKS, ArchitectEnchantingCues::grandLibrary);
        cues.cue("enchanted_paving", PAVING_TICKS, ArchitectEnchantingCues::enchantedPaving);
        cues.cue("inscribed_halls", DRIFT_TICKS, ArchitectEnchantingCues::inscribedHalls);
    }

    /**
     * Grand Library at the table. One chalk stream per four counted {@code shelves} (3 to 12) runs in from a ring of
     * {@code radius} at shelf height to the top of the table over eight ticks, then fades. On arrival a violet ink ring
     * closes over the table and one green experience glint per added enchantment ({@code extras}) rises from it.
     */
    static void grandLibrary(CueKit k) {
        int streams = Math.max(3, Math.min(MAX_STREAMS, k.integer("shelves", 12) / 4));
        double radius = Math.max(1.5D, Math.min(MAX_HALF, k.number("radius", 3.0D)));
        int extras = Math.max(0, Math.min(4, k.integer("extras", 1)));
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.0D);
        }
        Vec3 top = new Vec3(0.0D, 0.3D, 0.0D);
        double reach = Shells.ease((k.age() + 1.0D) / STREAM_TICKS);
        double alpha = 0.8D * Math.min(1.0D, (LIBRARY_TICKS - k.age()) / 6.0D);
        for (int stream = 0; stream < streams; stream++) {
            double angle = stream * Math.PI * 2.0D / streams;
            Vec3 from = new Vec3(Math.cos(angle) * radius, 0.4D + (stream % 3) * 0.5D, Math.sin(angle) * radius);
            Vec3 head = from.add(top.subtract(from).multiply(reach));
            Vec3 middle = from.add(head.subtract(from).multiply(0.5D)).add(0.0D, 0.25D, 0.0D);
            MeshArt.taper(k, stream, CHALK, 0.05D, alpha, from, middle, head);
        }
        if (k.at(STREAM_TICKS)) {
            k.ring(k.dust(SkillMaterial.ENCHANTING_INK, 0.6F), k.anchor().add(0.0D, 0.9D, 0.0D), 0.45D, k.count(10), 0.0D, 0.02D);
            for (int extra = 0; extra < extras; extra++) {
                k.point(k.dust(SkillMaterial.ENCHANTING_EXPERIENCE, 0.5F), k.anchor().add(k.gauss(0.2D), 1.0D, k.gauss(0.2D)),
                        new Vec3(0.0D, 0.06D, 0.0D));
            }
        }
    }

    /**
     * Enchanted Paving. Mode {@code lay}: a violet ink rune, a thin diamond, is laid on the placed block's top face and
     * fades in over three ticks and out over twelve, with one stone place. Mode {@code bind}: a chalk band closes round the
     * anvil hand as the book soaks in, with one enchanting table use. Mode {@code step}: a few soul flecks lift from the
     * heels on stepping onto Soul Speed paving, with a soul sand step.
     */
    static void enchantedPaving(CueKit k) {
        String mode = k.args().text("mode", "lay");
        if ("step".equals(mode)) {
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:soul"), k.anchor().add(0.0D, 0.1D, 0.0D), k.count(3), 0.2D, 0.03D);
                k.sound("minecraft:block.soul_sand.step", 0.4D, 1.0D);
            }
            return;
        }
        if ("bind".equals(mode)) {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.0D);
            }
            double close = 0.5D - 0.3D * Shells.ease((k.age() + 1.0D) / 10.0D);
            Vec3[] band = new Vec3[9];
            for (int i = 0; i < band.length; i++) {
                double angle = i * Math.PI * 2.0D / (band.length - 1);
                band[i] = new Vec3(Math.cos(angle) * close, 1.0D, Math.sin(angle) * close);
            }
            MeshArt.taper(k, 0, CHALK, 0.04D, 0.7D * k.envelope(3, 6), band);
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.6D, 1.0D);
        }
        double size = 0.32D;
        MeshArt.taper(k, 0, INK, 0.05D, 0.6D * k.envelope(3, 12), new Vec3(0.0D, 0.02D, -size), new Vec3(size, 0.02D, 0.0D),
                new Vec3(0.0D, 0.02D, size), new Vec3(-size, 0.02D, 0.0D), new Vec3(0.0D, 0.02D, -size));
    }

    /**
     * Inscribed Halls. Mode {@code bind}: four violet ink streams run from the lectern out to the walls, {@code half} the
     * room's size away, over twelve ticks, then a chalk line climbs each wall where its stream lands; everything fades
     * over the last ten ticks, with one enchanting table use. Mode {@code drift}: one slow ink mote near the lectern
     * every ten ticks, no sound.
     */
    static void inscribedHalls(CueKit k) {
        if ("drift".equals(k.args().text("mode", "bind"))) {
            if (k.every(10)) {
                k.point(k.dust(SkillMaterial.ENCHANTING_INK, 0.4F), k.anchor().add(k.gauss(0.4D), k.gauss(0.2D), k.gauss(0.4D)),
                        new Vec3(0.0D, 0.01D, 0.0D));
            }
            return;
        }
        if (k.age() >= HALL_TICKS) {
            return;
        }
        Vec3 half = k.vector("half", new Vec3(4.0D, 2.0D, 4.0D));
        double halfX = Math.max(1.0D, Math.min(MAX_HALF, half.x()));
        double halfY = Math.max(1.0D, Math.min(MAX_HALF, half.y()));
        double halfZ = Math.max(1.0D, Math.min(MAX_HALF, half.z()));
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.0D);
        }
        double reach = Shells.ease((k.age() + 1.0D) / HALL_REACH_TICKS);
        double alpha = 0.8D * Math.min(1.0D, (HALL_TICKS - k.age()) / 10.0D);
        Vec3[] walls = {new Vec3(halfX, 0.0D, 0.0D), new Vec3(-halfX, 0.0D, 0.0D), new Vec3(0.0D, 0.0D, halfZ),
                new Vec3(0.0D, 0.0D, -halfZ)};
        for (int wall = 0; wall < walls.length; wall++) {
            Vec3 head = walls[wall].multiply(reach);
            MeshArt.taper(k, wall, INK, 0.06D, alpha, Vec3.ZERO, head.multiply(0.5D).add(0.0D, 0.15D, 0.0D), head);
            if (k.age() >= HALL_REACH_TICKS) {
                double climb = Shells.ease((k.age() - HALL_REACH_TICKS + 1.0D) / 8.0D) * halfY;
                MeshArt.taper(k, 4 + wall, CHALK, 0.04D, alpha, walls[wall], walls[wall].add(0.0D, climb * 0.5D, 0.0D),
                        walls[wall].add(0.0D, climb, 0.0D));
            }
        }
    }
}
