package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming leading Architect: Hoofed Road's glass rows under the mount, Home Guard's howl and rebuilt layers, and Pack
 * Pen's glass ring. Taming's hide and gold carry the animal's part, Architect's chalk and mortar the glass and stone.
 */
final class TamingArchitectCues {
    private static final int HIDE = SkillMaterial.TAMING_HIDE.packed();
    private static final int GOLD = SkillMaterial.TAMING_GOLD.packed();
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int MORTAR = SkillMaterial.ARCHITECT_MORTAR.packed();
    private static final Id LINE = Shells.texture("line");
    private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
    private static final Id STONE = Id.minecraft("stone");
    private static final Id WOLF = Id.minecraft("wolf");
    private static final Id WOLF_HOWL = Id.minecraft("entity.wolf.howl");
    private static final Id LEAD_TIED = Id.minecraft("block.tripwire.attach");

    private TamingArchitectCues() {
    }

    static void register(CueSet cues) {
        cues.cue("hoofed_road", 10, TamingArchitectCues::hoofedRoad);
        cues.cue("home_guard", 12, TamingArchitectCues::homeGuard);
        cues.cue("pack_pen", 14, TamingArchitectCues::packPen);
    }

    /** A road row set under the hooves, a road block fading, or Road mode switched. */
    static void hoofedRoad(CueKit k) {
        switch (k.args().text("kind", "lay")) {
            case "toggle" -> toggle(k);
            case "fade" -> fade(k);
            default -> lay(k);
        }
    }

    private static void lay(CueKit k) {
        Vec3 along = TamingPairCues.level(k.args().vector("direction", k.heading()));
        int width = Math.max(1, k.integer("width", 1));
        double strength = TamingPairCues.hold(k.age(), 3, 10);
        TradeArt.blueprint(k, 0, k.anchor().add(0.0D, 0.02D, 0.0D), Vec3.UP, 0.5D * width, strength, CHALK);
        double prints = 0.7D * TamingPairCues.hold(k.age(), 2, 8);
        if (prints > 0.0D) {
            Vec3 at = k.anchor().add(0.0D, 0.03D, 0.0D).subtract(along.multiply(0.6D));
            k.mesh(1, TamingPairCues.card(TamingPairCues.PAWS, at, along, 0.3D, 0.24D).tint(HIDE).alpha(prints));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:wax_on"), k.anchor().add(0.0D, 0.05D, 0.0D), 2, 0.3D * width, 0.01D);
            k.sound("minecraft:block.amethyst_block.place", 0.3D, k.flag("climb") ? 1.5D : 1.3D);
        }
    }

    private static void fade(CueKit k) {
        Vec3 top = k.anchor().add(0.0D, 0.45D, 0.0D);
        TradeArt.chipsOut(k, 0, top, Vec3.UP, TINTED_GLASS,
                TradeArt.Chips.settle(3, 0.06D, 0.04D, BrewDrops.floorY(k, top)), k.age(), 10);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:glow"), top, 1, 0.2D, 0.0D);
        }
    }

    private static void toggle(CueKit k) {
        boolean on = k.flag("on");
        Id species = k.id("species", null);
        Vec3 collar = k.anchor().add(0.0D, 1.2D, 0.0D);
        if (k.at(0)) {
            k.scatter(k.brush("xp_glint").tint(on ? SkillMaterial.TAMING_GOLD : SkillMaterial.ARCHITECT_MORTAR), collar, 2, 0.15D, 0.02D);
            k.sound(SpeciesSounds.of(species, SpeciesSounds.Voice.SADDLE).orElse(LEAD_TIED), k.anchor(), 0.5D, on ? 1.2D : 0.9D);
        }
    }

    /** The guard's call when a blast lands near its spot, or one rebuilt layer setting into place. */
    static void homeGuard(CueKit k) {
        if ("howl".equals(k.args().text("kind", "rise"))) {
            howl(k);
        } else {
            rise(k);
        }
    }

    private static void howl(CueKit k) {
        Id species = k.id("species", WOLF);
        double height = k.number("height", 0.85D);
        Vec3 collar = k.anchor().add(0.0D, height * 0.75D, 0.0D);
        double glow = TamingPairCues.hold(k.age(), 4, 12);
        if (glow > 0.0D) {
            k.mesh(0, WorldMeshes.band(LINE, collar, 0.22D, -0.03D, 0.03D).tint(GOLD).alpha(0.7D * glow));
        }
        if (k.at(0)) {
            Id call = WOLF.equals(species) ? WOLF_HOWL : SpeciesSounds.of(species, SpeciesSounds.Voice.ANGRY).orElse(WOLF_HOWL);
            k.sound(call, k.anchor(), 0.8D, 1.0D);
        }
    }

    private static void rise(CueKit k) {
        int count = Math.max(1, k.integer("count", 1));
        Id block = k.id("block", STONE);
        Vec3 floor = k.anchor().add(0.0D, 1.0D, 0.0D);
        double span = Math.min(3.0D, 0.5D + Math.sqrt(count) * 0.35D);
        TradeArt.blueprint(k, 0, floor, Vec3.UP, span, TamingPairCues.hold(k.age(), 4, 12), CHALK);
        TradeArt.chipsOut(k, 1, floor, Vec3.UP, block,
                TradeArt.Chips.settle(Math.min(6, 2 + count / 8), 0.08D, 0.06D, BrewDrops.floorY(k, floor)).tint(MORTAR), k.age(), 10);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:wax_on"), floor, Math.min(4, count), span * 0.5D, 0.01D);
            k.sound("minecraft:block.stone.place", 0.6D, 1.0D);
        }
    }

    /** The ring rising round the penned mob, or one pane cracking away when the pen ends. */
    static void packPen(CueKit k) {
        if ("crack".equals(k.args().text("kind", "rise"))) {
            crack(k);
        } else {
            ring(k);
        }
    }

    private static void ring(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.5D));
        int height = Math.max(1, k.integer("height", 3));
        int blocks = Math.max(1, k.integer("blocks", 24));
        double up = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 5.0D)) * height;
        double fade = TamingPairCues.hold(k.age(), 8, 14);
        if (fade > 0.0D) {
            k.mesh(0, WorldMeshes.band(LINE, k.ground(), radius, 0.0D, up).tint(CHALK).alpha(0.45D * fade));
            k.mesh(1, WorldMeshes.band(LINE, k.ground().add(0.0D, up, 0.0D), radius, -0.04D, 0.04D).tint(HIDE).alpha(0.6D * fade));
        }
        if (k.at(0)) {
            k.ring(k.brush("minecraft:white_ash"), k.ground().add(0.0D, 0.1D, 0.0D), radius, Math.min(16, blocks / height), 0.02D, 0.02D);
        }
        if (k.at(0) || k.at(2) || k.at(4)) {
            k.sound("minecraft:block.glass.place", 0.5D, 0.9D + 0.15D * (k.age() / 2.0D));
        }
    }

    private static void crack(CueKit k) {
        TradeArt.chipsOut(k, 0, k.anchor(), Vec3.UP, TINTED_GLASS,
                TradeArt.Chips.settle(3, 0.08D, 0.05D, BrewDrops.floorY(k, k.anchor())), k.age(), 10);
        if (k.at(0)) {
            k.sound("minecraft:block.glass.break", 0.2D, 1.3D);
        }
    }
}
