package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Excavation: Sapper's Throw, Uproot and Riven Earth. The axe draws the
 * action in bark and steel; Excavation's soil carries the result.
 */
final class AxesExcavationCues {
    static final int BURST_TICKS = 8;
    static final int ERUPT_TICKS = 24;
    private static final int SOIL = SkillMaterial.EXCAVATION_SOIL.packed();
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Vec3 HANDLE = new Vec3(0.0625D, 0.0625D, 0.375D);
    private static final Vec3 HEAD = new Vec3(0.0625D, 0.1875D, 0.1875D);
    private static final double BORE_SEGMENT = 1.5D;
    private static final double FISSURE_SPEED = 1.5D;
    private static final double FISSURE_SEGMENT = 1.5D;
    private static final int MAX_SEGMENTS = 14;
    private static final int CRACK_SLOTS = 16;

    private AxesExcavationCues() {
    }

    static void register(CueSet cues) {
        cues.timed("sappers_throw", ERUPT_TICKS, AxesExcavationCues::sappersThrow);
        cues.timed("uproot", 20, AxesExcavationCues::uproot);
        cues.timed("riven_earth", 20, AxesExcavationCues::rivenEarth);
    }

    private static Vec3 level(Vec3 heading, Vec3 fallback) {
        Vec3 flat = new Vec3(heading.x(), 0.0D, heading.z());
        return flat.length() < 1.0E-6D ? fallback : flat.normalize();
    }

    private static void axe(CueKit k, int slot, Vec3 at, double spin, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        Quat turn = Quat.axisAngle(1.0F, 0.0F, 0.0F, (float) spin);
        Vec3 offset = new Vec3(0.0D, -0.19D * Math.sin(spin), 0.19D * Math.cos(spin));
        k.mesh(slot, WorldMeshes.piece(at, FxPiece.STRUT, new Transform(Vec3.ZERO, turn, HANDLE, Quat.IDENTITY))
                .tint(AxesArt.BARK).alpha(alpha));
        k.mesh(slot + 1, WorldMeshes.piece(at, FxPiece.PLATE, new Transform(offset, turn, HEAD, Quat.IDENTITY))
                .tint(AxesArt.STEEL).alpha(alpha));
    }

    /**
     * Sapper's Throw. While boring: a line of cracked soil races along the ground over the tunnel with soil chips and a
     * gravel crunch at its head. With flag {@code erupt}: the axe bursts out of the dirt spinning while a ring of clods
     * arcs outward, then it flies home to {@code to}.
     */
    static void sappersThrow(CueKit k) {
        if (k.flag("erupt")) {
            erupt(k);
            return;
        }
        Vec3 heading = level(k.vector("direction", k.heading()), level(k.heading(), Vec3.UP));
        int length = Math.max(1, Math.min(32, k.integer("length", 8)));
        int run = Math.max(2, k.integer("ticks", length / 2 + 2) - 2);
        Id block = k.id("block", DIRT);
        Vec3 ground = k.ground();
        double head = length * Math.min(1.0D, (k.age() + 1.0D) / run);
        double fade = k.envelope(3, 6);
        Vec3 across = new Vec3(-heading.z(), 0.0D, heading.x());
        AxesArt.strip(k, 0, ground.add(heading.multiply(head * 0.5D)), heading, across, head, 0.9D, SOIL, 0.45D * fade);
        int shown = Math.min(CRACK_SLOTS, (int) Math.ceil(head / BORE_SEGMENT));
        for (int index = 0; index < shown; index++) {
            TradeArt.fracture(k, 1 + index, ground.add(heading.multiply((index + 0.5D) * BORE_SEGMENT)), 0.6D, fade);
        }
        Vec3 tip = ground.add(heading.multiply(head)).add(0.0D, 0.1D, 0.0D);
        if (k.age() <= run) {
            k.scatter(k.block(block), tip, 3, 0.25D, 0.08D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.8D);
        }
        if (k.age() <= run && k.every(3)) {
            k.sound("minecraft:block.gravel.break", 0.5D, 0.8D + 0.05D * (k.age() % 4));
        }
    }

    private static void erupt(CueKit k) {
        int clods = Math.max(0, Math.min(12, k.integer("clods", 0)));
        int flight = Math.max(2, k.integer("ticks", 8));
        Id block = k.id("block", DIRT);
        Vec3 at = k.anchor();
        Vec3 home = k.vector("to", at.add(0.0D, 1.0D, 0.0D));
        Vec3 floor = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 1.0D, 0.6D);
            k.sound("minecraft:block.gravel.break", 0.8D, 0.7D);
            k.scatter(k.block(block), at.add(0.0D, 0.2D, 0.0D), clods > 0 ? 14 : 6, 0.35D, 0.12D);
        }
        TradeArt.heaveRun(k, 0, floor, 0.2D, 1.4D, 0.3D, 0, BURST_TICKS - 1, block);
        if (clods > 0) {
            TradeArt.chipsOut(k, 2, at.add(0.0D, 0.2D, 0.0D), null, block, TradeArt.Chips.settle(clods, 0.22D, 0.28D, floor.y()),
                    k.age(), BURST_TICKS + 8);
        }
        double spin = k.age() * 0.9D;
        if (k.age() < BURST_TICKS) {
            double t = (k.age() + 1.0D) / BURST_TICKS;
            axe(k, 20, at.add(0.0D, 0.3D + Math.sin(Math.PI * t) * 1.3D, 0.0D), spin, 1.0D);
        } else if (k.age() < BURST_TICKS + flight) {
            double t = (k.age() - BURST_TICKS + 1.0D) / flight;
            axe(k, 20, AxesPairCues.hop(at.add(0.0D, 0.3D, 0.0D), home, Math.min(1.0D, t), 0.6D), spin, 1.0D);
        }
        if (k.at(BURST_TICKS + flight - 1)) {
            k.sound("minecraft:item.trident.return", 0.6D, 1.2D);
        }
    }

    /**
     * Uproot. A ring of the block under the creature heaves up round its feet and crumbles in over it, holds for the
     * length of the pin, then settles; soil chips fall into the ring as it closes.
     */
    static void uproot(CueKit k) {
        Id block = k.id("block", DIRT);
        double width = Math.max(0.5D, k.number("width", 0.6D));
        Vec3 ground = k.ground();
        double strength = k.envelope(4, 6);
        double rise = Math.min(1.0D, (k.age() + 1.0D) / 4.0D);
        TradeArt.heave(k, 0, ground, width * 0.9D + 0.25D, 0.35D, 0.32D * rise, strength, block);
        if (k.age() < 10) {
            TradeArt.chipsOut(k, 1, ground.add(0.0D, 0.6D, 0.0D), null, block, TradeArt.Chips.settle(5, 0.05D, 0.0D, ground.y()),
                    k.age(), 12);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.7D);
            k.ring(k.block(block), ground.add(0.0D, 0.1D, 0.0D), width * 0.9D, 10, 0.05D, 0.1D);
        }
    }

    /**
     * Riven Earth. A running crack of raised dirt races out along the line at the fissure's speed, each patch heaving up
     * as the head passes it and settling after; dust puffs at the head, gravel breaks in sequence and a heavy thud lands
     * where it ends.
     */
    static void rivenEarth(CueKit k) {
        Vec3 heading = level(k.vector("direction", k.heading()), level(k.heading(), Vec3.UP));
        int length = Math.max(1, Math.min(32, k.integer("length", 10)));
        Id block = k.id("block", DIRT);
        Vec3 ground = k.ground();
        double head = Math.min(length, (k.age() + 1.0D) * FISSURE_SPEED);
        int segments = Math.min(MAX_SEGMENTS, (int) Math.ceil(length / FISSURE_SEGMENT));
        double settle = k.envelope(3, 8);
        for (int index = 0; index < segments; index++) {
            double reached = (index + 0.5D) * FISSURE_SEGMENT;
            if (reached > head) {
                break;
            }
            int since = k.age() - (int) Math.floor(reached / FISSURE_SPEED);
            double lift = Math.min(1.0D, (since + 1.0D) / 2.0D) * Math.max(0.0D, 1.0D - Math.max(0, since - 6) / 8.0D);
            Vec3 at = ground.add(heading.multiply(reached));
            TradeArt.heave(k, index, at, 0.75D, 0.5D, 0.4D * lift, Math.min(1.0D, lift * 2.0D) * settle, block);
            TradeArt.fracture(k, CRACK_SLOTS + index, at, 0.7D, settle);
        }
        Vec3 tip = ground.add(heading.multiply(head)).add(0.0D, 0.15D, 0.0D);
        if (head < length || k.age() * FISSURE_SPEED < length + FISSURE_SPEED) {
            k.scatter(k.block(block), tip, 4, 0.3D, 0.06D);
            k.scatter(k.brush("minecraft:cloud"), tip, 1, 0.25D, 0.02D);
        }
        if (k.every(2) && head < length) {
            k.sound("minecraft:block.gravel.break", 0.7D, 0.7D + 0.04D * (k.age() % 5));
        }
        int endTick = (int) Math.ceil(length / FISSURE_SPEED) - 1;
        if (k.at(endTick)) {
            k.sound("minecraft:entity.generic.big_fall", 0.9D, 0.6D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.7D);
        }
    }
}
