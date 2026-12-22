package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Unarmed leading Axes: the punch, grab and throw in Unarmed's linen, and what they win in Axes' bark: the cleave arc,
 * the plundered bark coat and the split in the ground.
 */
final class UnarmedAxesCues {
    static final int BARK = SkillMaterial.AXES_BARK.packed();
    static final int KNIFE_TICKS = 8;
    static final int PLUNDER_TICKS = 10;
    static final int CRACK_TICKS = 18;
    /** Ticks the crack takes to run its full length, and the share of its life it stays before fading. */
    private static final int RUN = 5;
    private static final int FLAKES = 4;
    private static final double HIP = 0.9D;
    private static final Id DIRT = Id.minecraft("dirt");

    private UnarmedAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("knife_hand", KNIFE_TICKS, UnarmedAxesCues::knifeHand);
        cues.cue("bark_plunder", PLUNDER_TICKS, UnarmedAxesCues::barkPlunder);
        cues.cue("chopping_block", CRACK_TICKS, UnarmedAxesCues::choppingBlock);
    }

    /**
     * Knife-Hand: a linen dent where the knuckles land and a thin bark crescent swung at hip height from the punch out
     * through the creatures beside it, as wide as the arc reached.
     */
    static void knifeHand(CueKit k) {
        Vec3 feet = k.anchor();
        Vec3 contact = k.vector("contact", feet.add(0.0D, 1.0D, 1.0D));
        Vec3 facing = CueKit.flat(k.vector("direction", contact.subtract(feet)));
        Vec3 ahead = facing.lengthSquared() > 1.0E-6D ? facing.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        double reach = Math.max(1.0D, k.number("reach", 2.0D));
        int struck = Math.max(0, k.integer("struck", 0));
        Vec3 toward = feet.subtract(contact);
        UnarmedArt.dent(k, 0, contact.add(UnarmedArt.unit(toward).multiply(0.05D)), toward, 0.05D, 0.3D, 2, 0.04D,
                UnarmedArt.LINEN, 0.8D * k.firstPersonFade(contact), 5);
        double span = Math.min(160.0D, 70.0D + struck * 12.0D);
        MotionArt.sweep(k, 1, feet.add(0.0D, HIP, 0.0D), Vec3.UP, ahead, reach + 0.5D, span, 0.12D, 0, KNIFE_TICKS, BARK);
        if (k.at(0)) {
            CueKit.Brush chip = k.dust(SkillMaterial.AXES_BARK, 0.6F);
            for (int i = 0; i < Math.min(3, 1 + struck); i++) {
                Vec3 out = CueKit.turn(ahead, (i - 1) * 25.0D);
                k.point(chip, contact, out.multiply(0.06D).add(0.0D, 0.03D, 0.0D));
            }
            k.sound("minecraft:item.axe.strip", 0.4D, 1.2D);
        }
    }

    /**
     * Bark Plunder: a small linen dent on the struck side, then curls of bark peel off it and drift in to the
     * player's chest, where a band of bark, wider for more armor held, wraps the torso and fades.
     */
    static void barkPlunder(CueKit k) {
        Vec3 contact = k.anchor();
        Vec3 chest = k.vector("to", contact.add(0.0D, 0.0D, -1.0D));
        Vec3 path = chest.subtract(contact);
        double gained = Math.max(0.0D, k.number("gained", 1.0D));
        UnarmedArt.dent(k, 0, contact, UnarmedArt.unit(path), 0.04D, 0.22D, 2, 0.03D, UnarmedArt.LINEN, 0.7D, 4);
        Vec3 across = CueKit.side(CueKit.flat(path).lengthSquared() > 1.0E-6D ? CueKit.flat(path).normalize() : new Vec3(0.0D, 0.0D, 1.0D));
        int flakes = Math.max(2, Math.min(FLAKES, (int) Math.ceil(gained * 2.0D)));
        for (int i = 0; i < flakes; i++) {
            int start = i;
            double t = Shells.ease(MotionArt.through(k, start, 6));
            if (k.age() < start || k.age() >= start + 7) {
                continue;
            }
            double sway = Math.sin((i + 1) * 1.7D + t * Math.PI) * 0.15D * (1.0D - t);
            Vec3 at = contact.add(path.multiply(t)).add(across.multiply(sway)).add(0.0D, Math.sin(t * Math.PI) * 0.2D, 0.0D);
            double alpha = 0.85D * (1.0D - Math.max(0.0D, t - 0.8D) / 0.2D) * k.firstPersonFade(at);
            Vec3 tumble = CueKit.turn(across, (k.age() - start) * 40.0D + i * 30.0D);
            k.mesh(1 + i, UnarmedArt.card(at, tumble, Vec3.UP, 0.12D, 0.07D).tint(BARK).alpha(alpha));
        }
        double coat = MotionArt.strength(k, 4, PLUNDER_TICKS - 4, 0.6D);
        if (coat > 0.0D) {
            double thick = Math.min(1.0D, Math.max(0.0D, k.number("held", gained)) / 12.0D);
            UnarmedArt.wrap(k, 1 + FLAKES, chest, Vec3.UP, 0.34D, 0.1D + 0.12D * thick, 2, BARK,
                    (0.35D + 0.3D * thick) * coat * k.firstPersonFade(chest));
        }
        if (k.at(4)) {
            k.sound("minecraft:item.armor.equip_leather", 0.35D, 1.1D);
        }
    }

    /**
     * Chopping Block: a linen dent where the thrown creature lands, then a bark split runs along the ground from it
     * down the throw, kicking up chips of the ground block as its front passes, and fades.
     */
    static void choppingBlock(CueKit k) {
        Vec3 landing = k.ground();
        Vec3 flat = CueKit.flat(k.vector("direction", new Vec3(0.0D, 0.0D, 1.0D)));
        Vec3 along = flat.lengthSquared() > 1.0E-6D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 across = CueKit.side(along);
        double length = Math.max(1.0D, k.number("length", 6.0D));
        double width = Math.max(0.2D, k.number("width", 1.5D));
        Vec3 floor = landing;
        UnarmedArt.dent(k, 0, floor, Vec3.UP, 0.2D, 0.9D, 3, 0.08D, UnarmedArt.LINEN, 0.7D * k.firstPersonFade(floor), 8);
        double run = length * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / RUN));
        double fade = 1.0D - Math.max(0.0D, (k.age() - (CRACK_TICKS - 8.0D)) / 8.0D);
        if (fade > 0.0D) {
            Vec3 middle = floor.add(along.multiply(run * 0.5D));
            k.mesh(1, UnarmedArt.card(middle, along, across, run, width * 0.18D).tint(BARK).alpha(0.85D * fade * k.firstPersonFade(middle)));
            k.mesh(2, UnarmedArt.card(middle, along, across, run, width).tint(BARK).alpha(0.2D * fade * k.firstPersonFade(middle)));
        }
        if (k.age() < RUN) {
            double before = length * Shells.ease(Math.min(1.0D, k.age() / (double) RUN));
            CueKit.Brush ground = k.block(k.id("block", DIRT));
            CueKit.Brush chip = k.dust(SkillMaterial.AXES_BARK, 0.7F);
            for (double step = Math.floor(before) + 1.0D; step <= run; step += 1.0D) {
                Vec3 at = floor.add(along.multiply(step)).add(0.0D, 0.05D, 0.0D);
                k.point(ground, at.add(across.multiply(0.3D)), across.multiply(0.05D).add(0.0D, 0.12D, 0.0D));
                k.point(ground, at.subtract(across.multiply(0.3D)), across.multiply(-0.05D).add(0.0D, 0.12D, 0.0D));
                k.point(chip, at, along.multiply(0.03D).add(0.0D, 0.08D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.explode", 0.3D, 1.4D);
        }
        if (k.at(1)) {
            k.sound("minecraft:item.axe.scrape", 0.8D, 0.8D);
        }
    }
}
