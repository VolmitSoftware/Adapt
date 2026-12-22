package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** The axes pair abilities' cues, each drawn in the axe's bark, steel and amber with its partner's one accent. */
final class AxesPairCues {
    static final int FLETCHING = SkillMaterial.RANGED_FLETCHING.packed();
    static final int LINEN = SkillMaterial.UNARMED_LINEN.packed();
    static final int GOLD = SkillMaterial.SWORDS_GOLD.packed();
    static final int BLOOD = SkillMaterial.TRAGOUL_BLOOD.packed();
    static final int IVORY = SkillMaterial.TRAGOUL_IVORY.packed();
    static final int WARM_IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();
    static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    static final int SEA_FOAM = SkillMaterial.SEABORNE_FOAM.packed();
    /** Default foliage, birch, spruce and mangrove leaf colours, as the vanilla block colours give them. */
    static final int FOLIAGE = 0x48B518;
    static final int BIRCH = 0x80A755;
    static final int SPRUCE = 0x619961;
    static final int MANGROVE = 0x92C648;
    static final int UNTINTED = 0xFFFFFF;
    static final Vec3 PLATE = new Vec3(0.1875D, 0.1875D, 0.0625D);
    private static final Id FOAM = Shells.texture("foam");
    private static final Vec3 SHARD = new Vec3(0.0625D, 0.0625D, 0.25D);
    private static final double GRAVITY = 0.04D;
    private static final int CURTAIN_LEAVES = 6;
    private static final double CURTAIN_HEIGHT = 3.0D;

    private AxesPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("growth_ring", 17, AxesPairCues::growthRing);
        cues.cue("ranger_streak", 1, AxesPairCues::rangerStreak);
        cues.cue("ranger_strike", 6, AxesPairCues::rangerStrike);
        cues.timed("tidebound_return", 16, AxesPairCues::tideboundReturn);
        cues.cue("riposte_glint", 13, AxesPairCues::riposteGlint);
        cues.cue("grave_ricochet", 12, AxesPairCues::graveRicochet);
        cues.cue("splinter_drive", 10, AxesPairCues::splinterDrive);
        cues.cue("felling_mark", 7, AxesPairCues::fellingMark);
        cues.cue("felling_drive", 8, AxesPairCues::fellingDrive);
        cues.cue("bone_plate_form", 12, AxesPairCues::bonePlateForm);
        cues.cue("leaf_curtain", 1, AxesPairCues::leafCurtain);
    }

    /** {@code from} mixed toward {@code to} by {@code share}, per channel. */
    static int mix(int from, int to, double share) {
        double t = Math.max(0.0D, Math.min(1.0D, share));
        int r = (int) Math.round(((from >> 16) & 0xFF) * (1.0D - t) + ((to >> 16) & 0xFF) * t);
        int g = (int) Math.round(((from >> 8) & 0xFF) * (1.0D - t) + ((to >> 8) & 0xFF) * t);
        int b = (int) Math.round((from & 0xFF) * (1.0D - t) + (to & 0xFF) * t);
        return (r << 16) | (g << 8) | b;
    }

    private static void piece(CueKit k, int slot, Vec3 at, FxPiece piece, Vec3 scale, Quat turn, int tint, double alpha) {
        if (alpha <= 0.0D || scale.x() <= 0.0D) {
            return;
        }
        k.mesh(slot, WorldMeshes.piece(at, piece, new Transform(Vec3.ZERO, turn, scale, Quat.IDENTITY)).tint(tint).alpha(alpha));
    }

    /** The turn that lays a piece's long z side along {@code along}. */
    private static Quat facing(Vec3 along) {
        Vec3 dir = GearMeshes.unit(along, new Vec3(0.0D, 0.0D, 1.0D));
        double yaw = Math.atan2(dir.x(), dir.z());
        double pitch = -Math.asin(Math.max(-1.0D, Math.min(1.0D, dir.y())));
        Quat y = Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) yaw);
        Quat x = Quat.axisAngle(1.0F, 0.0F, 0.0F, (float) pitch);
        return new Quat(y.w() * x.x() + y.x() * x.w() + y.y() * x.z() - y.z() * x.y(),
                y.w() * x.y() - y.x() * x.z() + y.y() * x.w() + y.z() * x.x(),
                y.w() * x.z() + y.x() * x.y() - y.y() * x.x() + y.z() * x.w(),
                y.w() * x.w() - y.x() * x.x() - y.y() * x.y() - y.z() * x.z());
    }

    /** A point on a hop from {@code from} to {@code to}, lifted by {@code lift} in the middle. */
    static Vec3 hop(Vec3 from, Vec3 to, double t, double lift) {
        return from.add(to.subtract(from).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * lift, 0.0D);
    }

    /**
     * Growth Rings: three amber rings ripple out from under the player, one after another, over a faint oak cross-section
     * when a hit is deferred; when an axe kill erases debt they burst wider and quicker with wood chips and a clock tick.
     */
    static void growthRing(CueKit k) {
        Vec3 ground = k.ground();
        boolean pop = k.flag("pop");
        double strength = k.envelope(3, 8);
        double reach = pop ? 1.7D : 1.0D;
        double time = pop ? 6.0D : 10.0D;
        for (int ring = 0; ring < 3; ring++) {
            double grown = Shells.ease(Math.min(1.0D, Math.max(0.0D, (k.age() + 1.0D - ring * 2.0D) / time)));
            if (grown > 0.0D) {
                k.mesh(ring, WorldMeshes.band(MeshArt.BAND, ground, 0.3D + reach * grown, 0.0D, 0.05D).segments(32)
                        .tint(AxesArt.AMBER).alpha((0.7D - 0.15D * ring) * strength));
            }
        }
        if (!pop) {
            k.mesh(3, WorldMeshes.disc(TradeArt.blockTexture(Id.minecraft("oak_log_top")), ground, 0.0D, 0.3D + reach * 0.5D).segments(32)
                    .turn(GearMeshes.lay(ground)).alpha(0.35D * strength));
        }
        if (k.at(0)) {
            if (pop) {
                k.scatter(k.block(Id.minecraft("oak_planks")), k.at(0.0D, 0.2D, 0.0D), 8, 0.5D, 0.04D);
                k.sound("minecraft:block.wood.break", 0.6D, 1.0D);
                k.sound("minecraft:block.note_block.hat", 0.5D, 1.4D);
            } else {
                k.sound("minecraft:block.wood.break", 0.3D, 1.4D);
            }
        }
    }

    private static Vec3 viewer(CueKit k) {
        CueKit.Camera camera = k.camera();
        return camera == null ? k.anchor().add(0.0D, 0.0D, 1.0D) : camera.position();
    }

    /** Ranger's Hatchet in flight: a fletching-pale streak behind the axe with two feathers fluttering at its tail. */
    static void rangerStreak(CueKit k) {
        Vec3 back = GearMeshes.unit(k.motion(), k.look());
        Vec3 tail = k.anchor().subtract(back.multiply(1.2D));
        GearMeshes.strand(k, 0, GearMeshes.STRAND, FLETCHING, tail, k.anchor(), 0.05D, 0.55D, 0.0D);
        Vec3 side = CueKit.side(back);
        double flutter = Math.toRadians(15.0D * Math.sin(k.age() * 1.7D));
        for (int index = 0; index < 2; index++) {
            double sign = index == 0 ? 1.0D : -1.0D;
            Vec3 across = side.multiply(Math.cos(flutter) * sign).add(Vec3.UP.multiply(Math.sin(flutter)));
            AxesArt.strip(k, 1 + index, tail.add(across.multiply(0.03D)), back, across, 0.08D, 0.03D, FLETCHING, 0.8D);
        }
    }

    /** Ranger's Hatchet carrying through: a straight steel band from the impact to the next creature and a cut across it. */
    static void rangerStrike(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 from = k.vector("from", chest);
        Vec3 path = chest.subtract(from);
        if (k.age() < 5 && path.lengthSquared() > 1.0E-4D) {
            double grown = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
            double alpha = k.age() < 3 ? 1.0D : (5.0D - k.age()) / 3.0D;
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, from, new Vec3[]{Vec3.ZERO, path.multiply(grown)}, new double[]{0.08D, 0.08D})
                    .tint(AxesArt.STEEL).alpha(alpha));
        }
        Vec3 across = CueKit.side(GearMeshes.unit(path, k.heading()));
        GearMeshes.streak(k, 1, GearMeshes.STRAND, AxesArt.STEEL, chest.subtract(across.multiply(0.4D)), chest.add(across.multiply(0.4D)),
                0.05D, 2, 4);
        if (k.at(2)) {
            k.sound("minecraft:entity.arrow.hit", 0.6D, 1.1D);
        }
    }

    /**
     * Tidebound Axe coming home: a foam ribbon on sea water behind the axe and droplets falling off it, ending with the
     * arrival sounds at the player on the last tick. Anchored on the returning axe, or at the impact with {@code to}.
     */
    static void tideboundReturn(CueKit k) {
        int ticks = Math.max(1, k.lifetime());
        Vec3 to = k.vector("to", null);
        double t = Math.min(1.0D, (k.age() + 1.0D) / ticks);
        Vec3 axe = to == null ? k.anchor() : hop(k.anchor(), to, t, 0.6D);
        Vec3 flow = to == null ? k.motion() : axe.subtract(hop(k.anchor(), to, Math.max(0.0D, t - 1.0D / ticks), 0.6D));
        Vec3 back = GearMeshes.unit(flow, k.heading()).multiply(-1.0D);
        double fade = k.firstPersonActor() && k.age() >= ticks - 4 ? k.nearCamera(axe, 1.5D) : 1.0D;
        Vec3 tail = back.multiply(1.2D);
        k.mesh(0, WorldMeshes.ribbon(FOAM, axe, new Vec3[]{Vec3.ZERO, tail.multiply(0.5D), tail}, new double[]{0.14D, 0.1D, 0.02D})
                .scroll(-k.age() * 0.15D, 0.0D).tint(WATER).alpha(0.7D * fade));
        k.mesh(1, WorldMeshes.ribbon(FOAM, axe.add(0.0D, 0.01D, 0.0D), new Vec3[]{Vec3.ZERO, tail.multiply(0.5D), tail},
                new double[]{0.07D, 0.05D, 0.01D}).scroll(-k.age() * 0.2D, 0.0D).tint(SEA_FOAM).alpha(0.7D * fade));
        for (int drop = 0; drop < 3; drop++) {
            int born = (k.age() / 3 - drop) * 3;
            int age = k.age() - born;
            if (born < 0 || age > 8) {
                continue;
            }
            Vec3 left = axe.subtract(flow.multiply(age));
            Vec3 at = left.add(0.0D, -0.5D * GRAVITY * age * age, 0.0D);
            Vec3 floor = k.groundAt(left);
            if (floor != null && at.y() <= floor.y()) {
                continue;
            }
            k.mesh(2 + drop, WorldMeshes.sphere(MeshArt.BAND, at, 0.06D).tint(WATER).alpha(0.8D * fade));
        }
        if (k.at(ticks - 1)) {
            Vec3 home = to == null ? k.anchor() : to;
            k.sound(Id.minecraft("item.trident.return"), home, 0.7D, 1.2D);
            k.sound(Id.minecraft("entity.generic.splash"), home, 0.2D, 1.6D);
        }
    }

    /**
     * Axe Riposte: a short steel chop with an amber inner edge cuts down across the contact, Swords' single gold glint on
     * its leading edge, and a few splinters thrown to the far side.
     */
    static void riposteGlint(CueKit k) {
        Vec3 direction = GearMeshes.unit(k.vector("direction", k.look()), k.heading());
        Vec3 contact = k.anchor();
        Vec3 side = CueKit.side(direction);
        Vec3 up = GearMeshes.unit(side.cross(direction), Vec3.UP);
        Vec3 mid = GearMeshes.unit(side.subtract(up), side);
        Vec3 center = contact.subtract(mid.multiply(0.7D));
        Vec3 axis = direction.multiply(-1.0D);
        double share = GearMeshes.window(k, 0, 4);
        double sweep = Math.toRadians(70.0D);
        double middle = GearMeshes.angle(axis, mid);
        double dir = Math.sin(GearMeshes.angle(axis, GearMeshes.unit(mid.add(side.add(up).multiply(0.2D)), mid)) - middle) >= 0.0D
                ? 1.0D : -1.0D;
        if (share >= 0.0D) {
            double grown = sweep * Math.min(1.0D, 0.4D + share);
            double from = middle - dir * sweep / 2.0D;
            double low = Math.min(from, from + dir * grown);
            double high = Math.max(from, from + dir * grown);
            double alpha = GearMeshes.flare(share);
            k.mesh(0, WorldMeshes.arc(GearMeshes.SLASH, center, 0.64D, 0.76D, low, high).axis(axis).segments(12).tint(AxesArt.STEEL)
                    .alpha(alpha));
            k.mesh(1, WorldMeshes.arc(MeshArt.BAND, center.add(axis.multiply(0.005D)), 0.64D, 0.67D, low, high).axis(axis).segments(12)
                    .tint(AxesArt.AMBER).alpha(alpha));
        }
        double lead = middle + dir * sweep / 2.0D;
        Vec3 leadDir = rim(axis, lead);
        GearMeshes.glint(k, 2, GOLD, center.add(leadDir.multiply(0.7D)), 0.15D, 1, 3);
        AxesArt.pieces(k, 3, contact, direction.add(0.0D, 0.3D, 0.0D), 2, FxPiece.SHARD, SHARD, AxesArt.BARK, 0.15D, 0.04D, 50.0D, 1, 8,
                12, 1.0D);
        AxesArt.pieces(k, 5, contact, direction.add(0.0D, 0.3D, 0.0D), 1, FxPiece.SHARD, SHARD, AxesArt.STEEL, 0.15D, 0.04D, 50.0D, 1, 8,
                12, 1.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.8D, 0.85D);
        }
        if (k.at(1)) {
            k.sound("minecraft:item.axe.scrape", 0.4D, 1.3D);
        }
    }

    /** The unit direction the lathe frame round {@code axis} gives to angle {@code radians}. */
    static Vec3 rim(Vec3 axis, double radians) {
        Vec3 up = GearMeshes.unit(axis, Vec3.UP);
        Vec3 side = Math.abs(up.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : GearMeshes.unit(new Vec3(up.z(), 0.0D, -up.x()), Vec3.UP);
        Vec3 front = up.cross(side);
        return side.multiply(Math.cos(radians)).add(front.multiply(Math.sin(radians)));
    }

    /**
     * Grave Hatchet: the blade's path from the corpse to the next creature as a dark blood ribbon with a steel leading
     * edge, bone shards kicked off the corpse and blood dropping to a small pool under the creature it reaches.
     */
    static void graveRicochet(CueKit k) {
        Vec3 corpse = k.anchor();
        Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
        double length = to.subtract(corpse).length();
        if (k.age() < 8 && length > 0.05D) {
            double grown = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
            double thin = k.age() < 3 ? 1.0D : Math.max(0.0D, (8.0D - k.age()) / 5.0D);
            double steelFrom = Math.max(0.0D, grown - 0.15D / length);
            ribbon(k, 0, corpse, to, 0.0D, steelFrom, 0.06D * thin, BLOOD, 0.75D * thin);
            ribbon(k, 1, corpse, to, steelFrom, grown, 0.06D * thin, AxesArt.STEEL, 0.9D * thin);
        }
        AxesArt.pieces(k, 2, corpse, Vec3.UP, 2, FxPiece.SHARD, SHARD, IVORY, 0.12D, 0.06D, 40.0D, 0, 6, 11, 1.0D);
        Vec3 floor = k.groundAt(to);
        double groundY = floor == null ? to.y() - 1.0D : floor.y();
        if (k.age() >= 2) {
            int age = k.age() - 2;
            for (int drop = 0; drop < 3; drop++) {
                double fall = 0.5D * GRAVITY * age * age * (1.0D + drop * 0.2D);
                Vec3 at = to.add((drop - 1) * 0.06D, -fall, (drop % 2) * 0.05D);
                if (at.y() > groundY) {
                    k.mesh(4 + drop, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D).tint(BLOOD).alpha(0.9D));
                }
            }
            if (floor != null && to.y() - 0.5D * GRAVITY * age * age <= groundY) {
                double radius = k.age() < 6 ? 0.25D : 0.25D * Math.max(0.0D, (11.0D - k.age()) / 5.0D);
                if (radius > 0.01D) {
                    k.mesh(7, WorldMeshes.disc(GearMeshes.SPLAT, floor, 0.0D, radius).segments(16).turn(GearMeshes.lay(floor)).tint(BLOOD)
                            .alpha(0.85D));
                }
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:item.axe.scrape", 0.4D, 1.4D);
        }
        if (k.at(2)) {
            k.sound(Id.minecraft("entity.player.attack.crit"), to, 0.6D, 1.0D);
        }
    }

    /** A camera-facing ribbon along the 0.2-block hop from {@code from} to {@code to} between shares {@code start} and {@code end}. */
    private static void ribbon(CueKit k, int slot, Vec3 from, Vec3 to, double start, double end, double width, int tint, double alpha) {
        if (end - start < 0.01D || alpha <= 0.0D || width <= 0.0D) {
            return;
        }
        int count = 6;
        Vec3 root = hop(from, to, start, 0.2D);
        Vec3[] points = new Vec3[count];
        double[] widths = new double[count];
        for (int index = 0; index < count; index++) {
            double t = start + (end - start) * index / (count - 1.0D);
            points[index] = hop(from, to, t, 0.2D).subtract(root);
            widths[index] = width;
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, root, points, widths).tint(tint).alpha(alpha));
    }

    /**
     * Splinter Knuckles: a linen impact ring on the struck side and one bark splinter per Sunder stack, up to three,
     * driven into the surface along the punch line, two chips popping back out.
     */
    static void splinterDrive(CueKit k) {
        int stacks = Math.max(1, Math.min(3, k.integer("stacks", 1)));
        Vec3 contact = k.anchor();
        Vec3 from = k.vector("from", contact.add(k.heading()));
        Vec3 out = GearMeshes.unit(from.subtract(contact), k.heading().multiply(-1.0D));
        double ring = GearMeshes.window(k, 0, 4);
        if (ring >= 0.0D) {
            double radius = 0.15D + 0.3D * ring;
            k.mesh(0, WorldMeshes.disc(MeshArt.BAND, contact.add(out.multiply(0.02D)), radius - 0.04D, radius).axis(out).segments(24)
                    .tint(LINEN).alpha(GearMeshes.flare(ring)));
        }
        if (k.age() < 3) {
            double driven = (k.age() + 1.0D) / 3.0D;
            Vec3 side = CueKit.side(out);
            Quat turn = facing(out.multiply(-1.0D));
            for (int index = 0; index < stacks; index++) {
                Vec3 spot = contact.add(side.multiply((index - (stacks - 1) / 2.0D) * 0.1D)).add(0.0D, (index % 2) * 0.06D, 0.0D);
                double left = 1.0D - driven;
                Vec3 at = spot.add(out.multiply(0.3D * left + 0.125D * left));
                piece(k, 1 + index * 2, at, FxPiece.SHARD, new Vec3(0.0625D, 0.0625D, 0.25D * left), turn, AxesArt.BARK, 1.0D);
                piece(k, 2 + index * 2, at.subtract(out.multiply(0.125D * left)), FxPiece.SHARD, new Vec3(0.07D, 0.07D, 0.05D * left), turn,
                        AxesArt.STEEL, 1.0D);
            }
        }
        if (k.at(2)) {
            k.cone(k.brush("adapt:woodchip", "minecraft:crit"), contact.add(out.multiply(0.05D)), out.add(0.0D, 0.4D, 0.0D), 35.0D, 2, 0.08D,
                    0.14D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wood.hit", 0.5D, 0.8D);
        }
    }

    /** Felling Blow's mark, for the shooter only: two feathers flick out of the arrow's hit point and fall away. */
    static void fellingMark(CueKit k) {
        Vec3 mob = k.entity("target");
        if (mob == null) {
            return;
        }
        Vec3 hit = mob.add(k.vector("hit", new Vec3(0.0D, 1.0D, 0.0D)));
        Vec3 out = GearMeshes.unit(CueKit.flat(viewer(k).subtract(hit)), k.heading().multiply(-1.0D));
        feathers(k, 0, hit, out, 0, 6);
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.arrow.hit_player"), hit, 0.3D, 1.4D);
        }
    }

    /** Two feather cards flicking out of {@code at} toward {@code out} and falling 0.3 blocks over ticks {@code start} on. */
    private static void feathers(CueKit k, int slot, Vec3 at, Vec3 out, int start, int length) {
        double share = GearMeshes.window(k, start, length);
        if (share < 0.0D) {
            return;
        }
        Vec3 side = CueKit.side(out);
        for (int index = 0; index < 2; index++) {
            double sign = index == 0 ? 1.0D : -1.0D;
            Vec3 drift = out.multiply(0.12D * share).add(side.multiply(sign * 0.1D * share)).add(0.0D, -0.3D * share, 0.0D);
            Vec3 along = GearMeshes.unit(side.multiply(sign).add(0.0D, 0.6D - share, 0.0D), Vec3.UP);
            AxesArt.strip(k, slot + index, at.add(drift), along, out, 0.12D, 0.04D, FLETCHING, 1.0D - share);
        }
    }

    /**
     * Felling Blow: a vertical steel chop with an amber inner edge comes down through the creature from above its head
     * to its feet in the plane of the shooter's look, knocking two feathers off it.
     */
    static void fellingDrive(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        Vec3 look = GearMeshes.unit(CueKit.flat(k.vector("direction", k.look())), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 axis = CueKit.side(look);
        Vec3 center = k.at(0.0D, height * 0.5D, 0.0D);
        double share = GearMeshes.window(k, 0, 4);
        if (share >= 0.0D) {
            double top = GearMeshes.angle(axis, Vec3.UP.multiply(0.94D).subtract(look.multiply(0.34D)));
            double toward = GearMeshes.angle(axis, look);
            double dir = Math.sin(toward - top) >= 0.0D ? 1.0D : -1.0D;
            double grown = Math.toRadians(80.0D) * Math.min(1.0D, 0.35D + share);
            double low = Math.min(top, top + dir * grown);
            double high = Math.max(top, top + dir * grown);
            double alpha = GearMeshes.flare(share);
            k.mesh(0, WorldMeshes.arc(GearMeshes.SLASH, center, 0.83D, 0.97D, low, high).axis(axis).segments(12).tint(AxesArt.STEEL)
                    .alpha(alpha));
            k.mesh(1, WorldMeshes.arc(MeshArt.BAND, center.add(axis.multiply(0.005D)), 0.83D, 0.87D, low, high).axis(axis).segments(12)
                    .tint(AxesArt.AMBER).alpha(alpha));
        }
        feathers(k, 2, k.at(0.0D, height * 0.75D, 0.0D), look.multiply(-1.0D), 1, 7);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.6D, 0.7D);
            k.sound("minecraft:item.axe.scrape", 0.4D, 0.8D);
        }
    }

    /**
     * Bone Bark: three bone plates fly from the corpse to the off-hand shoulder and upper back and settle there. For the
     * owner in first person they travel low along the ground to the off-hand side and shrink into the body.
     */
    static void bonePlateForm(CueKit k) {
        Vec3 from = k.vector("from", k.at(0.0D, 1.0D, 2.0D));
        Vec3 off = k.handSide(false);
        Vec3 ahead = GearMeshes.unit(CueKit.flat(k.heading()), new Vec3(0.0D, 0.0D, 1.0D));
        boolean firstPerson = k.firstPersonActor();
        for (int index = 0; index < 3; index++) {
            Vec3 at = bonePlateAt(k, from, off, ahead, firstPerson, index);
            double t = Math.min(1.0D, (k.age() + 1.0D) / 7.0D);
            double size = firstPerson ? 1.0D - Math.max(0.0D, (t - 0.6D) / 0.4D) : 1.0D;
            double alpha = k.age() < 6 ? 1.0D : Math.max(0.0D, (12.0D - k.age()) / 6.0D);
            if (firstPerson && k.age() > 6) {
                alpha = 0.0D;
            }
            Quat turn = Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) ((1.0D - t) * 3.0D + index));
            piece(k, index * 2, at, FxPiece.PLATE, PLATE.multiply(size), turn, IVORY, alpha);
            if (index == 2) {
                piece(k, index * 2 + 1, at.subtract(ahead.multiply(0.01D)), FxPiece.PLATE,
                        new Vec3(0.22D, 0.22D, 0.05D).multiply(size), turn, BLOOD, alpha);
            }
        }
        if (k.at(6)) {
            k.sound("minecraft:block.bone_block.place", 0.5D, 0.9D);
        }
    }

    /** Where bone plate {@code index} is this tick. */
    static Vec3 bonePlateAt(CueKit k, Vec3 from, Vec3 off, Vec3 ahead, boolean firstPerson, int index) {
        double t = Math.min(1.0D, (k.age() + 1.0D) / 7.0D);
        double spread = (index - 1) * 0.12D;
        if (firstPerson) {
            Vec3 floor = k.groundAt(from);
            Vec3 start = new Vec3(from.x(), (floor == null ? k.anchor().y() : floor.y()) + 0.3D, from.z());
            Vec3 end = k.at(0.0D, 0.9D, 0.0D).add(off.multiply(0.45D)).add(ahead.multiply(0.2D)).add(0.0D, spread * 0.3D, 0.0D);
            Vec3 bend = new Vec3(start.x(), start.y(), start.z()).add(end.subtract(start).multiply(0.5D)).add(off.multiply(0.6D));
            double u = Shells.ease(t);
            Vec3 a = start.add(bend.subtract(start).multiply(u));
            Vec3 b = bend.add(end.subtract(bend).multiply(u));
            return a.add(b.subtract(a).multiply(u));
        }
        Vec3 end = k.at(0.0D, 1.3D + spread, 0.0D).subtract(ahead.multiply(0.3D)).add(off.multiply(0.25D + spread));
        return hop(from, end, Shells.ease(t), 0.4D);
    }

    /** The leaf tint the vanilla block colours give {@code leaves}: fixed for birch, spruce and mangrove, foliage for the rest. */
    static int leafTint(Id leaves) {
        String path = leaves == null ? "" : leaves.path();
        return switch (path) {
            case "birch_leaves" -> BIRCH;
            case "spruce_leaves" -> SPRUCE;
            case "mangrove_leaves" -> MANGROVE;
            case "cherry_leaves", "azalea_leaves", "flowering_azalea_leaves", "pale_oak_leaves" -> UNTINTED;
            default -> FOLIAGE;
        };
    }

    /**
     * Leaf Curtain: a cylinder of the broken leaves round where the player stood. The owner sees one thin shell; anyone
     * else sees two thick offset shells, so the player inside shows only in glimpses. Leaves drift down the wall and
     * settle on the floor as the curtain thins out.
     */
    static void leafCurtain(CueKit k) {
        Id leaves = k.id("block", Id.minecraft("oak_leaves"));
        Id texture = TradeArt.blockTexture(leaves);
        int tint = leafTint(leaves);
        boolean owner = k.isSelf("owner");
        double alpha = owner ? 0.35D : 0.9D;
        FieldLookCues.FieldVolume.Drawn drawn = FieldLookCues.FieldVolume.of(k).cylinder(CURTAIN_HEIGHT).tint(tint).shell(texture, alpha)
                .floor(texture, tint, 0.5D).drift(FieldLookCues.FieldVolume.Drift.NONE).draw();
        double strength = drawn.strength();
        if (strength <= 0.0D) {
            return;
        }
        double radius = FieldLookCues.radius(k);
        Vec3 base = drawn.floor() == null ? k.anchor() : drawn.floor();
        if (!owner && !drawn.inside() && radius > 0.3D) {
            k.mesh(0, WorldMeshes.band(texture, base, radius - 0.15D, 0.0D, CURTAIN_HEIGHT).segments(32).repeat(Shells.tiles(radius))
                    .scroll(0.5D, 0.5D).tint(tint).alpha(alpha * strength));
        }
        int ticks = k.integer("ticks", 0);
        boolean settling = ticks > 0 && k.age() >= ticks - 10;
        for (int leaf = 0; leaf < CURTAIN_LEAVES; leaf++) {
            double around = Math.toRadians(leaf * 360.0D / CURTAIN_LEAVES + 17.0D);
            double cycle = CURTAIN_HEIGHT / 0.04D;
            double fallen = (k.age() + leaf * cycle / CURTAIN_LEAVES) * 0.04D;
            double y = settling ? Math.max(0.0D, CURTAIN_HEIGHT - fallen) : CURTAIN_HEIGHT - fallen % CURTAIN_HEIGHT;
            double sway = Math.toRadians(20.0D * Math.sin(k.age() * 0.3D + leaf));
            Vec3 out = new Vec3(Math.cos(around + sway * 0.1D), 0.0D, -Math.sin(around + sway * 0.1D));
            Vec3 at = base.add(out.multiply(radius - 0.05D)).add(0.0D, y, 0.0D);
            if (drawn.inside() && out.dot(CueKit.flat(viewer(k).subtract(base))) > 0.0D) {
                continue;
            }
            Vec3 along = Vec3.UP.multiply(Math.cos(sway)).add(CueKit.side(out).multiply(Math.sin(sway)));
            k.mesh(1 + leaf, WorldMeshes.card(texture, at.add(along.multiply(0.125D)), new double[]{0.125D, 0.125D},
                    new double[]{0.0D, -0.25D}).axis(along).across(CueKit.side(out)).tint(tint).alpha(strength));
        }
    }
}
