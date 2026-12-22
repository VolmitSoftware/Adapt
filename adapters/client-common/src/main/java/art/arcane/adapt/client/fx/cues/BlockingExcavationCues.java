package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking leading Excavation: the ground rolling out in a wave, the shield-led tunnel ram and the clod flung at a
 * parried attacker. Soil carries the earth, slate and glass the shield.
 */
final class BlockingExcavationCues {
    static final int SWELL_TICKS = 26;
    static final int RAM_TICKS = 30;
    static final int MUD_TICKS = 14;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final int CRESTS = 5;
    private static final int CHIP_STEP = 5;
    private static final int CHIP_STEPS = 4;
    private static final int HIT_TICKS = 8;
    private static final int POP_CHIPS = 3;
    private static final int POP_COLUMNS = 8;

    private BlockingExcavationCues() {
    }

    static void register(CueSet cues) {
        cues.cue("ground_swell", SWELL_TICKS, BlockingExcavationCues::groundSwell);
        cues.cue("turf_ram", RAM_TICKS, BlockingExcavationCues::turfRam);
        cues.cue("mudslide", MUD_TICKS, BlockingExcavationCues::mudslide);
    }

    /**
     * Ground Swell. A crest of soil rolls out along the cone: five mounds of the ground's own texture ride its front with
     * a second, lower row behind, cracks run under the middle, and chips hop off the crest every few ticks. A deep
     * rooted-dirt grind and a gravel crunch sound once as it starts.
     */
    static void groundSwell(CueKit k) {
        Vec3 dir = unit(k.vector("direction", null));
        Vec3 side = CueKit.side(dir);
        Id block = k.id("block", DIRT);
        double length = Math.max(1.0D, k.number("length", 7.0D));
        double spread = Math.max(0.0D, k.number("spread", 0.45D));
        int ticks = Math.max(1, k.integer("ticks", 20));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 1.0D, 0.6D);
            k.sound("minecraft:block.gravel.break", 0.8D, 0.5D);
        }
        double run = Math.min(1.0D, (k.age() + 1.0D) / ticks);
        double front = length * run;
        double fade = k.envelope(2, 6);
        for (int row = 0; row < 2; row++) {
            double along = row == 0 ? front : front * 0.55D;
            double height = row == 0 ? 0.42D : 0.26D;
            for (int crest = 0; crest < CRESTS; crest++) {
                double across = ((crest - (CRESTS - 1) / 2.0D) / ((CRESTS - 1) / 2.0D)) * along * spread;
                Vec3 at = ground.add(dir.multiply(along)).add(side.multiply(across));
                Vec3 floor = k.groundAt(at.add(0.0D, 1.0D, 0.0D));
                Vec3 base = floor != null ? floor : at;
                TradeArt.heave(k, row * CRESTS + crest, base, 0.6D, 0.5D, height, fade * k.firstPersonFade(base), block);
            }
        }
        TradeArt.fracture(k, 10, ground.add(dir.multiply(front)), 0.8D + front * spread, 0.6D * fade);
        for (int step = 0; step < CHIP_STEPS; step++) {
            int thrown = step * CHIP_STEP;
            double reached = length * Math.min(1.0D, (thrown + 1.0D) / ticks);
            if (k.age() < thrown || reached <= 0.0D) {
                continue;
            }
            for (int crest = 0; crest < CRESTS; crest++) {
                double across = ((crest - (CRESTS - 1) / 2.0D) / ((CRESTS - 1) / 2.0D)) * reached * spread;
                Vec3 at = ground.add(dir.multiply(reached)).add(side.multiply(across)).add(0.0D, 0.15D, 0.0D);
                TradeArt.chipsOut(k, 20 + (step * CRESTS + crest) * 2, at, Vec3.UP, block,
                        TradeArt.Chips.settle(2, 0.06D, 0.16D, ground.y()), k.age() - thrown, 10);
            }
        }
        if (k.every(3) && run < 1.0D) {
            k.scatter(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.5F), ground.add(dir.multiply(front)).add(0.0D, 0.3D, 0.0D), 3,
                    0.5D + front * spread * 0.5D, 0.02D);
        }
    }

    /**
     * Turf Ram. The soft face in front cracks for the windup, fading in over three ticks. Then the ground pops open one
     * column after another just ahead of a slate and glass shield rim, each pop throwing soil, with one rooted-dirt
     * break (mud for mud and clay). A creature struck (flag {@code hit}) takes a shield clang and a spray of soil to
     * the side.
     */
    static void turfRam(CueKit k) {
        Vec3 dir = unit(k.vector("direction", null));
        Id block = k.id("block", DIRT);
        if (k.flag("hit")) {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.8D, 0.9D);
            }
            if (k.age() < HIT_TICKS) {
                TradeArt.chipsOut(k, 0, k.at(0.0D, 1.0D, 0.0D), dir.add(0.0D, 0.4D, 0.0D), block, TradeArt.Chips.thrown(5, 0.18D),
                        k.age(), HIT_TICKS);
            }
            return;
        }
        int windup = Math.max(1, k.integer("windup", 4));
        int drive = Math.max(1, k.integer("ticks", 12));
        int length = Math.max(1, k.integer("length", 4));
        Vec3 ground = k.ground();
        Vec3 body = k.at(0.0D, 1.0D, 0.0D);
        if (k.age() < windup + 2) {
            double crack = Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * Math.min(1.0D, (windup + 2.0D - k.age()) / 2.0D);
            Vec3 face = body.add(dir.multiply(1.0D));
            TradeArt.fracture(k, 0, face, dir.multiply(-1.0D), 1.0D, crack * k.firstPersonFade(face));
        }
        if (k.at(windup)) {
            boolean wet = block.path().contains("mud") || block.path().contains("clay");
            k.sound(wet ? "minecraft:block.mud.break" : "minecraft:block.rooted_dirt.break", 1.0D, 0.8D);
        }
        int columns = Math.min(length, POP_COLUMNS);
        for (int column = 0; column < columns; column++) {
            int pop = windup + (int) Math.round(column * (double) drive / columns);
            if (k.age() < pop) {
                continue;
            }
            Vec3 at = body.add(dir.multiply(1.0D + column * (double) length / columns)).add(0.0D, -0.2D, 0.0D);
            TradeArt.chipsOut(k, 4 + column * POP_CHIPS, at, dir.add(0.0D, 0.5D, 0.0D), block,
                    TradeArt.Chips.thrown(POP_CHIPS, 0.14D).floor(ground.y()), k.age() - pop, 10);
        }
        int driven = k.age() - windup;
        if (driven >= 0 && driven <= drive) {
            double reached = length * (driven / (double) drive);
            double own = k.firstPersonActor() ? 0.5D : 1.0D;
            Vec3 rim = body.add(dir.multiply(reached + 0.6D));
            double middle = TradeArt.angle(dir);
            k.mesh(40, WorldMeshes.arcBand(MeshArt.BAND, rim, 0.5D, -0.5D, 0.5D, middle - 0.6D, middle + 0.6D).segments(10)
                    .tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.6D * own * k.envelope(2, 3)));
            k.mesh(41, WorldMeshes.arcBand(MeshArt.BAND, rim, 0.46D, -0.4D, 0.4D, middle - 0.5D, middle + 0.5D).segments(10)
                    .tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(0.4D * own * k.envelope(2, 3)));
        }
    }

    /**
     * Mudslide, on the struck attacker. A clod of the ground bursts on its face: soil flies back along the parry, a
     * low mound of the same ground splashes at its feet and dust of the soil hangs a moment, under one mud break.
     */
    static void mudslide(CueKit k) {
        Vec3 dir = unit(k.vector("direction", null));
        Id block = k.id("block", DIRT);
        Vec3 face = k.at(0.0D, 1.5D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.mud.break", 0.9D, 0.9D);
            k.scatter(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.6F), face, 4, 0.3D, 0.03D);
        }
        TradeArt.chipsOut(k, 0, face, dir.add(0.0D, 0.3D, 0.0D), block, TradeArt.Chips.thrown(6, 0.2D), k.age(), MUD_TICKS);
        Vec3 ground = k.ground();
        TradeArt.heave(k, 8, ground, 0.55D, 0.4D, 0.12D * Math.sin(Math.min(1.0D, (k.age() + 1.0D) / 6.0D) * Math.PI)
                + 0.02D, k.envelope(1, 6), block);
    }

    private static Vec3 unit(Vec3 vector) {
        Vec3 flat = CueKit.flat(vector == null ? NORTH : vector);
        return flat.lengthSquared() < 1.0E-6D ? NORTH : flat.normalize();
    }
}
