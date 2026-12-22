package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Golemancy: Stonebound, Journeyman Golem and Masonry Plating. */
final class ArchitectGolemancyCues {
    static final int STONEBOUND_TICKS = 16;
    static final int FUSE_TICKS = 10;
    static final int JOURNEYMAN_TICKS = 8;
    static final int PLATING_TICKS = 24;
    static final int OFF_TICKS = 10;
    static final int MAX_PLATES = 8;
    static final double PIECE_HALF = 0.12D;
    static final double PLATE_HALF = 0.14D;
    private static final Id STONE = Id.minecraft("stone");
    private static final Vec3[] MOUNTS = {
            new Vec3(0.0D, 1.5D, 0.75D), new Vec3(0.0D, 1.5D, -0.75D), new Vec3(0.85D, 2.0D, 0.0D), new Vec3(-0.85D, 2.0D, 0.0D),
            new Vec3(0.55D, 1.1D, 0.65D), new Vec3(-0.55D, 1.1D, 0.65D), new Vec3(0.55D, 1.1D, -0.65D), new Vec3(-0.55D, 1.1D, -0.65D)};

    private ArchitectGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("stonebound", STONEBOUND_TICKS, ArchitectGolemancyCues::stonebound);
        cues.cue("journeyman_golem", JOURNEYMAN_TICKS, ArchitectGolemancyCues::journeymanGolem);
        cues.cue("masonry_plating", PLATING_TICKS, ArchitectGolemancyCues::masonryPlating);
    }

    /**
     * Stonebound. A build pulls four pieces of {@code block} in from the corners of the frame over
     * {@value #FUSE_TICKS} ticks while the block's own chips rise into the golem, then the iron golem repair sound. With
     * flag {@code heal} one set of chips lifts off the golem instead.
     */
    static void stonebound(CueKit k) {
        Id block = k.id("block", STONE);
        if (k.flag("heal")) {
            if (k.at(0)) {
                k.scatter(k.block(block), k.anchor().add(0.0D, 0.4D, 0.0D), k.count(10), 0.45D, 0.05D);
                k.sound("minecraft:entity.iron_golem.repair", 0.7D, 1.1D);
            }
            return;
        }
        if (k.at(0)) {
            k.scatter(k.block(block), k.anchor().add(0.0D, 0.6D, 0.0D), k.count(16), 0.5D, 0.05D);
            k.sound("minecraft:block.stone.place", 0.7D, 0.8D);
        }
        if (k.age() <= FUSE_TICKS) {
            double fused = Shells.ease((k.age() + 1.0D) / FUSE_TICKS);
            double fade = Math.min(1.0D, (FUSE_TICKS + 1.0D - k.age()) / 3.0D);
            Id texture = TradeArt.blockTexture(block);
            for (int piece = 0; piece < 4; piece++) {
                double angle = piece * Math.PI / 2.0D + Math.PI / 4.0D;
                double out = 1.2D * (1.0D - fused);
                Vec3 at = k.anchor().add(Math.cos(angle) * out, 0.4D + 0.9D * fused, Math.sin(angle) * out);
                k.mesh(piece, WorldMeshes.lathe(texture, at, new double[]{0.0D, PIECE_HALF, PIECE_HALF, 0.0D},
                        new double[]{PIECE_HALF, PIECE_HALF, -PIECE_HALF, -PIECE_HALF}).segments(4).turn(angle + k.age() * 0.5D).alpha(fade));
            }
            k.ring(k.block(block), k.anchor().add(0.0D, 0.2D + fused, 0.0D), 0.8D * (1.0D - fused) + 0.2D, k.count(6), -0.02D, 0.06D);
        }
        if (k.at(FUSE_TICKS)) {
            k.sound("minecraft:entity.iron_golem.repair", 0.8D, 0.9D);
        }
    }

    /**
     * Journeyman Golem at one set block: a block-textured cube grows into the cell over four ticks and fades, the
     * block's chips jump from it, and its place sound plays once.
     */
    static void journeymanGolem(CueKit k) {
        Id block = k.id("block", STONE);
        Id sound = k.id("sound", Id.minecraft("block.stone.place"));
        if (k.at(0)) {
            k.scatter(k.block(block), k.anchor(), k.count(5), 0.25D, 0.03D);
            k.sound(sound.toString(), 0.7D, 0.9D);
        }
        double grown = Shells.ease((k.age() + 1.0D) / 4.0D);
        double fade = Math.min(1.0D, (JOURNEYMAN_TICKS - k.age()) / 4.0D);
        double half = 0.1D + 0.4D * grown;
        k.mesh(0, WorldMeshes.lathe(TradeArt.blockTexture(block), k.anchor(), new double[]{0.0D, half, half, 0.0D},
                new double[]{half, half, -half, -half}).segments(4).turn(Math.PI / 4.0D).alpha(fade * 0.6D));
    }

    /**
     * Masonry Plating. Worn, up to {@value #MAX_PLATES} small plates with their own block textures sit on the
     * golem's chest, back and shoulders. With flag {@code off} the newest plate flies off and falls over
     * {@value #OFF_TICKS} ticks, with its break chips and the stone break sound.
     */
    static void masonryPlating(CueKit k) {
        int count = Math.min(MAX_PLATES, k.args().integer("count", 0));
        if (k.flag("off")) {
            Id block = k.id("block", STONE);
            if (k.at(0)) {
                k.scatter(k.block(block), k.anchor(), k.count(12), 0.4D, 0.06D);
                k.sound("minecraft:block.stone.break", 0.8D, 1.0D);
            }
            if (k.age() <= OFF_TICKS) {
                double flown = (k.age() + 1.0D) / OFF_TICKS;
                Vec3 at = k.anchor().add(0.7D * flown, 0.3D * Math.sin(Math.PI * flown) - 0.6D * flown * flown, 0.5D * flown);
                k.mesh(0, WorldMeshes.lathe(TradeArt.blockTexture(block), at, new double[]{0.0D, PLATE_HALF, PLATE_HALF, 0.0D},
                        new double[]{PLATE_HALF, PLATE_HALF, -PLATE_HALF, -PLATE_HALF}).segments(4).turn(k.age() * 0.8D)
                        .alpha(Math.min(1.0D, (OFF_TICKS + 1.0D - k.age()) / 3.0D)));
            }
            return;
        }
        if (count == 0) {
            if (k.at(0)) {
                k.scatter(k.block(k.id("block", STONE)), k.anchor(), k.count(6), 0.3D, 0.04D);
                k.sound("minecraft:block.anvil.place", 0.5D, 1.3D);
            }
            return;
        }
        double fade = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 3.0D), Math.min(1.0D, (PLATING_TICKS - k.age()) / 5.0D));
        for (int plate = 0; plate < count; plate++) {
            Id material = k.id("plate" + plate, STONE);
            Vec3 mount = MOUNTS[plate];
            k.mesh(plate, WorldMeshes.lathe(TradeArt.blockTexture(material), k.anchor().add(mount.x(), mount.y(), mount.z()),
                    new double[]{0.0D, PLATE_HALF, PLATE_HALF, 0.0D}, new double[]{PLATE_HALF, PLATE_HALF, -PLATE_HALF, -PLATE_HALF})
                    .segments(4).turn(Math.PI / 4.0D).alpha(fade));
        }
    }
}
