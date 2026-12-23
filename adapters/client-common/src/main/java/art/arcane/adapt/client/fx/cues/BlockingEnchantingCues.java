package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking leading Enchanting: glyphs swirling into the shield as experience stops a spell, a glyph ring carrying the
 * weapon's enchantments from the shield rim to an attacker, and enchantment glint draining off unwoven armor. Slate
 * and glass carry the shield, ink and experience green what enchanting does.
 */
final class BlockingEnchantingCues {
    static final int AEGIS_TICKS = 14;
    static final int RIPOSTE_TICKS = 12;
    static final int UNWEAVE_TICKS = 16;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final int DARK_INK = SkillMaterial.ENCHANTING_DARK_INK.packed();
    private static final int EXPERIENCE = SkillMaterial.ENCHANTING_EXPERIENCE.packed();
    private static final int AEGIS_GLYPHS = 6;
    private static final int AEGIS_SWIRL_END = 6;
    private static final int RIPOSTE_FLIGHT = 5;
    private static final int DRAIN_TICKS = 10;
    private static final double GLYPH_HALF = 0.08D;

    private BlockingEnchantingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("arcane_aegis", AEGIS_TICKS, BlockingEnchantingCues::arcaneAegis);
        cues.cue("runic_riposte", RIPOSTE_TICKS, BlockingEnchantingCues::runicRiposte);
        cues.timed("unweaving_bash", UNWEAVE_TICKS, BlockingEnchantingCues::unweavingBash);
    }

    /**
     * Arcane Aegis, on the blocking player: six glyphs spiral in from the side the hit came from ({@code dir}) and sink
     * into the shield face over six ticks while an ink swirl turns on it, then the face flashes experience green. Green
     * motes, one for every few {@code points} spent, run from the player's waist into the shield. The enchanting table
     * and the shield block sound together as the hit lands. {@code stopped} sizes the swirl.
     */
    static void arcaneAegis(CueKit k) {
        Vec3 facing = BlockingCues.guardFacing(k);
        Vec3 shield = BlockingCues.guardPoint(k, facing);
        double size = Math.min(1.0D, 0.6D + 0.04D * Math.max(0.0D, k.number("stopped", 4.0D)));
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.2D);
            k.sound("minecraft:item.shield.block", 0.8D, 1.0D);
        }
        double fade = k.firstPersonFade(shield);
        GearMeshes.face(k, 0, GearMeshes.SWIRL, INK, shield.add(facing.multiply(0.02D)), facing, 0.08D, 0.42D * size,
                k.age() * 0.45D, 0.6D * k.envelope(1, 6) * fade);
        if (k.age() <= AEGIS_SWIRL_END) {
            double share = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / (AEGIS_SWIRL_END + 1.0D)));
            Vec3 side = CueKit.side(facing);
            for (int i = 0; i < AEGIS_GLYPHS; i++) {
                double angle = i * Math.PI * 2.0D / AEGIS_GLYPHS + share * Math.PI;
                double radius = 0.9D * (1.0D - share) + 0.1D;
                Vec3 at = shield.add(facing.multiply(0.8D * (1.0D - share)))
                        .add(side.multiply(Math.cos(angle) * radius)).add(0.0D, Math.sin(angle) * radius, 0.0D);
                glyph(k, 1 + i, at, facing, INK, (1.0D - 0.5D * share) * fade);
            }
        }
        GearMeshes.glint(k, 7, EXPERIENCE, shield.add(facing.multiply(0.04D)), 0.3D, AEGIS_SWIRL_END, 5);
        int motes = Math.max(1, Math.min(6, k.integer("points", 4) / 4));
        if (k.during(1, AEGIS_SWIRL_END)) {
            Vec3 waist = k.at(0.0D, 0.9D, 0.0D);
            Vec3 toward = shield.subtract(waist).multiply(0.25D);
            for (int i = 0; i < motes && k.every(2); i++) {
                k.point(k.dust(SkillMaterial.ENCHANTING_EXPERIENCE, 0.5F), waist.add(k.gauss(0.15D), k.gauss(0.1D), k.gauss(0.15D)), toward);
            }
        }
    }

    /**
     * Runic Riposte, on the blocking player: an ink glyph ring leaves the shield rim and flies to the attacker's chest
     * along {@code to} in five ticks, turning as it goes, and bursts there in experience green. With {@code fire} a
     * flame flicks up the attacker's front; with {@code gust} a ring of air blows out along {@code to}. A soft thorns
     * hit sounds as the ring leaves.
     */
    static void runicRiposte(CueKit k) {
        Vec3 to = k.vector("to", null);
        Vec3 facing = BlockingCues.unitLevel(to, BlockingCues.guardFacing(k));
        Vec3 shield = BlockingCues.guardPoint(k, facing);
        double reach = to == null ? 2.0D : Math.max(0.6D, CueKit.flat(to).length());
        Vec3 chest = k.at(0.0D, 1.2D, 0.0D).add(facing.multiply(reach));
        if (k.at(0)) {
            k.sound("minecraft:enchant.thorns.hit", 0.5D, 1.2D);
        }
        if (k.age() <= RIPOSTE_FLIGHT) {
            double share = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / (RIPOSTE_FLIGHT + 1.0D)));
            Vec3 at = shield.add(chest.subtract(shield).multiply(share));
            double fade = k.firstPersonFade(at);
            k.mesh(0, WorldMeshes.disc(BlockingCues.EDGE_RING, at, 0.18D, 0.24D).axis(facing).segments(20).turn(k.age() * 0.6D)
                    .tint(INK).alpha(0.85D * fade));
            Vec3 side = CueKit.side(facing);
            for (int i = 0; i < 4; i++) {
                double angle = i * Math.PI / 2.0D + k.age() * 0.6D;
                Vec3 spot = at.add(side.multiply(Math.cos(angle) * 0.21D)).add(0.0D, Math.sin(angle) * 0.21D, 0.0D);
                glyph(k, 1 + i, spot, facing, INK, fade);
            }
        }
        if (k.at(RIPOSTE_FLIGHT)) {
            k.scatter(k.brush("glyph", "minecraft:enchant"), chest, 4, 0.2D, 0.05D);
        }
        GearMeshes.glint(k, 5, EXPERIENCE, chest.subtract(facing.multiply(0.3D)), 0.3D, RIPOSTE_FLIGHT, 4);
        if (k.flag("fire")) {
            double lick = GearMeshes.window(k, RIPOSTE_FLIGHT, 6);
            if (lick >= 0.0D) {
                k.mesh(6, WorldMeshes.card(GearMeshes.FLAME, chest.subtract(facing.multiply(0.35D)).add(0.0D, -0.3D, 0.0D),
                        new double[]{0.15D, 0.1D, 0.0D}, new double[]{0.0D, 0.25D, 0.45D * (1.0D - 0.5D * lick)})
                        .across(CueKit.side(facing)).tint(SkillMaterial.NETHER_EMBER.packed()).alpha(GearMeshes.flare(lick)));
            }
        }
        if (k.flag("gust")) {
            double ring = GearMeshes.window(k, RIPOSTE_FLIGHT, 5);
            if (ring >= 0.0D) {
                double radius = 0.25D + 0.5D * Shells.ease(ring);
                k.mesh(7, WorldMeshes.disc(BlockingCues.EDGE_RING, chest.add(facing.multiply(0.2D + 0.6D * ring)), radius * 0.85D, radius)
                        .axis(facing).segments(24).tint(BlockingCues.GLASS).alpha(0.7D * (1.0D - ring)));
            }
        }
    }

    /**
     * Unweaving Bash, on the bashed creature ({@code height} tall): an experience green sheen over its body thins and
     * shrinks over ten ticks while dark ink motes fall off it, under a low beacon power-down. For the {@code ticks} its
     * armor stays dark, a thin ink ring lies at its feet. With {@code cut} a ring of ink snaps shut round its head, the
     * spell or drink cut off; with {@code unmade} it is a vex that comes apart in a puff and no ring is left.
     */
    static void unweavingBash(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        Vec3 body = k.at(0.0D, height * 0.55D, 0.0D);
        boolean unmade = k.flag("unmade");
        if (k.at(0)) {
            k.sound("minecraft:block.beacon.deactivate", 0.4D, 1.4D);
            if (unmade) {
                k.scatter(k.brush("minecraft:poof"), body, 6, 0.2D, 0.03D);
            }
        }
        if (k.age() < DRAIN_TICKS) {
            double share = k.age() / (double) DRAIN_TICKS;
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, body, height * 0.5D * (1.0D - 0.4D * share), 10, 0.0D, 1.0D).segments(12)
                    .tint(EXPERIENCE).alpha(0.3D * (1.0D - share)));
            if (k.every(2)) {
                k.scatter(k.dust(SkillMaterial.ENCHANTING_DARK_INK, 0.6F), body, 2, height * 0.25D, 0.02D);
            }
        }
        if (k.flag("cut")) {
            double snap = GearMeshes.window(k, 1, 14);
            if (snap >= 0.0D) {
                double radius = 0.6D * (1.0D - 0.6D * Shells.ease(snap));
                k.mesh(1, WorldMeshes.disc(BlockingCues.EDGE_RING, k.at(0.0D, height + 0.2D, 0.0D), radius * 0.7D, radius)
                        .segments(24).tint(DARK_INK).alpha(0.9D * Math.min(1.0D, 2.0D * (1.0D - snap))));
            }
        }
        if (!unmade && k.lifetime() > DRAIN_TICKS) {
            k.mesh(2, WorldMeshes.disc(MeshArt.BAND, k.ground().add(0.0D, 0.03D, 0.0D), 0.45D, 0.52D).segments(24)
                    .tint(DARK_INK).alpha(0.5D * k.envelope(3, 5)));
        }
    }

    private static void glyph(CueKit k, int slot, Vec3 at, Vec3 facing, int tint, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        k.mesh(slot, WorldMeshes.card(GLYPH, at, new double[]{GLYPH_HALF, GLYPH_HALF}, new double[]{GLYPH_HALF, -GLYPH_HALF})
                .across(CueKit.side(BlockingCues.unitLevel(facing, NORTH))).tint(tint).alpha(alpha));
    }
}
