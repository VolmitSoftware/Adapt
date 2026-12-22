package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.StealthCues.smoke;

/** Stealth-led mutations: Stealth's smoke, wool and glass carry the action, the partner's material shows the result. */
final class StealthPairCues {
    private static final int LINEN = SkillMaterial.UNARMED_LINEN.packed();
    private static final int WRAP = SkillMaterial.UNARMED_WARM_WHITE.packed();
    private static final int SAND = SkillMaterial.CHRONOS_SAND.packed();
    private static final int GOLD = SkillMaterial.TAMING_GOLD.packed();
    private static final Id FEED = Id.minecraft("hay_block");
    private static final Id WHITE_WOOL = Id.minecraft("white_wool");

    private StealthPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("still_shadows", 1, StealthPairCues::stillRing);
        cues.cue("still_hold", 1, StealthPairCues::stillHold);
        cues.cue("ember_pulse", 1, StealthPairCues::emberPulse);
        cues.cue("sneak_rations", 10, StealthPairCues::rations);
        cues.cue("hidey_hole", 40, StealthPairCues::hideyHole);
        cues.cue("den_meal", 12, StealthPairCues::denMeal);
        cues.cue("decoy_fist", 6, StealthPairCues::decoyFist);
        cues.cue("quiet_recovery", 6, StealthPairCues::quietRecovery);
        cues.cue("lava_snatch", 10, StealthPairCues::lavaSnatch);
        cues.cue("pattern_lift", 10, StealthPairCues::patternLift);
        cues.cue("pattern_refund", 6, StealthPairCues::patternRefund);
    }

    /** Still Shadows, owner only: a faint ring of drifting sand laid on the ground at the field's edge, smoke creeping inside it. */
    static void stillRing(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 4.0D));
        Vec3 floor = k.ground();
        double alpha = k.envelope(6, 0);
        k.mesh(0, WorldMeshes.disc(StealthArt.SAND, floor, radius - 0.175D, radius + 0.175D).segments(48)
                .repeat(Math.max(4, (int) Math.round(radius * 3.0D))).scroll(k.age() * 0.003D, 0.0D).tint(SAND).alpha(0.35D * alpha));
        for (int tongue = 0; tongue < 2; tongue++) {
            double degrees = k.age() * 0.6D + tongue * 180.0D;
            StealthArt.curl(k, 1 + tongue, floor.add(0.0D, 0.1D, 0.0D), radius * 0.7D, degrees, Math.toDegrees(1.2D / (radius * 0.7D)),
                    0.2D, StealthArt.SMOKE, 0.35D * alpha);
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.sand.step"), floor, 0.3D, 0.7D);
        }
    }

    /** Still Shadows, owner only: a fine thread of sand trickling from under each projectile held in the air. */
    static void stillHold(CueKit k) {
        int count = Math.max(0, Math.min(16, k.integer("count", 0)));
        if (!k.every(5)) {
            return;
        }
        CueKit.Brush grain = ChronosArt.sprite(k, ChronosArt.SAND);
        for (int index = 0; index < count; index++) {
            Vec3 at = heldAt(k, index);
            if (at != null) {
                k.point(grain, at.add(0.0D, -0.05D, 0.0D), new Vec3(0.0D, -0.07D, 0.0D));
            }
        }
    }

    /** Where held projectile {@code index} hangs: its entity when this client sees it, else where it was held. */
    static Vec3 heldAt(CueKit k, int index) {
        Vec3 seen = k.entity("p" + index);
        return seen != null ? seen : k.vector("at" + index, null);
    }

    /** Ember Pellet: one ember lifting off the cloud's floor each pulse, soul-blue near soul fire. */
    static void emberPulse(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        double radius = Math.max(0.5D, k.number("radius", 3.5D));
        boolean soul = k.flag("soul");
        CueKit.Brush ember = soul ? k.brush("adapt:ember", "minecraft:soul_fire_flame").tint(SkillMaterial.NETHER_SOUL)
                : k.brush("adapt:ember", "minecraft:flame");
        Vec3 spot = ChronosArt.spoke(k.random().nextDouble() * 360.0D).multiply(radius * 0.7D * k.random().nextDouble());
        k.point(ember, k.ground().add(spot).add(0.0D, 0.1D, 0.0D), new Vec3(0.0D, 0.03D, 0.0D));
    }

    /** Sneak Rations, owner only: a crumb of the ore pops off the broken face and arcs into the hand; a whole point bites. */
    static void rations(CueKit k) {
        Vec3 from = k.vector("from", null);
        if (from == null) {
            return;
        }
        Id ore = k.id("block", Id.minecraft("iron_ore"));
        Vec3 hand = StealthArt.hand(k);
        TradeArt.chipTrail(k, 0, from, hand, ore, 1, Math.min(1.0D, k.age() / 8.0D), 0.0D);
        if (k.at(0)) {
            smoke(k, from, 1);
        }
        if (k.at(8) && k.flag("bite")) {
            k.sound(Id.minecraft("entity.generic.eat"), hand, 0.3D, 1.4D);
        }
    }

    /**
     * Hidey Hole, owner only: stone dust shakes from the hole and a smoke-and-wool sheet drops across its open face, drawn
     * in the world where the server measured the face. In first person only its two side edges draw, and the dust falls
     * at the sides of the opening.
     */
    static void hideyHole(CueKit k) {
        Vec3 face = k.vector("face", null);
        Vec3 normal = CueKit.flat(k.vector("normal", Vec3.ZERO));
        if (face == null || normal.lengthSquared() < 1.0E-6D) {
            return;
        }
        normal = normal.normalize();
        Vec3 across = CueKit.side(normal);
        int age = k.age();
        double fade = k.envelope(1, 8);
        double drop = Shells.ease(Math.min(1.0D, (age + 1.0D) / 6.0D));
        double sway = Math.sin(age * 0.25D) * 0.03D;
        Vec3 sheet = face.add(normal.multiply(sway));
        double top = 0.9D;
        double bottom = 0.9D - 1.8D * drop;
        if (!k.firstPersonActor()) {
            k.mesh(0, WorldMeshes.card(StealthArt.VEIL, sheet, new double[]{0.45D, 0.45D}, new double[]{top, bottom})
                    .axis(Vec3.UP).across(across).scroll(0.0D, -age * 0.01D).tint(StealthCues.SMOKE_SHELL).alpha(0.45D * fade));
            k.mesh(1, WorldMeshes.card(TradeArt.blockTexture(StealthArt.GRAY_WOOL), sheet.add(normal.multiply(0.01D)),
                    new double[]{0.45D, 0.45D}, new double[]{top, bottom}).axis(Vec3.UP).across(across).alpha(0.25D * fade));
        }
        for (int edge = 0; edge < 2; edge++) {
            Vec3 at = sheet.add(across.multiply(edge == 0 ? 0.45D : -0.45D));
            k.mesh(2 + edge, WorldMeshes.card(StealthArt.VEIL, at, new double[]{0.05D, 0.05D}, new double[]{top, bottom})
                    .axis(Vec3.UP).across(across).tint(StealthArt.SMOKE).alpha(0.5D * fade));
        }
        Id wall = k.id("wall", Id.minecraft("stone"));
        Vec3 down = Vec3.UP.multiply(-1.0D);
        double floor = face.y() - 0.88D;
        if (k.firstPersonActor()) {
            // Over the owner the dust would fall through the camera, so it shakes down the two sides of the opening.
            Vec3 lintel = face.add(0.0D, 0.95D, 0.0D);
            StealthArt.pieces(k, 4, lintel.add(across.multiply(0.45D)), down, wall, 3, 0.02D, 0.05D, floor, age, 15);
            StealthArt.pieces(k, 7, lintel.add(across.multiply(-0.45D)), down, wall, 2, 0.02D, 0.05D, floor, age, 15);
        } else {
            Vec3 ceiling = face.subtract(normal.multiply(0.5D)).add(0.0D, 0.95D, 0.0D);
            StealthArt.pieces(k, 4, ceiling, down, wall, 5, 0.02D, 0.05D, floor, age, 15);
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.stone.hit"), face, 0.3D, 0.8D);
            k.sound(Id.minecraft("block.wool.place"), face, 0.3D, 0.75D);
        }
    }

    /**
     * Den Meal, owner only: feed crumbs fall at each healed pet's mouth and a gold glint swells at its flank; the first
     * three pets eat audibly.
     */
    static void denMeal(CueKit k) {
        int count = Math.max(0, Math.min(8, k.integer("count", 0)));
        int age = k.age();
        int heard = 0;
        for (int index = 0; index < count; index++) {
            Vec3 feet = k.entity("p" + index);
            if (feet == null) {
                continue;
            }
            double height = k.number("h" + index, 0.85D);
            double width = k.number("w" + index, 0.6D);
            double yaw = k.number("y" + index, 0.0D);
            Vec3 mouth = mouth(feet, height, width, yaw);
            Vec3 floor = k.groundAt(mouth);
            TradeArt.chipsOut(k, 2 * index, mouth, null, FEED, TradeArt.Chips.thrown(3, 0.015D).size(0.04D, 0.05D)
                    .floor(floor == null ? feet.y() : floor.y()).tint(SkillMaterial.TAMING_HIDE.packed()), age, 12);
            if (age < 6) {
                double swell = 0.1D + 0.05D * Shells.ease((age + 1.0D) / 6.0D);
                k.mesh(2 * index + 1, WorldMeshes.sprite(StealthArt.STAR, flank(feet, height, width, yaw), swell, swell)
                        .tint(GOLD).alpha(0.7D * (1.0D - age / 6.0D)));
            }
            if (k.at(0) && heard < 3) {
                heard++;
                k.sound(Id.minecraft("entity.generic.eat"), mouth, 0.3D, 1.2D);
            }
        }
    }

    /** A pet's mouth: three quarters up its height, half its width plus 0.1 ahead along its yaw (Minecraft degrees). */
    static Vec3 mouth(Vec3 feet, double height, double width, double yaw) {
        return feet.add(forward(yaw).multiply(0.5D * width + 0.1D)).add(0.0D, 0.75D * height, 0.0D);
    }

    /** A pet's right flank at half its height. */
    static Vec3 flank(Vec3 feet, double height, double width, double yaw) {
        Vec3 right = CueKit.side(forward(yaw)).multiply(-1.0D);
        return feet.add(right.multiply(0.5D * width)).add(0.0D, 0.5D * height, 0.0D);
    }

    private static Vec3 forward(double yaw) {
        double radians = Math.toRadians(yaw);
        return new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
    }

    /** Swinging Decoy: the decoy's punch pops a linen impact ring on the attacker facing the decoy, with two cloth flicks. */
    static void decoyFist(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 dir = k.vector("dir", new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 way = dir.lengthSquared() < 1.0E-9D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.normalize();
        int age = k.age();
        if (age < 5) {
            double radius = 0.15D + 0.25D * Shells.ease((age + 1.0D) / 4.0D);
            k.mesh(0, WorldMeshes.disc(MeshArt.BAND, at, radius - 0.03D, radius + 0.03D).axis(way).segments(24).tint(LINEN)
                    .alpha(0.8D * (1.0D - age / 5.0D)));
        }
        for (int flick = 0; flick < 2; flick++) {
            Vec3 out = CueKit.turn(CueKit.flat(way).lengthSquared() < 1.0E-9D ? new Vec3(0.0D, 0.0D, 1.0D) : CueKit.flat(way).normalize(),
                    flick == 0 ? 25.0D : -25.0D);
            Vec3 cloth = at.add(out.multiply(0.1D * Math.min(1.0D, age / 3.0D))).add(0.0D, -0.02D * age * age * 0.25D, 0.0D);
            k.mesh(1 + flick, StealthArt.pane(TradeArt.blockTexture(WHITE_WOOL), cloth, out, 0.06D, 0.03D).tint(WRAP)
                    .turn(age * 0.5D + flick).alpha(1.0D - age / 6.0D));
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.player.attack.strong"), at, 0.45D, 0.9D);
            k.sound(Id.minecraft("block.wool.hit"), at, 0.3D, 0.8D);
        }
    }

    /** Quiet Recovery, owner only: a short linen wrap flicks off the bare fist and falls. */
    static void quietRecovery(CueKit k) {
        Vec3 hand = StealthArt.hand(k);
        int age = k.age();
        Vec3 side = k.handSide(true);
        Vec3 cloth = hand.add(side.multiply(0.03D * age)).add(0.0D, -0.2D * Shells.ease(age / 5.0D), 0.0D);
        k.mesh(0, StealthArt.pane(TradeArt.blockTexture(WHITE_WOOL), cloth, side, 0.09D, 0.03D).tint(LINEN)
                .turn(age * 0.4D).alpha(1.0D - age / 6.0D));
        if (k.at(0)) {
            k.sound(Id.minecraft("block.wool.hit"), hand, 0.25D, 1.1D);
        }
    }

    /** Lava Snatch: where the burning drop was, a small tongue of smoke lifts off the lava and an ember drops back in. */
    static void lavaSnatch(CueKit k) {
        Vec3 at = k.anchor();
        int age = k.age();
        double rise = 0.5D * Shells.ease((age + 1.0D) / 8.0D);
        StealthArt.tongue(k, 0, at, CueKit.turn(new Vec3(0.3D, 1.0D, 0.0D), age * 4.0D), rise, 0.05D, 0.15D,
                StealthCues.SMOKE_FLOOR, 0.6D * (1.0D - age / 10.0D));
        if (k.at(0)) {
            smoke(k, at, 2);
            k.point(k.brush("adapt:ember", "minecraft:lava"), at.add(0.0D, 0.15D, 0.0D), new Vec3(0.0D, -0.02D, 0.0D));
            k.sound(Id.minecraft("block.fire.extinguish"), at, 0.3D, 1.5D);
        }
    }

    /**
     * Stolen Pattern, owner only: a smoked-glass tracing lifts off the struck armour, edged in the armour's own colour,
     * and peels away toward the thief while a thread of smoke curls off the spot.
     */
    static void patternLift(CueKit k) {
        Vec3 at = k.vector("at", null);
        if (at == null) {
            return;
        }
        Vec3 toward = StealthArt.away(k, k.vector("direction", Vec3.ZERO));
        int age = k.age();
        double peel = 0.25D * Shells.ease((age + 1.0D) / 10.0D);
        double fade = age < 4 ? 1.0D : 1.0D - (age - 4.0D) / 6.0D;
        Vec3 card = at.add(toward.multiply(peel)).add(0.0D, 0.05D * peel, 0.0D);
        int edge = AxesArt.flakeColour(k.id("armor", null));
        k.mesh(0, StealthArt.pane(StealthArt.VEIL, card.add(toward.multiply(0.005D)), toward, 0.1D, 0.13D).tint(edge)
                .turn(age * 0.04D).alpha(0.7D * fade));
        k.mesh(1, StealthArt.pane(TradeArt.blockTexture(StealthArt.TINTED_GLASS), card.add(toward.multiply(0.01D)), toward,
                0.085D, 0.115D).tint(SkillMaterial.STEALTH_GLASS.packed()).turn(age * 0.04D).alpha(0.6D * fade));
        StealthArt.tongue(k, 2, at, toward.add(0.0D, 0.6D, 0.0D), 0.2D * Shells.ease((age + 1.0D) / 6.0D), 0.08D, 0.05D,
                StealthArt.SMOKE, 0.4D * fade);
    }

    /** Stolen Pattern's refund: two forge sparks flick off where the saved material leaves for the crafter's hand. */
    static void patternRefund(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        CueKit.Brush spark = k.brush("adapt:forge_spark", "minecraft:crit").tint(SkillMaterial.CRAFTING_SPARK);
        for (int index = 0; index < 2; index++) {
            Vec3 out = ChronosArt.spoke(index * 160.0D + k.random().nextDouble() * 40.0D);
            k.point(spark, k.anchor(), out.multiply(0.05D).add(0.0D, 0.04D, 0.0D));
        }
    }
}
