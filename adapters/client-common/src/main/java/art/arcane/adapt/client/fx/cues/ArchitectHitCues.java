package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Architect's small cues: scaffold warnings, refusals, lift departures, calls and wall impacts. */
final class ArchitectHitCues {
    static final int HOD_TICKS = 40;
    static final int HOD_STAGGER = 2;

    private ArchitectHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("demolish_tag", 8, ArchitectHitCues::demolishTag);
        cues.cue("lift_depart", 12, ArchitectHitCues::liftDepart);
        cues.cue("scaffold_warn", 12, ArchitectHitCues::scaffoldWarn);
        cues.cue("scaffold_denied", 10, ArchitectHitCues::scaffoldDenied);
        cues.cue("remote_fizzle", 10, ArchitectHitCues::remoteFizzle);
        cues.cue("hod_call", HOD_TICKS, ArchitectHitCues::hodCall);
        cues.cue("high_build", 16, ArchitectHitCues::highBuild);
        cues.cue("wall_slam", 14, ArchitectHitCues::wallSlam);
    }

    /** Every placement is remembered for Demolition; nothing marks it. */
    private static void demolishTag(CueKit k) {
    }

    /** The lift leaves: heard, not drawn around the body. */
    private static void liftDepart(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.0D);
            k.sound("minecraft:block.piston.extend", 0.3D, 1.5D);
        }
    }

    /** Hairline cracks run across the scaffold's top: it will not hold long. */
    private static void scaffoldWarn(CueKit k) {
        TradeArt.fracture(k, 0, k.at(0, 0.5D, 0), 0.25D + 0.25D * Shells.ease((k.age() + 1.0D) / 4.0D),
                Shells.ease((k.lifetime() - k.age()) / 4.0D));
        if (k.at(0)) {
            k.sound("minecraft:block.sand.step", 0.3D, 1.4D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.scaffolding.step", 0.35D, 0.7D);
        }
    }

    /** No scaffold here: the refusal is heard, not drawn in front of the eyes. */
    private static void scaffoldDenied(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.dispenser.fail", 0.4D, 0.8D);
        }
    }

    /** The remote coughs: heard at the hand, nothing drawn by the camera. */
    private static void remoteFizzle(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.redstone_torch.burnout", 0.1D, 0.9D);
        }
    }

    /**
     * The pack animal restocks the hand: it gives its own call, and {@code count} of the {@code item} blocks fly in a low
     * arc from its chest pack to the main-hand side of {@code player} ({@code to} while that player is out of sight),
     * {@link #HOD_STAGGER} ticks apart, each shrinking into the hand; one bundle sound plays as the last one lands.
     */
    static void hodCall(CueKit k) {
        int count = Math.max(1, Math.min(4, k.integer("count", 1)));
        int travel = Math.max(8, Math.min(20, k.integer("travel", 12)));
        Id item = k.id("item", null);
        Vec3 to = k.vector("to", k.anchor());
        Vec3 player = k.entity("player");
        Vec3 hand = to;
        if (player != null) {
            Vec3 side = CueKit.flat(to.subtract(player));
            hand = player.add(0.0D, 0.9D, 0.0D).add(side.lengthSquared() > 1.0E-4D ? side.normalize().multiply(0.35D) : Vec3.ZERO);
        }
        for (int flight = 0; flight < count; flight++) {
            if (k.at(flight * HOD_STAGGER)) {
                ItemFlight.launch(k, item, k.anchor(), hand, travel, 0.6D, 0.3D);
            }
        }
        if (k.at(0)) {
            k.sound(hodVoice(k.id("species", null)), k.anchor(), 0.5D, 1.0D);
        }
        if (k.at((count - 1) * HOD_STAGGER + travel)) {
            k.sound(Id.minecraft("item.bundle.insert"), hand, 0.5D, 1.1D);
        }
    }

    /** The carrier's own call: llamas and trader llamas, donkeys and mules each their own, never a horse's. */
    static Id hodVoice(Id species) {
        String path = species == null ? "donkey" : species.path();
        return switch (path) {
            case "llama", "trader_llama" -> Id.minecraft("entity.llama.ambient");
            case "mule" -> Id.minecraft("entity.mule.ambient");
            default -> Id.minecraft("entity.donkey.ambient");
        };
    }

    /** Building high is only counted; nothing plays. */
    private static void highBuild(CueKit k) {
    }

    /**
     * A creature is driven into a block: cracks run out over the struck face and chips of the block fly off it, wider and
     * more of them for a {@code heavy} block. A block its owner placed shows its chalk frame on that face.
     */
    static void wallSlam(CueKit k) {
        Vec3 at = k.vector("at", k.anchor());
        Vec3 normal = ArchitectStateCues.unit(k.vector("normal", Vec3.UP));
        Id block = k.id("block", Id.minecraft("stone"));
        boolean heavy = k.flag("heavy");
        double strength = GolemArt.envelope(k.age(), k.lifetime(), 2.0D, 6.0D);
        TradeArt.fracture(k, 0, at, normal, (heavy ? 1.1D : 0.7D) * Shells.ease((k.age() + 1.0D) / 3.0D), strength);
        if (k.flag("owned")) {
            TradeArt.blueprint(k, 1, struckFace(at, normal), normal, 0.48D, strength, SkillMaterial.ARCHITECT_CHALK.packed());
        }
        TradeArt.chipsOut(k, 2, at, normal, block, TradeArt.Chips.thrown(heavy ? 10 : 6, 0.12D), k.age(), k.lifetime());
        if (k.at(0)) {
            k.cone(k.block(block), at, normal, 70.0D, heavy ? 24 : 12, 0.12D, 0.32D);
            k.sound(k.id("sound", Id.minecraft("block.stone.break")), at, 0.9D, heavy ? 0.6D : 0.9D);
        }
    }

    /** The middle of the block face that {@code at} lies on, just off its surface. */
    static Vec3 struckFace(Vec3 at, Vec3 normal) {
        Vec3 inside = at.subtract(normal.multiply(0.5D));
        return new Vec3(Math.floor(inside.x()) + 0.5D, Math.floor(inside.y()) + 0.5D, Math.floor(inside.z()) + 0.5D)
                .add(normal.multiply(0.52D));
    }
}
