package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/** Architect's partner cues drawn once: rift tears at elevators, wand and far placements. */
final class ArchitectPairCues {
    static final double POCKET_SCALE = 0.16D;
    private static final Id STAR = Shells.texture("star");
    private static final Id RIFT_TEAR = Shells.texture("rift_tear");
    private static final Id LINE = Shells.texture("line");

    private ArchitectPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("elevator_tear", 12, ArchitectPairCues::elevatorTear);
        cues.cue("pocket_topup", 10, ArchitectPairCues::pocketTopup);
        cues.cue("rift_place", 10, ArchitectPairCues::riftPlace);
    }

    /**
     * A far elevator tear: a dark violet slit opens flat in the elevator top inside a chalk frame as the player sinks
     * through, or with flag {@code arrive} starts open and closes under the arriving feet, with three pinpricks inside.
     */
    static void elevatorTear(CueKit k) {
        boolean arrive = k.flag("arrive");
        double open = tearOpen(k.age(), arrive);
        Vec3 top = k.at(0.0D, 0.02D, 0.0D);
        Vec3 along = k.heading();
        RiftArt.floorTear(k, top, along, 0.9D, 0.55D, open);
        double frame = Math.min(Shells.ease((k.age() + 1.0D) / 2.0D), Shells.ease((12.0D - k.age()) / 6.0D));
        TradeArt.blueprint(k, 0, top.add(0.0D, -0.005D, 0.0D), Vec3.UP, 0.48D, frame, SkillMaterial.ARCHITECT_CHALK.packed());
        Random spots = new Random(TradeArt.seed(top));
        Vec3 side = CueKit.side(along);
        for (int prick = 0; prick < 3; prick++) {
            Vec3 at = top.add(along.multiply((spots.nextDouble() - 0.5D) * 0.5D))
                    .add(side.multiply((spots.nextDouble() - 0.5D) * 0.2D * open)).add(0.0D, 0.01D, 0.0D);
            if (open > 0.05D) {
                k.mesh(1 + prick, WorldMeshes.sprite(STAR, at, 0.08D, 0.08D).tint(SkillMaterial.RIFT_VIOLET.packed()).alpha(open));
            }
        }
        if (k.at(0)) {
            if (arrive) {
                k.sound("minecraft:block.ender_chest.close", 0.4D, 1.4D);
            } else {
                k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.2D);
            }
        }
    }

    /** How open the elevator tear is at {@code age}: a departure opens over 3 ticks and closes over 6, an arrival only closes over 8. */
    static double tearOpen(int age, boolean arrive) {
        if (arrive) {
            return Shells.ease(1.0D - age / 8.0D);
        }
        return age < 3 ? Shells.ease((age + 1.0D) / 3.0D) : Shells.ease(1.0D - (age - 2.0D) / 6.0D);
    }

    /**
     * A wand refill from the ender chest: a palm-sized violet pocket opens beside the main hand, a small copy of the
     * refilled block slides out of it into the hand, and the pocket pinches shut. In first person it sits where the held
     * item shows, low on the main-hand side.
     */
    static void pocketTopup(CueKit k) {
        boolean own = k.firstPersonActor();
        Vec3 view = own ? k.handView(true) : null;
        Vec3 hand = view != null ? view : k.handPoint(true);
        Vec3 tear = view != null ? view.add(viewOutward(k.camera(), view).multiply(0.1D)) : hand.add(k.handSide(true).multiply(0.25D));
        double scale = view != null ? 0.7D : 1.0D;
        double open = pocketOpen(k.age());
        Vec3 facing = k.camera() != null ? k.camera().position().subtract(tear) : k.heading();
        RiftArt.tear(k, tear, facing, 0.3D * scale, 0.2D * scale, open, SkillMaterial.RIFT_VIOLET.packed());
        Id block = k.id("block", null);
        if (block != null && k.age() >= 2 && k.age() <= 6) {
            double slide = Shells.ease((k.age() - 1.0D) / 4.0D);
            double size = POCKET_SCALE * scale * (k.age() <= 4 ? 1.0D : Math.max(0.0D, (6.0D - k.age()) / 2.0D));
            ItemFlight.show("architect/pocket_topup:" + k.entityId(), new ItemFlight.Model(block,
                    tear.add(hand.subtract(tear).multiply(slide)), Quat.IDENTITY, size));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.ender_chest.open", 0.35D, 1.4D);
        }
        if (k.at(5)) {
            k.sound("minecraft:item.bundle.insert", 0.4D, 1.2D);
        }
    }

    /** The camera's right or left, whichever side of the view {@code view} sits on. */
    private static Vec3 viewOutward(CueKit.Camera camera, Vec3 view) {
        return view.subtract(camera.position()).dot(camera.right()) >= 0.0D ? camera.right() : camera.right().multiply(-1.0D);
    }

    /** How open the wand pocket is: open over 3 ticks, pinched shut over ticks 6 to 10. */
    static double pocketOpen(int age) {
        return Math.min(Shells.ease((age + 1.0D) / 3.0D), Shells.ease((10.0D - age) / 4.0D));
    }

    /**
     * A far placement through a rift: a black-violet seam with violet lips and three pinpricks opens on the face the
     * block was set against ({@code face}, pointing from the support toward the new block), round the new block's base,
     * and pinches shut onto its edges. Its inner edge always sits on the block's own edges.
     */
    static void riftPlace(CueKit k) {
        Vec3 face = ArchitectStateCues.unit(k.vector("face", Vec3.UP));
        double width = seamWidth(k.age());
        if (width <= 0.005D) {
            return;
        }
        Vec3 plane = k.anchor().subtract(face.multiply(0.5D)).add(face.multiply(0.01D));
        TradeArt.frame(k, 0, RIFT_TEAR, plane, face, 4, 0.5D + width, width, 0.0D, 1.0D, SkillMaterial.RIFT_VOID.packed());
        TradeArt.frame(k, 1, LINE, plane.add(face.multiply(0.002D)), face, 4, 0.5D + width, 0.03D, 0.0D, 0.9D,
                SkillMaterial.RIFT_VIOLET.packed());
        Vec3 across = Math.abs(face.y()) > 0.5D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP;
        Vec3 other = face.cross(across).normalize();
        Random spots = new Random(TradeArt.seed(plane));
        for (int prick = 0; prick < 3; prick++) {
            double along = (spots.nextDouble() * 2.0D - 1.0D) * (0.5D + width * 0.5D);
            double edge = (0.5D + width * 0.5D) * (spots.nextBoolean() ? 1.0D : -1.0D);
            Vec3 at = spots.nextBoolean() ? plane.add(across.multiply(edge)).add(other.multiply(along))
                    : plane.add(other.multiply(edge)).add(across.multiply(along));
            k.mesh(2 + prick, WorldMeshes.sprite(STAR, at.add(face.multiply(0.01D)), 0.08D, 0.08D)
                    .tint(SkillMaterial.RIFT_VIOLET.packed()).alpha(width / 0.14D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.end_portal_frame.fill", 0.4D, 1.3D);
        }
        if (k.at(2)) {
            k.sound("minecraft:entity.enderman.teleport", 0.25D, 1.6D);
        }
    }

    /** The seam's width at {@code age}: opens to 0.14 over 2 ticks, holds, closes to nothing over ticks 4 to 10. */
    static double seamWidth(int age) {
        if (age < 2) {
            return 0.14D * Shells.ease((age + 1.0D) / 2.0D);
        }
        if (age < 4) {
            return 0.14D;
        }
        return 0.14D * Shells.ease((10.0D - age) / 6.0D);
    }
}
