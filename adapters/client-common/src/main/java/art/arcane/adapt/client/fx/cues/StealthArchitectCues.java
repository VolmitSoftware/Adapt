package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Stealth leading Architect: smoke carries the action, Architect's chalk and mortar mark the result. Smoke Cage's chalk
 * ring and the smoke pressed inside it; Knockout Brick's burst block and circling dust stars; Vanishing Wall's row clicks
 * and the smoke curling over its top edge.
 */
final class StealthArchitectCues {
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int MORTAR = SkillMaterial.ARCHITECT_MORTAR.packed();
    private static final Id STONE = Id.minecraft("stone");
    private static final int CHIP_TICKS = 14;
    private static final int STARS = 3;
    private static final int SEAM_TICKS = 5;
    private static final int WALL_TICKS = 16;

    private StealthArchitectCues() {
    }

    static void register(CueSet cues) {
        cues.timed("smoke_cage", 80, StealthArchitectCues::smokeCage);
        cues.timed("knockout_brick", 40, StealthArchitectCues::knockoutBrick);
        cues.cue("vanishing_wall", WALL_TICKS, StealthArchitectCues::vanishingWall);
    }

    /**
     * Smoke Cage: a chalk line runs round the ring as fast as the glass climbs, a click at each step, and banks of smoke
     * curl against the inside of the glass for as long as it stands.
     */
    static void smokeCage(CueKit k) {
        Vec3 floor = k.anchor().add(0.0D, 0.03D, 0.0D);
        double radius = k.number("radius", 5.0D);
        int height = k.integer("height", 2);
        int build = Math.max(1, k.integer("build", 6));
        int age = k.age();
        double share = Math.min(1.0D, (age + 1.0D) / build);
        double chalk = age <= build ? 0.9D : 0.9D * Math.max(0.0D, 1.0D - (age - build) / 10.0D);
        if (chalk > 0.01D) {
            k.mesh(0, WorldMeshes.arc(MeshArt.BAND, floor, radius - 0.06D, radius + 0.06D, 0.0D, Math.PI * 2.0D * share)
                    .segments(48).tint(CHALK).alpha(chalk));
        }
        double smoke = 0.45D * k.envelope(6, 10);
        double turn = age * 2.0D;
        for (int bank = 0; bank < height; bank++) {
            Vec3 level = floor.add(0.0D, 0.5D + bank, 0.0D);
            StealthArt.curl(k, 1 + bank * 2, level, radius - 0.7D, turn + bank * 90.0D, 120.0D, 0.45D,
                    StealthArt.SMOKE, smoke);
            StealthArt.curl(k, 2 + bank * 2, level, radius - 0.7D, turn + 180.0D + bank * 90.0D, 120.0D, 0.35D,
                    StealthArt.SMOKE_DARK, smoke * 0.8D);
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.glass.place"), floor, 0.7D, 0.8D);
        }
        if (age < build && k.every(3)) {
            k.sound(Id.minecraft("block.wooden_button.click_on"), floor, 0.25D, 1.4D + 0.2D * share);
        }
    }

    /**
     * Knockout Brick: the thrown block bursts in its own chips round the head with a dull thud, and small mortar-dust
     * stars circle the head while the daze lasts.
     */
    static void knockoutBrick(CueKit k) {
        Vec3 tracked = k.entity("target");
        Vec3 feet = tracked == null ? k.anchor() : tracked;
        double height = k.number("height", 1.8D);
        Vec3 head = feet.add(0.0D, height * 0.9D, 0.0D);
        Id block = k.id("block", STONE);
        int age = k.age();
        if (age < CHIP_TICKS) {
            Vec3 floor = k.groundAt(feet);
            StealthArt.pieces(k, 0, head, Vec3.UP, block, 6, 0.06D, 0.05D, floor == null ? feet.y() : floor.y(), age,
                    CHIP_TICKS);
        }
        double alpha = 0.85D * k.envelope(3, 6);
        Vec3 crown = head.add(0.0D, 0.35D, 0.0D);
        for (int star = 0; star < STARS; star++) {
            double angle = Math.toRadians(age * 14.0D + star * (360.0D / STARS));
            Vec3 at = crown.add(Math.cos(angle) * 0.38D, Math.sin(angle * 2.0D) * 0.04D, Math.sin(angle) * 0.38D);
            k.mesh(4 + star, WorldMeshes.sprite(StealthArt.STAR, at, 0.18D, 0.18D).tint(MORTAR).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.stone.hit"), head, 0.8D, 0.6D);
        }
    }

    /**
     * Vanishing Wall: each row of panes snaps up with a chalk seam along its top and a place click pitched a little
     * higher than the last, then smoke curls over the top edge on the player's side.
     */
    static void vanishingWall(CueKit k) {
        Vec3 base = k.anchor();
        Vec3 across = k.vector("across", new Vec3(1.0D, 0.0D, 0.0D));
        Vec3 back = k.vector("back", new Vec3(0.0D, 0.0D, -1.0D));
        Vec3 facing = back.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, -1.0D) : back.normalize();
        Vec3 side = CueKit.flat(across).lengthSquared() < 1.0E-6D ? CueKit.side(facing) : across;
        double half = k.integer("width", 5) * 0.5D;
        int rows = Math.max(1, k.integer("rows", 3));
        int rowTicks = Math.max(0, k.integer("rowTicks", 1));
        int age = k.age();
        for (int row = 0; row < rows; row++) {
            int since = age - row * rowTicks;
            if (since < 0 || since >= SEAM_TICKS) {
                continue;
            }
            Vec3 seam = base.add(facing.multiply(0.52D)).add(0.0D, row + 1.0D, 0.0D);
            double fade = 1.0D - since / (double) SEAM_TICKS;
            k.mesh(row, StealthArt.pane(MeshArt.BAND, seam, facing, half, 0.03D).across(side).tint(CHALK)
                    .alpha(0.8D * fade));
            if (since == 0) {
                k.sound(Id.minecraft("block.glass.place"), seam, 0.5D, 0.9D + 0.15D * row);
            }
        }
        int topped = (rows - 1) * rowTicks;
        if (age >= topped) {
            Vec3 lip = base.add(facing.multiply(0.55D)).add(0.0D, rows + 0.05D, 0.0D);
            double alpha = 0.6D * Math.max(0.0D, 1.0D - (age - topped) / (double) (WALL_TICKS - topped));
            StealthArt.tongue(k, rows, lip.add(side.multiply(-half * 0.6D)), facing.add(0.0D, -0.6D, 0.0D), 0.9D,
                    -0.2D, 0.3D, StealthArt.SMOKE, alpha);
            StealthArt.tongue(k, rows + 1, lip.add(side.multiply(half * 0.4D)), facing.add(0.0D, -0.5D, 0.0D), 0.8D,
                    -0.15D, 0.25D, StealthArt.SMOKE_DARK, alpha * 0.8D);
        }
    }
}
