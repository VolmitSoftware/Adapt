package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Trag'Oul pair cues drawn as geometry: Run Them Dry, Bone Rebuke, Ossuary Wall, Blood Masonry and Bone Sentinel. */
final class TragOulPairCuesA {
    private static final Vec3 SHARD = new Vec3(0.03D, 0.03D, 0.10D);
    private static final Vec3 CHIP = new Vec3(0.06D, 0.06D, 0.06D);

    private TragOulPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.cue("run_them_dry", 10, TragOulPairCuesA::runThemDry);
        cues.cue("bone_rebuke", 10, TragOulPairCuesA::boneRebuke);
        cues.cue("ossuary_wall", 16, TragOulPairCuesA::ossuaryWall);
        cues.cue("blood_masonry", 16, TragOulPairCuesA::bloodMasonry);
        cues.timed("sentinel_post", 40, TragOulPairCuesA::sentinelPost);
    }

    // Run Them Dry: a thin dark red streak draws from the struck mob into the runner's chest, or a faint smear of dust
    // marks a footfall above sixty percent of Slipstream's speed.
    static void runThemDry(CueKit k) {
        if (k.integer("hit", 0) == 0) {
            Vec3 ground = k.ground();
            double yaw = k.number("yaw", 0.0D) * Math.PI / 180.0D;
            double alpha = 0.35D * TragOulArt.fade(k.age(), 3, 9);
            k.mesh(0, WorldMeshes.disc(TragOulArt.SPLAT, ground.add(0.0D, 0.02D, 0.0D), 0.0D, 0.12D).turn(yaw)
                    .tint(TragOulArt.BLOOD).alpha(alpha));
            return;
        }
        Vec3 chest = TragOulRowCues.offset(k, k.anchor().add(k.heading()));
        double head = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 3.0D));
        double tail = TragOulArt.clamp((k.age() - 3.0D) / 4.0D);
        double kick = 0.15D * Math.max(0.0D, 1.0D - k.age() / 3.0D);
        TragOulArt.link(k, 0, k.anchor(), chest, head, tail, kick, 0.04D, TragOulArt.BLOOD, 0.9D);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.4D, 0.7D);
            k.sound("minecraft:entity.generic.drink", 0.2D, 0.9D);
        }
    }

    // Bone Rebuke: phase 0 is the dodged arrow bursting into bone beside the runner; phase 1 is the shard landing.
    static void boneRebuke(CueKit k) {
        boolean landing = k.integer("phase", 0) == 1;
        Vec3 toward = TragOulArt.unit(TragOulRowCues.offset(k, k.anchor().add(k.heading())).subtract(k.anchor()), Vec3.UP);
        TragOulArt.pieces(k, 0, k.anchor(), landing ? null : toward, landing ? 3 : 4, FxPiece.FRAGMENT, CHIP,
                TragOulArt.IVORY, landing ? 0.06D : 0.04D, 0.0D, 70.0D, 0, 6, 10, 1.0D);
        if (landing) {
            TragOulArt.pieces(k, 8, k.anchor(), null, 2, FxPiece.SHARD, SHARD, TragOulArt.BLOOD, 0.05D, 0.04D, 60.0D, 0, 5, 9,
                    0.8D);
        }
        if (k.at(0)) {
            if (landing) {
                k.sound("minecraft:item.trident.hit", 0.5D, 1.2D);
            } else {
                k.sound("minecraft:entity.skeleton.hurt", 0.5D, 0.6D);
            }
        }
    }

    // Ossuary Wall: the ground cracks along the line and red dust seeps from each row's seam as the row rises; the second
    // phase is the wall sinking, a puff of white ash from each row, top first.
    static void ossuaryWall(CueKit k) {
        int width = Math.max(1, k.integer("width", 5));
        int height = Math.max(1, k.integer("height", 3));
        int rise = Math.max(1, k.integer("rise", 2));
        boolean alongX = k.integer("axis", 0) == 0;
        Vec3 along = alongX ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 middle = k.ground();
        Vec3 from = middle.subtract(along.multiply(width / 2.0D));
        Vec3 to = middle.add(along.multiply(width / 2.0D));
        if (k.integer("phase", 0) == 1) {
            for (int row = 0; row < height; row++) {
                int start = (height - 1 - row) * 2;
                if (k.at(start)) {
                    k.scatter(k.brush("minecraft:white_ash"), middle.add(0.0D, row + 0.5D, 0.0D), Math.max(4, width), width * 0.4D, 0.02D);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:block.bone_block.break", 0.8D, 0.8D);
            }
            return;
        }
        double alpha = 0.7D * TragOulArt.fade(k.age(), 6, 14) * k.firstPersonFade(middle);
        k.mesh(0, TragOulArt.floorCard(TragOulArt.SPLAT, middle.add(0.0D, 0.02D, 0.0D), alongX ? 0.0D : Math.PI / 2.0D, width, 0.35D)
                .tint(TragOulArt.DARK_BLOOD).alpha(alpha));
        for (int row = 0; row < height; row++) {
            int start = row * rise;
            if (k.age() >= start && k.age() < start + 3) {
                k.line(k.dust(SkillMaterial.TRAGOUL_BLOOD, 0.8F), from.add(0.0D, row + 0.5D, 0.0D), to.add(0.0D, row + 0.5D, 0.0D),
                        Math.max(4, width * 2), Vec3.ZERO);
            }
            if (k.at(start)) {
                k.sound("minecraft:block.bone_block.place", 0.8D, 0.6D + 0.2D * row);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.zombie.attack_wooden_door", 0.4D, 0.5D);
        }
    }

    // Blood Masonry: a blood thread draws from the hand to the spot, a red stain marks the footprint, dust seeps up as
    // the copy rises; the second phase is the copy sinking in white ash.
    static void bloodMasonry(CueKit k) {
        int sizeX = Math.max(1, k.integer("sizeX", 3));
        int sizeZ = Math.max(1, k.integer("sizeZ", 3));
        int rows = Math.max(1, k.integer("rows", 3));
        Vec3 base = k.ground();
        if (k.integer("phase", 0) == 1) {
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:white_ash"), base.add(0.0D, 0.5D, 0.0D), 12, Math.max(sizeX, sizeZ) * 0.4D, 0.02D);
                k.sound("minecraft:block.bone_block.break", 0.8D, 0.8D);
            }
            return;
        }
        Vec3 hand = k.anchor().add(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        double head = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 3.0D));
        double tail = TragOulArt.clamp((k.age() - 3.0D) / 4.0D);
        TragOulArt.link(k, 0, hand, k.anchor(), head, tail, 0.2D, 0.05D, TragOulArt.BLOOD, 0.9D * k.firstPersonFade(hand));
        double alpha = 0.6D * TragOulArt.fade(k.age(), 8, 15);
        k.mesh(1, TragOulArt.laid(TragOulArt.SPLAT, base.add(0.0D, 0.02D, 0.0D), Vec3.UP, new Vec3(0.0D, 0.0D, 1.0D), sizeZ, sizeX / 2.0D)
                .tint(TragOulArt.DARK_BLOOD).alpha(alpha));
        if (k.age() < Math.min(rows, 8)) {
            k.scatter(k.dust(SkillMaterial.TRAGOUL_BLOOD, 0.8F), base.add(0.0D, k.age() + 0.5D, 0.0D), 3, Math.max(sizeX, sizeZ) * 0.35D, 0.02D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.bone_block.place", 0.8D, 0.7D);
            k.sound("minecraft:block.sculk_catalyst.bloom", 0.5D, 0.8D);
        }
    }

    // Bone Sentinel: a faint ring of bone white lies on the ground at the post for as long as the sentinel stands.
    static void sentinelPost(CueKit k) {
        double radius = k.number("radius", 0.7D);
        Vec3 ground = k.ground();
        double alpha = 0.3D * TragOulArt.fade(k.age(), Math.max(1, k.lifetime() - 6), k.lifetime()) * k.firstPersonFade(ground)
                * Math.min(1.0D, (k.age() + 1.0D) / 5.0D);
        k.mesh(0, WorldMeshes.disc(TragOulArt.SOLID, ground.add(0.0D, 0.01D, 0.0D), radius - 0.12D, radius).tint(TragOulArt.IVORY)
                .alpha(alpha));
    }
}
