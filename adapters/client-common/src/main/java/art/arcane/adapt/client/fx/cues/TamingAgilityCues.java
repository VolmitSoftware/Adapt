package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming leading Agility: Quickstep Pack's sidestep and save streak, Ankle Biters' dust kick, trip and pounce, and Pack
 * Line's launch arcs, landings and collar hook. Taming's hide carries the pet's action, Agility's air and leather what
 * the slide or the line does.
 */
final class TamingAgilityCues {
    private static final int HIDE = SkillMaterial.TAMING_HIDE.packed();
    private static final int GOLD = SkillMaterial.TAMING_GOLD.packed();
    private static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    private static final int LEATHER = SkillMaterial.AGILITY_LEATHER.packed();
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id WOOL_STEP = Id.minecraft("block.wool.step");
    private static final Id GRAVEL_STEP = Id.minecraft("block.gravel.step");
    private static final Id WOLF_GROWL = Id.minecraft("entity.wolf.growl");
    private static final Id STREAK = Shells.texture("streak");
    private static final double SAVE_STREAK_BLOCKS = 3.5D;
    private static final double ARC_APEX_SHARE = 0.25D;

    private TamingAgilityCues() {
    }

    static void register(CueSet cues) {
        cues.cue("quickstep", 10, TamingAgilityCues::quickstep);
        cues.cue("ankle_biters", 10, TamingAgilityCues::ankleBiters);
        cues.cue("pack_line", 14, TamingAgilityCues::packLine);
    }

    /** A running pet's dodge leaves paws and two air streaks; a save streaks along the pet's leap toward its owner. */
    static void quickstep(CueKit k) {
        if (k.flag("save")) {
            save(k);
            return;
        }
        Vec3 dodge = k.heading();
        Vec3 across = CueKit.side(dodge);
        Vec3 feet = k.anchor().add(0.0D, 0.04D, 0.0D);
        double paws = 0.8D * TamingPairCues.hold(k.age(), 2, 10);
        if (paws > 0.0D) {
            k.mesh(0, TamingPairCues.card(TamingPairCues.PAWS, feet.subtract(dodge.multiply(0.15D)).add(across.multiply(0.08D)), dodge, 0.22D, 0.18D)
                    .tint(HIDE).alpha(paws));
            k.mesh(1, TamingPairCues.card(TamingPairCues.PAWS, feet.subtract(dodge.multiply(0.35D)).add(across.multiply(-0.08D)), dodge, 0.22D, 0.18D)
                    .tint(HIDE).alpha(paws));
        }
        if (k.age() <= 9) {
            double tail = Shells.ease((k.age() + 1.0D) / 3.0D);
            double fade = TamingPairCues.hold(k.age(), 6, 10);
            for (int lane = 0; lane < 2; lane++) {
                Vec3 start = k.anchor().add(0.0D, lane == 0 ? 0.35D : 0.55D, 0.0D);
                k.mesh(2 + lane, WorldMeshes.ribbon(STREAK, start, new Vec3[]{Vec3.ZERO, dodge.multiply(0.45D * tail),
                                dodge.multiply(0.9D * tail)}, new double[]{0.04D, 0.04D, 0.04D})
                        .fades(0.0D, 0.6D, 1.0D).tint(AIR).alpha(0.5D * fade));
            }
        }
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), feet, dodge.multiply(-1.0D), 30.0D, 3, 0.05D, 0.05D);
            Id species = k.id("species", null);
            k.sound(SpeciesSounds.of(species, SpeciesSounds.Voice.STEP).orElse(WOOL_STEP), k.anchor(), 0.4D, 1.0D);
            k.sound("minecraft:entity.player.attack.nodamage", 0.2D, 1.6D);
        }
    }

    private static void save(CueKit k) {
        Vec3 from = k.anchor().add(0.0D, 0.45D, 0.0D);
        Vec3 span = k.args().vector("target", from.add(k.heading())).subtract(from);
        Vec3 toward = span.lengthSquared() < 1.0E-6D ? k.heading() : span.normalize();
        Vec3 end = from.add(toward.multiply(Math.min(span.length(), SAVE_STREAK_BLOCKS)));
        MotionArt.thrust(k, 0, from, end, 0.1D, 0, 10, AIR);
        MotionArt.thrust(k, 1, from.add(0.0D, 0.15D, 0.0D), end.add(0.0D, 0.15D, 0.0D), 0.06D, 1, 9, AIR);
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.anchor().add(0.0D, 0.04D, 0.0D), toward.multiply(-1.0D), 30.0D, 3, 0.05D, 0.05D);
            k.sound("minecraft:entity.player.attack.nodamage", 0.3D, 1.6D);
        }
    }

    /** The slide's dust, a trip at a creature's feet, and the pet's pounce. */
    static void ankleBiters(CueKit k) {
        String kind = k.args().text("kind", "trip");
        switch (kind) {
            case "kick" -> kick(k);
            case "pounce" -> pounce(k);
            default -> trip(k);
        }
    }

    private static void kick(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 feet = k.anchor().add(0.0D, 0.05D, 0.0D);
        MotionArt.gust(k, 0, k.ground(), 0.2D, 1.0D, 0, 8, LEATHER);
        Vec3 out = heading.multiply(-1.0D).add(0.0D, 0.4D, 0.0D).normalize();
        TradeArt.chipsOut(k, 1, feet, out, k.id("block", DIRT),
                TradeArt.Chips.thrown(4, 0.12D).floor(BrewDrops.floorY(k, feet)), k.age(), 8);
    }

    private static void trip(CueKit k) {
        double height = k.number("height", 1.8D);
        Vec3 feet = k.anchor().add(0.0D, 0.05D, 0.0D);
        MotionArt.impact(k, 0, k.anchor().add(0.0D, height * 0.3D, 0.0D), 0.35D, 0, 6, LEATHER);
        MotionArt.gust(k, 1, k.ground(), 0.15D, 0.9D, 0, 8, AIR);
        TradeArt.chipsOut(k, 2, feet, Vec3.UP, k.id("block", DIRT),
                TradeArt.Chips.thrown(3, 0.1D).floor(BrewDrops.floorY(k, feet)), k.age(), 8);
        if (k.at(0) && k.flag("sound")) {
            k.sound("minecraft:entity.player.attack.knockback", 0.5D, 1.2D);
        }
    }

    private static void pounce(CueKit k) {
        Vec3 along = TamingPairCues.level(k.heading());
        Vec3 across = CueKit.side(along);
        Vec3 feet = k.anchor().add(0.0D, 0.04D, 0.0D);
        double paws = 0.8D * TamingPairCues.hold(k.age(), 2, 10);
        if (paws > 0.0D) {
            k.mesh(0, TamingPairCues.card(TamingPairCues.PAWS, feet.subtract(along.multiply(0.15D)).add(across.multiply(0.08D)), along, 0.22D, 0.18D)
                    .tint(HIDE).alpha(paws));
            k.mesh(1, TamingPairCues.card(TamingPairCues.PAWS, feet.subtract(along.multiply(0.35D)).add(across.multiply(-0.08D)), along, 0.22D, 0.18D)
                    .tint(HIDE).alpha(paws));
        }
        if (k.at(0)) {
            k.scatter(k.brush("xp_glint").tint(SkillMaterial.TAMING_GOLD), k.anchor().add(0.0D, 0.5D, 0.0D), 2, 0.15D, 0.03D);
            Id species = k.id("species", null);
            k.sound(SpeciesSounds.of(species, SpeciesSounds.Voice.ANGRY).orElse(WOLF_GROWL), k.anchor(), 0.5D, 1.0D);
        }
    }

    /** A launched pet's arc, a landing, and the collar line to a hooked pet. */
    static void packLine(CueKit k) {
        String kind = k.args().text("kind", "launch");
        switch (kind) {
            case "land" -> land(k);
            case "anchor" -> anchor(k);
            default -> launch(k);
        }
    }

    private static void launch(CueKit k) {
        Vec3 from = k.anchor().add(0.0D, 0.45D, 0.0D);
        Vec3 span = k.args().vector("target", from.add(k.heading())).subtract(from);
        Vec3 flight = k.heading();
        double reach = Math.min(Math.max(span.length(), 1.0D), 12.0D);
        Vec3 flat = CueKit.flat(span);
        Vec3 along = flat.lengthSquared() < 1.0E-6D ? TamingPairCues.level(flight) : flat.normalize();
        double lift = reach * ARC_APEX_SHARE;
        Vec3[] arc = new Vec3[]{Vec3.ZERO, along.multiply(reach * 0.25D).add(0.0D, lift * 0.75D, 0.0D),
            along.multiply(reach * 0.5D).add(0.0D, lift, 0.0D), along.multiply(reach * 0.75D).add(0.0D, lift * 0.75D, 0.0D)};
        double fade = TamingPairCues.hold(k.age(), 6, 14);
        k.mesh(0, WorldMeshes.ribbon(STREAK, from, arc, new double[]{0.05D, 0.05D, 0.05D, 0.03D})
                .fades(1.0D, 0.7D, 0.0D).tint(AIR).alpha(0.55D * fade));
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.anchor().add(0.0D, 0.04D, 0.0D), Vec3.UP, 35.0D, 3, 0.05D, 0.08D);
            if (k.flag("sound")) {
                k.sound("minecraft:entity.player.attack.nodamage", 0.3D, 1.4D);
            }
        }
    }

    private static void land(CueKit k) {
        Vec3 along = TamingPairCues.level(k.heading());
        MotionArt.gust(k, 0, k.ground(), 0.2D, 1.0D, 0, 8, AIR);
        MotionArt.sweep(k, 1, k.anchor().add(0.0D, 0.5D, 0.0D), along, 0.6D, Math.toRadians(100.0D), 0, 6, AIR);
        if (k.at(0)) {
            Id species = k.id("species", null);
            k.sound(SpeciesSounds.of(species, SpeciesSounds.Voice.ANGRY).orElse(WOLF_GROWL), k.anchor(), 0.4D, 1.0D);
            k.sound(GRAVEL_STEP, k.anchor(), 0.3D, 1.0D);
        }
    }

    private static void anchor(CueKit k) {
        double height = k.number("height", 0.8D);
        Vec3 collar = k.anchor().add(0.0D, height * 0.6D, 0.0D);
        Vec3 span = k.args().vector("target", collar.add(k.heading())).subtract(collar);
        Vec3 sag = new Vec3(0.0D, -Math.min(0.3D, span.length() * 0.05D), 0.0D);
        double fade = TamingPairCues.hold(k.age(), 5, 10);
        k.mesh(0, WorldMeshes.ribbon(STREAK, collar, new Vec3[]{Vec3.ZERO, span.multiply(0.5D).add(sag), span.multiply(0.9D)},
                new double[]{0.04D, 0.04D, 0.03D}).fades(1.0D, 0.8D, 0.2D).tint(GOLD).alpha(0.7D * fade));
        if (k.at(0)) {
            k.scatter(k.brush("xp_glint").tint(SkillMaterial.TAMING_GOLD), collar, 3, 0.1D, 0.03D);
            k.sound("minecraft:item.lead.tied", 0.4D, 1.2D);
        }
    }
}
