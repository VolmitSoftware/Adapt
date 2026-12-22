package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Pickaxe cues drawn in the world: at struck faces, under the feet, in shafts and in emptied ore cells. Chips use the
 * real block's texture; colours come from the skill materials.
 */
final class PickaxeFaceCues {
    private static final Id STONE = Id.minecraft("stone");
    private static final Id STAR = Shells.texture("star");
    private static final int UNTINTED = 0xFFFFFF;
    static final int FRACTURE_TICKS = 12;
    static final int END_RUSH_TICKS = 10;
    static final int CLIMB_TICKS = 10;
    static final int TUNNEL_TICKS = 8;
    static final int SEAM_TICKS = 12;
    private static final int SEAM_BITE = 3;
    static final int SHAFT_CRUMB_TICKS = 10;
    static final int SHAFT_LAND_TICKS = 12;
    static final int ENDER_STOW_TICKS = 10;
    static final int POLISH_TICKS = 14;
    static final int GRIP_BITE_TICKS = 6;
    static final int PIT_SNAP_TICKS = 10;
    static final int ORB_STREAK_TICKS = 6;

    private PickaxeFaceCues() {
    }

    static void register(CueSet cues) {
        cues.cue("fracture", FRACTURE_TICKS, PickaxeFaceCues::fracture);
        cues.cue("end_stone_rush", END_RUSH_TICKS, PickaxeFaceCues::endStoneRush);
        cues.cue("cragbite", CLIMB_TICKS, PickaxeFaceCues::cragbite);
        cues.cue("tunnel_sprint", TUNNEL_TICKS, PickaxeFaceCues::tunnelSprint);
        cues.cue("seam_hook", SEAM_TICKS, PickaxeFaceCues::seamHook);
        cues.cue("shaft_crumb", SHAFT_CRUMB_TICKS, PickaxeFaceCues::shaftCrumb);
        cues.timed("shaft_fall", 80, PickaxeFaceCues::shaftFall);
        cues.cue("shaft_land", SHAFT_LAND_TICKS, PickaxeFaceCues::shaftLand);
        cues.timed("ender_stow", ENDER_STOW_TICKS, PickaxeFaceCues::enderStow);
        cues.cue("polish_glint", POLISH_TICKS, PickaxeFaceCues::polishGlint);
        cues.cue("warm_grip_bite", GRIP_BITE_TICKS, PickaxeFaceCues::warmGripBite);
        cues.cue("pit_snap", PIT_SNAP_TICKS, PickaxeFaceCues::pitSnap);
        cues.cue("orb_streak", ORB_STREAK_TICKS, PickaxeFaceCues::orbStreak);
    }

    /** The face of the block at the anchor that looks back at the miner, from the miner's {@code direction}. */
    static Vec3 face(CueKit k) {
        return k.anchor().subtract(into(k).multiply(0.5D));
    }

    private static Vec3 into(CueKit k) {
        return RiftArt.unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
    }

    /** Obsidian Rush: the surge cracks the struck face and flicks glassy chips; each break throws chips of its own texture. */
    static void fracture(CueKit k) {
        Vec3 into = into(k);
        Vec3 face = face(k);
        Id block = k.id("block", Id.minecraft("obsidian"));
        if (k.flag("surge")) {
            double radius = 0.2D + 0.25D * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 5.0D));
            TradeArt.fracture(k, 0, face, into.multiply(-1.0D), radius, Shells.ease((FRACTURE_TICKS - k.age()) / 6.0D));
            TradeArt.chipsOut(k, 1, face, into.multiply(-1.0D), block, TradeArt.Chips.thrown(3, 0.07D).tint(UNTINTED),
                    k.age(), FRACTURE_TICKS);
            if (k.at(0)) {
                k.sound("minecraft:block.glass.hit", 0.45D, 0.6D);
            }
            return;
        }
        TradeArt.chipsOut(k, 1, face, into.multiply(-1.0D), block, TradeArt.Chips.thrown(6, 0.1D).tint(UNTINTED),
                k.age(), FRACTURE_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:block.glass.break", 0.35D, 0.55D);
        }
    }

    /** End Stone Rush on a new block: pale chips off the face round a small crack where two violet pinpricks glint. */
    static void endStoneRush(CueKit k) {
        Vec3 into = into(k);
        Vec3 face = face(k);
        double radius = 0.18D + 0.1D * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 3.0D));
        if (k.age() <= 8) {
            TradeArt.fracture(k, 0, face, into.multiply(-1.0D), radius, Shells.ease((9.0D - k.age()) / 6.0D));
        }
        TradeArt.chipsOut(k, 1, face, into.multiply(-1.0D), k.id("block", Id.minecraft("end_stone")),
                TradeArt.Chips.thrown(4, 0.09D).tint(UNTINTED), k.age(), END_RUSH_TICKS);
        if (k.during(1, 6)) {
            double glint = Math.min(Shells.ease(k.age() / 1.0D), Shells.ease((7.0D - k.age()) / 3.0D));
            Vec3 across = CueKit.side(into);
            Vec3 up = across.cross(into).normalize();
            k.mesh(6, WorldMeshes.sprite(STAR, face.add(across.multiply(0.09D)).add(up.multiply(0.05D)), 0.025D, 0.025D)
                    .tint(SkillMaterial.RIFT_VIOLET.packed()).alpha(glint));
            k.mesh(7, WorldMeshes.sprite(STAR, face.add(across.multiply(-0.06D)).add(up.multiply(-0.1D)), 0.025D, 0.025D)
                    .tint(SkillMaterial.RIFT_PINPRICK.packed()).alpha(glint));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.stone.hit", 0.4D, 1.5D);
        }
    }

    /** Where a climber at {@code feet} grips the face: hand height, on the face behind the outward {@code normal}. */
    static Vec3 gripPoint(Vec3 feet, Vec3 normal) {
        return feet.add(0.0D, 1.2D, 0.0D).subtract(normal.multiply(0.35D));
    }

    /** Cragbite: each grip bites grit off the face at the pickaxe and lets it fall; the top-out puffs dust at the feet. */
    static void cragbite(CueKit k) {
        Vec3 feet = k.anchor();
        Vec3 normal = RiftArt.unit(CueKit.flat(k.vector("normal", k.look().multiply(-1.0D))), new Vec3(0.0D, 0.0D, -1.0D));
        Vec3 along = CueKit.side(normal);
        if (k.flag("vault")) {
            double puff = 0.5D * k.envelope(1, 6);
            double spread = 0.2D + 0.04D * k.age();
            k.mesh(4, WorldMeshes.card(MeshArt.BAND, feet.add(0.0D, 0.03D, 0.0D), new double[]{spread, spread},
                    new double[]{spread, 0.0D}).axis(Vec3.UP).across(along).tint(SkillMaterial.AGILITY_AIR.packed()).alpha(puff));
            if (k.at(0)) {
                k.ring(k.dust(SkillMaterial.AGILITY_AIR, 0.6F), feet.add(0.0D, 0.05D, 0.0D), 0.3D, 6, 0.03D, 0.01D);
                k.sound("minecraft:entity.player.attack.nodamage", 0.5D, 1.1D);
            }
            return;
        }
        Vec3 grip = gripPoint(feet, normal);
        TradeArt.chipsOut(k, 0, grip, normal.multiply(0.3D).add(0.0D, -1.0D, 0.0D).normalize(), k.id("block", STONE),
                TradeArt.Chips.thrown(3, 0.05D), k.age(), CLIMB_TICKS);
        double scuff = 0.55D * k.envelope(1, 6);
        k.mesh(4, WorldMeshes.card(MeshArt.BAND, grip.add(normal.multiply(0.02D)), new double[]{0.06D, 0.06D},
                new double[]{0.4D, 0.0D}).axis(Vec3.UP).across(along).tint(SkillMaterial.PICKAXE_STONE.packed()).alpha(scuff));
        if (k.at(0)) {
            k.sound("minecraft:block.stone.hit", 0.3D, 1.2D);
        }
    }

    /** Tunnel Sprint: chips of the broken rock spray back past the runner at chest height; air streaks at the feet. */
    static void tunnelSprint(CueKit k) {
        Vec3 cell = k.anchor();
        Vec3 heading = RiftArt.unit(CueKit.flat(k.vector("direction", k.look())), new Vec3(0.0D, 0.0D, 1.0D));
        int count = Math.max(1, Math.min(3, k.integer("count", 1)));
        Vec3 face = cell.subtract(heading.multiply(0.5D));
        TradeArt.chipsOut(k, 0, face, heading.multiply(-1.0D).add(0.0D, 0.3D, 0.0D).normalize(), k.id("block", STONE),
                TradeArt.Chips.thrown(2 + 2 * count, 0.15D), k.age(), TUNNEL_TICKS);
        if (k.at(0)) {
            Vec3 side = CueKit.side(heading);
            Vec3 behind = cell.subtract(heading.multiply(1.5D));
            Vec3 ground = k.groundAt(behind);
            Vec3 feet = (ground == null ? behind.add(0.0D, -0.5D, 0.0D) : ground).add(0.0D, 0.1D, 0.0D);
            for (int lane = -1; lane <= 1; lane += 2) {
                Vec3 from = feet.add(side.multiply(0.2D * lane));
                MeshArt.streak(k, MeshArt.BAND, from, from.subtract(heading.multiply(0.8D)), 0.03D, 4,
                        SkillMaterial.AGILITY_AIR.packed());
            }
            k.sound("minecraft:block.stone.break", 0.6D, Math.min(1.6D, 1.0D + 0.1D * count));
        }
    }

    /** Seam Hook: a taut line of stone chips from the hand to the face, a burst of the struck block, ore flying back. */
    static void seamHook(CueKit k) {
        Vec3 from = k.handPoint(true);
        Vec3 to = k.vector("to", from.add(k.look().multiply(8.0D)));
        Id block = k.id("block", STONE);
        TradeArt.chipTrail(k, 0, from, to, STONE, 4, (k.age() + 1.0D) / 4.0D, 0.1D);
        if (k.during(SEAM_BITE, SEAM_TICKS)) {
            TradeArt.chipsOut(k, 4, to, RiftArt.unit(from.subtract(to), new Vec3(0.0D, 0.0D, -1.0D)), block,
                    TradeArt.Chips.thrown(5, 0.1D), k.age() - SEAM_BITE, SEAM_TICKS - SEAM_BITE);
        }
        if (k.at(SEAM_BITE)) {
            k.sound("minecraft:block.stone.break", 0.6D, 1.1D);
            if (k.flag("ore")) {
                ItemFlight.launch(k, block, to, from, 8, 0.6D, 0.0D);
            }
        }
    }

    /** The floor of the cell Drop Shaft just emptied: the top face of the block under it. */
    static Vec3 cellFloor(Vec3 cellCenter) {
        return cellCenter.add(0.0D, -0.45D, 0.0D);
    }

    /** Drop Shaft: chips of each broken block hop out to the shaft walls and settle on the floor below. */
    static void shaftCrumb(CueKit k) {
        Vec3 floor = cellFloor(k.vector("at", k.anchor().add(0.0D, -0.5D, 0.0D)));
        if (k.firstPersonActor() && k.nearCamera(floor) < 1.0D) {
            return;
        }
        TradeArt.chipsOut(k, 0, floor, null, k.id("block", STONE), TradeArt.Chips.settle(5, 0.035D, 0.1D, floor.y() - 0.05D),
                k.age(), SHAFT_CRUMB_TICKS);
    }

    /** Drop Shaft's fall: thin air streaks run up the shaft walls past the falling miner. */
    static void shaftFall(CueKit k) {
        if (!k.every(2)) {
            return;
        }
        int wall = (k.age() / 2) % 4;
        Vec3 out = CueKit.turn(new Vec3(0.42D, 0.0D, 0.0D), wall * 90.0D + 15.0D * ((k.age() / 8) % 3));
        double rise = 0.2D + 0.6D * ((k.age() * 7) % 10) / 10.0D;
        Vec3 from = k.anchor().add(out).add(0.0D, rise - 0.3D, 0.0D);
        MeshArt.streak(k, MeshArt.BAND, from, from.add(0.0D, 0.6D, 0.0D), 0.025D, 4, SkillMaterial.KINETICS_AIR.packed());
    }

    /** Drop Shaft's landing: a low heave of the floor block and a soft pressure ring at the feet, chips settling. */
    static void shaftLand(CueKit k) {
        Vec3 ground = k.ground();
        Id block = k.id("block", STONE);
        double share = TradeArt.eased(k);
        TradeArt.heave(k, 0, ground, 0.3D + share * 0.7D, 0.35D, 0.12D * Math.sin(share * Math.PI), Looks.strength(k, 2.0D, 5.0D),
                block);
        if (k.age() <= 6) {
            double reach = 0.3D + 0.8D * Shells.ease((k.age() + 1.0D) / 7.0D);
            k.mesh(1, WorldMeshes.disc(MeshArt.RIPPLE, ground.add(0.0D, 0.01D, 0.0D), Math.max(0.05D, reach - 0.2D), reach)
                    .segments(48).tint(SkillMaterial.KINETICS_AIR.packed()).alpha(0.45D * Shells.ease((7.0D - k.age()) / 4.0D)));
        }
        TradeArt.chipsOut(k, 2, ground, null, block, TradeArt.Chips.settle(4, 0.05D, 0.06D, ground.y()), k.age(), SHAFT_LAND_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:block.wool.fall", 0.7D, 0.8D);
        }
    }

    /** How far Deep Pocket Pick's tear is open at {@code age} of a {@code ticks} long stow. */
    static double stowOpen(int age, int ticks) {
        int closeFrom = Math.max(4, ticks - 3);
        if (age < 3) {
            return Shells.ease((age + 1.0D) / 3.0D);
        }
        if (age < closeFrom) {
            return 1.0D;
        }
        return Math.max(0.0D, (ticks - 1.0D - age) / 2.0D);
    }

    /** Deep Pocket Pick: a dark slit opens at the hand side, the overflow flies into it and it pinches shut. */
    static void enderStow(CueKit k) {
        int ticks = Math.max(4, k.integer("ticks", ENDER_STOW_TICKS));
        Vec3 tear = k.anchor();
        Vec3 facing = k.vector("facing", k.look());
        RiftArt.tear(k, tear, facing, 0.45D, 0.18D, stowOpen(k.age(), ticks));
        if (k.during(2, 3) || k.during(6, 7)) {
            Vec3 across = CueKit.side(RiftArt.unit(CueKit.flat(facing), new Vec3(0.0D, 0.0D, 1.0D)));
            Vec3 at = tear.add(across.multiply(k.age() < 6 ? 0.02D : -0.02D)).add(0.0D, k.age() < 6 ? 0.06D : -0.08D, 0.0D);
            k.mesh(5, WorldMeshes.sprite(STAR, at, 0.025D, 0.025D).tint(SkillMaterial.RIFT_PINPRICK.packed())
                    .alpha(k.firstPersonFade(at)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.ender_chest.open", 0.3D, 1.5D);
        }
        if (k.at(Math.max(4, ticks - 3))) {
            k.sound("minecraft:block.ender_chest.close", 0.3D, 1.5D);
        }
    }

    /** Trophy Polish: a pale polish streak sweeps across the dropped trophy, then one glint in its colour sits on it. */
    static void polishGlint(CueKit k) {
        Rgb color = k.color("color", Rgb.of(0xD6C4A1));
        Vec3 drop = k.anchor().add(0.0D, -0.3D, 0.0D);
        Vec3 along = RiftArt.unit(CueKit.flat(k.vector("direction", k.look())), new Vec3(0.0D, 0.0D, 1.0D));
        if (k.during(1, 7)) {
            double slide = (k.age() - 1.0D) / 6.0D;
            Vec3 start = drop.add(along.multiply(-0.45D + 0.4D * slide));
            double alpha = Math.min(Shells.ease(k.age() / 3.0D), Shells.ease((8.0D - k.age()) / 3.0D));
            k.mesh(0, WorldMeshes.card(MeshArt.BAND, start, new double[]{0.03D, 0.03D}, new double[]{0.5D, 0.0D})
                    .axis(along).across(CueKit.side(along)).tint(mix(Rgb.of(UNTINTED), color, 0.4D).packed()).alpha(alpha));
        }
        if (k.during(8, 13)) {
            double glint = Math.min(Shells.ease((k.age() - 7.0D) / 1.0D), Shells.ease((14.0D - k.age()) / 4.0D));
            k.mesh(1, WorldMeshes.sprite(STAR, drop.add(0.0D, 0.15D, 0.0D), 0.1D, 0.1D).tint(color.packed()).alpha(glint));
        }
        if (k.at(9)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.7D);
        }
    }

    /** {@code a} moved {@code share} of the way to {@code b}. */
    static Rgb mix(Rgb a, Rgb b, double share) {
        int[] from = {a.packed() >> 16 & 0xFF, a.packed() >> 8 & 0xFF, a.packed() & 0xFF};
        int[] to = {b.packed() >> 16 & 0xFF, b.packed() >> 8 & 0xFF, b.packed() & 0xFF};
        int packed = 0;
        for (int channel = 0; channel < 3; channel++) {
            packed = packed << 8 | (int) Math.round(from[channel] + (to[channel] - from[channel]) * share);
        }
        return Rgb.of(packed);
    }

    /** Warmed Grip on a stone face: two pale dust flecks shake off the struck face. */
    static void warmGripBite(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        Vec3 into = into(k);
        Vec3 face = face(k);
        Vec3 across = CueKit.side(into);
        Vec3 up = across.cross(into).normalize();
        CueKit.Brush dust = k.dust(SkillMaterial.PICKAXE_STONE, 0.45F);
        for (int fleck = 0; fleck < 2; fleck++) {
            Vec3 at = face.add(across.multiply(k.random().nextDouble() * 0.4D - 0.2D))
                    .add(up.multiply(k.random().nextDouble() * 0.3D - 0.15D));
            k.point(dust, at, into.multiply(-0.01D).add(0.0D, -0.02D, 0.0D));
        }
    }

    /**
     * Pit Trap: the stone floor under the mob cracks round the hole, rim chips fall into it and the trapped mob's
     * blood drips after it.
     */
    static void pitSnap(CueKit k) {
        Vec3 mouth = k.anchor();
        Id block = k.id("block", STONE);
        double hole = mouth.y() - 0.95D;
        double radius = 0.5D + 0.3D * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D));
        TradeArt.fracture(k, 0, mouth.add(0.0D, 0.01D, 0.0D), Vec3.UP, radius, Shells.ease((PIT_SNAP_TICKS - k.age()) / 5.0D));
        TradeArt.chipsOut(k, 1, mouth, null, block, TradeArt.Chips.clods(5, 0.05D, 60.0D, 0.06D, 0.1D, mouth.y(), hole),
                k.age(), PIT_SNAP_TICKS);
        for (int drop = 0; drop < 2; drop++) {
            Vec3 at = pitDrop(mouth, drop, k.age());
            if (at != null) {
                double shrink = at.y() <= hole + 0.031D ? Math.max(0.0D, (PIT_SNAP_TICKS - k.age()) / 3.0D) : 1.0D;
                k.mesh(8 + drop, Shells.sphere(MeshArt.BAND, at, 0.03D * Math.min(1.0D, shrink))
                        .tint(SkillMaterial.HUNTER_BLOOD.packed()).alpha(0.9D));
            }
        }
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("block.stone.break")), mouth, 0.6D, 0.8D);
        }
    }

    /** Where blood drop {@code drop} is at {@code age}: it leaves the mob's shin on tick 2 and falls to the hole's floor. */
    static Vec3 pitDrop(Vec3 mouth, int drop, int age) {
        if (age < 2) {
            return null;
        }
        double t = age - 2.0D;
        double y = Math.max(mouth.y() - 0.95D + 0.03D, mouth.y() + 0.5D - 0.03D * t * t);
        return new Vec3(mouth.x() + (drop == 0 ? 0.12D : -0.1D), y, mouth.z() + (drop == 0 ? 0.05D : -0.08D));
    }

    /** Mending Pact pulling an orb: a thin green streak from where it lay toward the miner's feet. */
    static void orbStreak(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        Vec3 to = k.entity("target");
        Vec3 end = to == null ? k.anchor().add(0.0D, 0.5D, 0.0D) : to.add(0.0D, 0.5D, 0.0D);
        MeshArt.streak(k, MeshArt.BAND, k.anchor().add(0.0D, 0.2D, 0.0D), end, 0.02D, ORB_STREAK_TICKS,
                SkillMaterial.ENCHANTING_EXPERIENCE.packed());
    }
}
