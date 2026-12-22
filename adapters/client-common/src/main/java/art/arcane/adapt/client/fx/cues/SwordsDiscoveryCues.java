package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the Swords and Discovery pair: the written page of Learned Weakness, the amber ring of Delver and the
 * ripple of Duel Notes. Steel and gold are the sword's; brass and the pale blue glint are Discovery's.
 */
final class SwordsDiscoveryCues {
    private static final int STEEL = SkillMaterial.SWORDS_STEEL.packed();
    private static final int BRASS = SkillMaterial.DISCOVERY_BRASS.packed();
    private static final int GLINT = SkillMaterial.DISCOVERY_GLINT.packed();
    private static final Rgb PAGE = SkillMaterial.AGILITY_AIR;
    private static final double PAGE_HALF = 0.1D;

    private SwordsDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("learned_weakness", 10, SwordsDiscoveryCues::learnedWeakness);
        cues.cue("delver", 12, SwordsDiscoveryCues::delver);
        cues.cue("duel_notes", 14, SwordsDiscoveryCues::duelNotes);
    }

    /**
     * Learned Weakness: a small written page lifts off the wound and fades, white enchant glyphs turn round it, steel
     * crit stars fly out of the cut and the vanilla crit sound plays; a hit that also ignores armor sends a thin steel
     * ring across the ground under the foe.
     */
    static void learnedWeakness(CueKit k) {
        Vec3 at = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.5D, 1.1D);
            for (int index = 0; index < 5; index++) {
                double angle = index * Math.PI * 2.0D / 5.0D;
                k.point(k.brush("adapt:swords/glint", "minecraft:crit").tint(SkillMaterial.SWORDS_STEEL), at,
                        new Vec3(Math.cos(angle) * 0.12D, 0.05D, Math.sin(angle) * 0.12D));
            }
        }
        if (k.during(0, 7)) {
            double share = (k.age() + 1.0D) / 8.0D;
            double fade = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 3.0D), Math.max(0.0D, (8.0D - k.age()) / 5.0D));
            Vec3 page = at.add(0.0D, 0.15D + 0.4D * share, 0.0D);
            Vec3 across = CueKit.side(CueKit.flat(k.heading()));
            k.mesh(0, WorldMeshes.card(SwordsPairCues.GLYPH, page, new double[]{PAGE_HALF, PAGE_HALF}, new double[]{PAGE_HALF, -PAGE_HALF})
                    .axis(Vec3.UP).across(across).tint(BRASS).alpha(0.85D * fade));
            for (int index = 0; index < 3; index++) {
                double angle = index * 2.1D + 0.6D * k.age();
                k.point(k.brush("adapt:swords/glint", "minecraft:enchant").tint(PAGE),
                        page.add(Math.cos(angle) * 0.22D, 0.0D, Math.sin(angle) * 0.22D), Vec3.ZERO);
            }
        }
        if (k.flag("pierce")) {
            GearMeshes.shock(k, 1, GearMeshes.STRAND, STEEL, at.add(0.0D, -0.9D, 0.0D), 0.15D, 0.6D, 1, 6);
        }
    }

    /**
     * Delver: on entering a structure a brass ring opens on the ground round the wielder and a paler ring follows it
     * out, with a few glints lifting off the floor and a soft resonant chime.
     */
    static void delver(CueKit k) {
        Vec3 ground = k.anchor();
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, BRASS, ground, 0.3D, 1.8D, 0, 10);
        GearMeshes.shock(k, 1, GearMeshes.STRAND, GLINT, ground.add(0.0D, 0.03D, 0.0D), 0.3D, 1.4D, 2, 9);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.4D, 1.2D);
        }
        if (k.during(2, 8)) {
            double angle = k.age() * 1.9D;
            k.point(k.brush("adapt:swords/glint", "minecraft:glow").tint(SkillMaterial.DISCOVERY_GLINT),
                    ground.add(Math.cos(angle) * 0.9D, 0.1D, Math.sin(angle) * 0.9D), new Vec3(0.0D, 0.05D, 0.0D));
        }
    }

    /**
     * Duel Notes: seen only by its owner. A pale blue ripple spreads along the ground from the struck creature to each
     * member of its kind, a thin line of ink runs between them and the outline lights; the struck creature turns a page
     * and each member answers with a soft amethyst chime.
     */
    static void duelNotes(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        Vec3 at = k.anchor();
        Vec3 from = k.vector("from", at);
        boolean origin = k.flag("origin");
        double distance = at.subtract(from).length();
        int delay = origin ? 0 : (int) Math.min(6.0D, distance * 0.3D);
        Vec3 ground = at.add(0.0D, -0.8D, 0.0D);
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, GLINT, ground, 0.2D, origin ? 1.4D : 0.9D, delay, 8);
        if (!origin) {
            double grow = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
            double fade = Math.min(1.0D, Math.max(0.0D, (12.0D - k.age()) / 6.0D));
            Vec3 start = from.add(0.0D, 0.9D, 0.0D);
            Vec3 end = start.add(at.subtract(start).multiply(grow));
            GearMeshes.strand(k, 1, GearMeshes.STRAND, GLINT, start, end, 0.04D, 0.7D * fade, 0.0D);
        }
        if (k.at(delay)) {
            k.sound(origin ? "minecraft:item.book.page_turn" : "minecraft:block.amethyst_block.chime", origin ? 0.5D : 0.35D,
                    origin ? 1.2D : 1.6D);
        }
    }
}
