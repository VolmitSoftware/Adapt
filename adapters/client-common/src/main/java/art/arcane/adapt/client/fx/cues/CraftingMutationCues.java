package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Crafting's mutation pairs: the forge's warm iron and sparks worked into each partner skill's material. */
final class CraftingMutationCues {
    private static final Id LINE = Shells.texture("line");
    private static final Id PAWS = Shells.texture("paws");
    private static final Id STAR = Shells.texture("star");
    private static final int WARM_IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();
    private static final int STEEL = SkillMaterial.AXES_STEEL.packed();
    private static final int BARK = SkillMaterial.AXES_BARK.packed();
    private static final int BUCKLE = 0xD0C4B4;
    private static final int BUCKLE_GLINT = 0xF0E6D8;
    private static final int STRING = 0xF0F0F0;
    private static final int BONE_EDGE = 0xB8AE9C;
    private static final Rgb CHALK_DUST = Rgb.of(0xDDE6F0);
    private static final Id STONE = Id.minecraft("stone");
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final Id OAK_PLANKS = Id.minecraft("oak_planks");
    private static final Id LEATHER = Id.minecraft("leather");
    private static final Id IRON_NUGGET = Id.minecraft("iron_nugget");
    private static final Id IRON_BLOCK = Id.minecraft("iron_block");
    private static final Id SHIELD = Id.minecraft("shield");
    private static final int SLATE = SkillMaterial.BLOCKING_SLATE.packed();

    private CraftingMutationCues() {
    }

    static void register(CueSet cues) {
        cues.cue("surveyors_reach", 10, CraftingMutationCues::surveyorsReach);
        cues.cue("bill_of_materials", 10, CraftingMutationCues::billOfMaterials);
        cues.cue("axe_volley", 12, CraftingMutationCues::axeVolley);
        cues.cue("balanced_haft", 6, CraftingMutationCues::balancedHaft);
        cues.cue("unmaking_blow", 8, CraftingMutationCues::unmakingBlow);
        cues.cue("trophy_forged", 10, CraftingMutationCues::trophyForged);
        cues.cue("hellforged_shrug", 10, CraftingMutationCues::hellforgedShrug);
        cues.cue("hellforged_take", 8, CraftingMutationCues::hellforgedTake);
        cues.cue("bowstring_snap", 6, CraftingMutationCues::bowstringSnap);
        cues.cue("bowstring_forged", 6, CraftingMutationCues::bowstringForged);
        cues.cue("mended_edge", 8, CraftingMutationCues::mendedEdge);
        cues.cue("fitted_tack", 12, CraftingMutationCues::fittedTack);
        cues.cue("collar_call", 12, CraftingMutationCues::collarCall);
        cues.hard("stitched_combo", 4, CraftingMutationCues::stitchedCombo);
        cues.cue("cut_for_motion", 8, CraftingMutationCues::cutForMotion);
        cues.cue("catwalk", 8, CraftingMutationCues::catwalk);
        cues.cue("wound_spring", 10, CraftingMutationCues::woundSpring);
        cues.cue("spare_strap", 8, CraftingMutationCues::spareStrap);
        cues.cue("tower_brace", 10, CraftingMutationCues::towerBrace);
        cues.cue("rim_throw", 8, CraftingMutationCues::rimThrow);
    }

    /**
     * A chalk-dust line runs from the tool to the far point and a chalk tick snaps onto the struck block face with a
     * puff of dust off it.
     */
    static void surveyorsReach(CueKit k) {
        Vec3 normal = GearMeshes.unit(k.vector("normal", Vec3.UP), Vec3.UP);
        Vec3 face = k.vector("at", k.anchor()).add(normal.multiply(0.02D));
        Vec3 from = k.vector("from", k.anchor().add(0.0D, 1.3D, 0.0D));
        double travel = Shells.ease((k.age() + 1.0D) / 3.0D);
        double fade = k.age() < 5 ? 1.0D : Shells.ease((10.0D - k.age()) / 5.0D);
        Vec3 span = face.subtract(from);
        if (span.length() > 0.5D && fade > 0.0D) {
            k.mesh(1, WorldMeshes.card(LINE, from, new double[]{0.012D, 0.012D}, new double[]{span.length() * travel, 0.0D})
                    .axis(span.normalize()).across(CueKit.side(span.normalize())).tint(SkillMaterial.ARCHITECT_CHALK.packed())
                    .alpha(0.5D * fade * k.firstPersonFade(from)));
        }
        Vec3 heading = k.heading();
        Vec3 along = heading.subtract(normal.multiply(heading.dot(normal)));
        along = along.lengthSquared() < 1.0E-4D ? CueKit.side(normal) : along.normalize();
        Vec3 across = normal.cross(along).normalize();
        double length = 0.35D * Shells.ease((k.age() + 1.0D) / 2.0D);
        k.mesh(0, WorldMeshes.card(LINE, face.subtract(along.multiply(length * 0.5D)), new double[]{0.025D, 0.025D},
                new double[]{length, 0.0D}).axis(along).across(across).tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(fade));
        if (k.at(0)) {
            k.cone(k.brush("adapt:architect/mortar", "minecraft:white_ash").tint(CHALK_DUST), face, normal, 30.0D, 3, 0.03D, 0.05D);
            k.sound(Id.minecraft("block.stone.hit"), from, 0.35D, 1.6D);
        }
    }

    /**
     * Bill of Materials: crumbs of the drawn block stream from the chest to the builder, or back to the chest on a
     * return, behind a short warm-iron tick; the lid opens with the stream and shuts as it ends.
     */
    static void billOfMaterials(CueKit k) {
        Vec3 from = k.vector("from", k.anchor());
        Vec3 to = k.vector("to", k.anchor().add(0.0D, 1.0D, 0.0D));
        boolean back = k.flag("back");
        double before = Shells.ease(k.age() / 8.0D);
        double now = Shells.ease((k.age() + 1.0D) / 8.0D);
        Vec3 tail = from.add(to.subtract(from).multiply(before));
        Vec3 head = from.add(to.subtract(from).multiply(now));
        Id block = k.id("block", STONE);
        if (k.age() < 8) {
            k.line(k.block(block), tail, head, 3, Vec3.UP.multiply(0.02D));
            MotionArt.thrust(k, 0, tail, head, 0.02D, 0, 4, WARM_IRON);
        }
        Vec3 chest = back ? to : from;
        if (k.at(0)) {
            k.sound(Id.minecraft("block.chest.open"), chest, 0.4D, back ? 1.3D : 1.1D);
        }
        if (k.at(8)) {
            k.scatter(k.block(block), back ? head : chest, 3, 0.15D, 0.03D);
            k.sound(Id.minecraft("block.chest.close"), chest, 0.35D, 1.2D);
        }
    }

    /**
     * Extra axe {@code index} of a volley leaves a tick after the one before: a bark streak runs out along its heading
     * from a warm-iron flick at the hand, chips of the haft fly after it, and it whooshes.
     */
    static void axeVolley(CueKit k) {
        int index = Math.max(0, Math.min(3, k.integer("index", 0)));
        Vec3 heading = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
        Id item = k.id("item", OAK_PLANKS);
        int age = k.age() - index;
        if (age < 0) {
            return;
        }
        Vec3 from = k.anchor();
        MotionArt.thrust(k, 0, from, from.add(heading.multiply(1.2D)), 0.05D, index, 4, BARK);
        MotionArt.thrust(k, 1, from, from.add(heading.multiply(0.5D)), 0.02D, index, 3, WARM_IRON);
        if (age >= 1) {
            TradeArt.chipsOut(k, 10, from, heading, OAK_PLANKS, TradeArt.Chips.thrown(3, 0.12D).floor(k.ground().y()), age - 1, 8);
        }
        if (age == 0) {
            k.scatter(k.item(item), from, 2, 0.05D, 0.04D);
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.3D + 0.1D * index);
        }
    }

    /** Taking up the axe runs a warm glint up its haft with a soft scrape; a full swing leaves a short bark sweep. */
    static void balancedHaft(CueKit k) {
        Vec3 heading = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
        Id item = k.id("item", OAK_PLANKS);
        Vec3 at = k.anchor();
        if (!k.flag("swing")) {
            MotionArt.thrust(k, 0, at.add(0.0D, -0.15D, 0.0D), at.add(0.0D, 0.35D, 0.0D), 0.02D, 0, 4, WARM_IRON);
            if (k.at(0)) {
                k.sound("minecraft:item.axe.scrape", 0.35D, 1.4D);
            }
            return;
        }
        Vec3 side = CueKit.side(heading);
        MotionArt.thrust(k, 0, at.add(side.multiply(0.6D)), at.subtract(side.multiply(0.6D)), 0.04D, 0, 4, BARK);
        if (k.at(0)) {
            k.scatter(k.item(item), at, 2, 0.1D, 0.03D);
        }
    }

    /**
     * A warm-iron cut opens across the armor piece and it bursts into cracks of its own material with a pitched-up
     * metal rip; a piece that drops clatters a moment later.
     */
    static void unmakingBlow(CueKit k) {
        Vec3 point = k.anchor();
        Vec3 direction = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
        boolean torn = k.flag("torn");
        boolean dropped = k.flag("dropped");
        Id item = k.id("item", STONE);
        Vec3 axis = CueKit.side(direction);
        GearMeshes.slash(k, 0, WARM_IRON, point, axis, direction, 0.4D, 50.0D, 70.0D, 0, 3);
        GearMeshes.slash(k, 1, STEEL, point, axis, direction, 0.42D, 30.0D, 70.0D, 0, 3);
        if (k.at(1)) {
            k.scatter(k.item(item), point, torn ? 10 : 5, 0.18D, 0.08D);
            k.cone(spark(k), point, direction, 25.0D, 2, 0.1D, 0.16D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.break", 0.7D, torn ? 1.5D : 1.8D);
        }
        if (dropped && k.at(4)) {
            k.sound("minecraft:item.armor.equip_iron", 0.5D, 0.8D);
        }
    }

    /** A short nick where the bane blow landed, in the target's own material, and one hot spark off the edge. */
    static void trophyForged(CueKit k) {
        String material = k.id("material", Id.adapt("flesh")).path();
        Vec3 direction = k.heading();
        Vec3 side = CueKit.side(direction);
        Vec3 slant = Vec3.UP.multiply(Math.cos(Math.toRadians(30.0D))).add(side.multiply(Math.sin(Math.toRadians(30.0D))));
        Vec3 across = slant.cross(direction).normalize();
        double strength = Math.min(Shells.ease((k.age() + 1.0D) / 1.0D), Shells.ease((10.0D - k.age()) / 5.0D));
        int tint = switch (material) {
            case "bone" -> SkillMaterial.TRAGOUL_IVORY.packed();
            case "hard" -> STEEL;
            default -> SkillMaterial.TRAGOUL_BLOOD.packed();
        };
        Vec3 face = k.anchor().subtract(direction.multiply(0.01D));
        if (material.equals("bone")) {
            k.mesh(0, WorldMeshes.card(LINE, face.subtract(across.multiply(0.15D)), new double[]{0.035D, 0.035D},
                    new double[]{0.3D, 0.0D}).axis(across).across(slant).tint(BONE_EDGE).alpha(strength));
        }
        k.mesh(1, WorldMeshes.card(LINE, face.subtract(across.multiply(0.14D)).subtract(direction.multiply(0.005D)),
                new double[]{0.025D, 0.025D}, new double[]{0.28D, 0.0D}).axis(across).across(slant).tint(tint).alpha(strength));
        if (material.equals("bone") && k.age() >= 1) {
            TradeArt.chipsOut(k, 10, face, direction.multiply(-1.0D), Id.minecraft("bone_block"),
                    TradeArt.Chips.thrown(2, 0.04D).size(0.05D, 0.07D).floor(k.groundAt(face) == null ? face.y() - 1.0D : k.groundAt(face).y()),
                    k.age() - 1, 8);
        }
        if (k.at(0)) {
            k.point(spark(k), face, direction.multiply(0.12D).add(0.0D, 0.04D, 0.0D));
            switch (material) {
                case "bone" -> k.sound("minecraft:block.bone_block.hit", 0.4D, 1.3D);
                case "hard" -> k.sound("minecraft:block.chain.hit", 0.35D, 1.3D);
                default -> k.sound("minecraft:entity.player.attack.nodamage", 0.35D, 1.3D);
            }
        }
    }

    /** A ring round the worn piece that resisted: an ember glow cooling to crust, or a soul-blue chill for wither. */
    static void hellforgedShrug(CueKit k) {
        double share = Math.max(0.0D, Math.min(1.0D, k.number("height", 0.65D)));
        boolean wither = k.flag("wither");
        boolean firstPerson = k.firstPersonActor();
        if (firstPerson && share >= 0.5D) {
            playShrugSound(k, wither);
            return;
        }
        Vec3 center = k.at(0.0D, 1.8D * share, 0.0D);
        double cool = Math.min(1.0D, k.age() / 8.0D);
        int tint = mix(wither ? SkillMaterial.NETHER_SOUL : SkillMaterial.NETHER_EMBER, SkillMaterial.NETHER_CRUST, cool);
        double alpha = (wither ? 0.4D : 0.55D) * k.envelope(1, 4) * (firstPerson ? k.nearCamera(center) : 1.0D);
        if (k.age() <= 8 && alpha > 0.0D) {
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, center, 0.36D, -0.04D, 0.04D).segments(24).tint(tint).alpha(alpha));
        }
        if (k.at(0)) {
            Vec3 away = firstPerson ? k.look().multiply(-1.0D) : k.heading();
            Vec3 out = CueKit.flat(away).lengthSquared() < 1.0E-6D ? Vec3.UP : CueKit.flat(away).normalize();
            Vec3 at = center.add(out.multiply(0.38D));
            if (wither) {
                k.cone(k.brush("adapt:ember", "minecraft:smoke").tint(SkillMaterial.NETHER_CRUST), at, new Vec3(out.x(), -0.4D, out.z()), 30.0D,
                        2, 0.02D, 0.04D);
            } else {
                k.cone(k.brush("adapt:ember", "minecraft:small_flame").tint(SkillMaterial.NETHER_EMBER), at, new Vec3(out.x(), -0.3D, out.z()),
                        35.0D, 3, 0.04D, 0.07D);
            }
        }
        playShrugSound(k, wither);
    }

    private static void playShrugSound(CueKit k, boolean wither) {
        if (k.at(0)) {
            k.sound(wither ? "minecraft:block.soul_soil.hit" : "minecraft:block.fire.extinguish", wither ? 0.35D : 0.25D, wither ? 1.1D : 1.4D);
        }
    }

    /** The netherite result taken off the smithing table: the table and the quench, behind the screen. */
    static void hellforgedTake(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.smithing_table.use", 0.6D, 0.9D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.lava.extinguish", 0.3D, 1.4D);
        }
    }

    /** One hot spark rides out ahead of the arrow; other viewers also see the bowstring quiver at the bow. */
    static void bowstringSnap(CueKit k) {
        boolean crossbow = k.flag("crossbow");
        boolean firstPerson = k.firstPersonActor();
        Vec3 origin = k.vector("origin", k.at(0.0D, 1.5D, 0.0D));
        Vec3 velocity = k.vector("velocity", k.look());
        if (k.during(0, 2)) {
            Vec3 at = origin.add(velocity.multiply(k.age() + 1.0D));
            if (!firstPerson || k.nearCamera(at, 1.5D) >= 0.99D) {
                k.point(spark(k), at, velocity.multiply(0.3D));
            }
        }
        if (!firstPerson && k.during(0, 3)) {
            Vec3 look = k.heading();
            Vec3 hand = k.at(0.0D, 1.35D, 0.0D).add(k.handSide(true).multiply(0.35D)).add(look.multiply(0.5D));
            Vec3 axis = crossbow ? CueKit.side(look) : Vec3.UP;
            Vec3 across = crossbow ? Vec3.UP : CueKit.side(look);
            double quiver = 0.03D * Math.sin(k.age() * 2.4D) * (1.0D - k.age() / 4.0D);
            double alpha = Math.min(1.0D, Shells.ease((4.0D - k.age()) / 2.0D));
            Vec3 middle = hand.add(look.multiply(quiver));
            k.mesh(0, WorldMeshes.card(LINE, middle.subtract(axis.multiply(0.35D)), new double[]{0.0075D, 0.0075D},
                    new double[]{0.7D, 0.0D}).axis(axis).across(across).tint(STRING).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound(crossbow ? "minecraft:item.crossbow.shoot" : "minecraft:entity.arrow.shoot", 0.45D, crossbow ? 1.3D : 1.35D);
        }
    }

    /** A Masterwork bow off the table: smithing, then the string set, behind the crafting screen. */
    static void bowstringForged(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.smithing_table.use", 0.6D, 1.0D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.tripwire.click_on", 0.4D, 1.5D);
        }
    }

    /** A pale-gold glint runs up the mended blade with two sparks; the wielder in first person sees only the sparks. */
    static void mendedEdge(CueKit k) {
        Vec3 look = k.heading();
        Vec3 side = k.handSide(true);
        if (k.firstPersonActor()) {
            if (k.at(1)) {
                Vec3 hand = k.at(0.0D, 1.0D, 0.0D).add(side.multiply(0.35D)).add(look.multiply(0.5D));
                k.cone(spark(k), hand, side.add(0.0D, -0.8D, 0.0D), 25.0D, 2, 0.05D, 0.08D);
            }
        } else {
            Vec3 hilt = k.at(0.0D, 1.15D, 0.0D).add(side.multiply(0.38D)).add(look.multiply(0.45D));
            double tilt = Math.toRadians(35.0D);
            Vec3 axis = look.multiply(Math.cos(tilt)).add(0.0D, Math.sin(tilt), 0.0D);
            double run = Shells.ease((k.age() + 1.0D) / 5.0D);
            Vec3 glint = hilt.add(axis.multiply(0.55D * run));
            if (k.during(0, 4)) {
                double alpha = Math.min(1.0D, Shells.ease((5.0D - k.age()) / 2.0D));
                k.mesh(0, WorldMeshes.sprite(STAR, glint, 0.09D, 0.09D).tint(SkillMaterial.SWORDS_GOLD.packed()).alpha(alpha));
            }
            if (k.during(0, 3)) {
                Vec3 base = hilt.subtract(k.anchor());
                MeshArt.taper(k, 1, 0xE8ECF0, 0.012D, 0.4D, base, base.add(axis.multiply(0.275D)), base.add(axis.multiply(0.55D)));
            }
            if (k.at(1)) {
                k.cone(spark(k), glint, side.add(0.0D, -0.8D, 0.0D), 30.0D, 2, 0.05D, 0.08D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.grindstone.use", 0.35D, 1.6D);
        }
    }

    /** A girth strap tightens round the pet in the tack's own material, its iron buckle glints and a heart rises. */
    static void fittedTack(CueKit k) {
        Vec3 heading = GearMeshes.unit(CueKit.flat(k.vector("heading", k.heading())), new Vec3(0.0D, 0.0D, 1.0D));
        double radius = Math.max(0.15D, k.number("radius", 0.4D));
        double height = k.number("height", 1.4D);
        Id piece = k.id("piece", null);
        Id species = k.id("species", Id.minecraft("horse"));
        Vec3 center = k.anchor().add(heading.multiply(radius * 0.4D));
        double pull = Shells.ease((k.age() + 1.0D) / 8.0D);
        double hoop = radius + 0.06D - 0.05D * pull;
        if (k.during(0, 7)) {
            TradeArt.strap(k, 0, center, heading, hoop, k.envelope(1, 4), tackTint(piece), tackTexture(piece));
        }
        Vec3 buckle = center.add(0.0D, hoop + 0.01D, 0.0D);
        if (k.during(2, 5)) {
            Vec3 side = CueKit.side(heading);
            k.mesh(1, WorldMeshes.card(LINE, buckle.subtract(side.multiply(0.035D)), new double[]{0.025D, 0.025D},
                    new double[]{0.07D, 0.0D}).axis(side).across(heading).tint(BUCKLE).alpha(1.0D));
            GearMeshes.glint(k, 2, BUCKLE_GLINT, buckle.add(0.0D, 0.02D, 0.0D), 0.06D, 2, 4);
        }
        if (k.at(2)) {
            k.point(spark(k), buckle, new Vec3(0.0D, 0.08D, 0.0D).add(CueKit.side(heading).multiply(0.04D)));
        }
        if (k.at(5)) {
            k.point(k.brush("minecraft:heart"), k.at(0.0D, height * 0.45D, 0.0D), new Vec3(0.0D, 0.04D, 0.0D));
        }
        if (k.at(0)) {
            k.sound(tackSound(piece, species), k.anchor(), 0.3D, 1.3D);
        }
    }

    static int tackTint(Id piece) {
        String path = piece == null ? "saddle" : piece.path();
        return switch (path) {
            case "iron_horse_armor" -> 0xC8CCD0;
            case "golden_horse_armor" -> 0xE8C35A;
            case "diamond_horse_armor" -> 0x6FD8D0;
            case "wolf_armor" -> 0xA87E6C;
            default -> 0x8A5A3A;
        };
    }

    static Id tackTexture(Id piece) {
        String path = piece == null ? "saddle" : piece.path();
        return switch (path) {
            case "iron_horse_armor" -> TradeArt.blockTexture(Id.minecraft("iron_block"));
            case "golden_horse_armor" -> TradeArt.blockTexture(Id.minecraft("gold_block"));
            case "diamond_horse_armor" -> TradeArt.blockTexture(Id.minecraft("diamond_block"));
            default -> TradeArt.STITCH;
        };
    }

    /** The equip sound for {@code piece} on {@code species}; the same table the server's fallback plays. */
    static Id tackSound(Id piece, Id species) {
        String path = piece == null ? "saddle" : piece.path();
        if (path.endsWith("_horse_armor")) {
            return Id.minecraft("entity.horse.armor");
        }
        if (path.equals("wolf_armor")) {
            return Id.minecraft("item.armor.equip_wolf");
        }
        return switch (species.path()) {
            case "camel" -> Id.minecraft("entity.camel.saddle");
            case "pig" -> Id.minecraft("entity.pig.saddle");
            case "strider" -> Id.minecraft("entity.strider.saddle");
            default -> Id.minecraft("entity.horse.saddle");
        };
    }

    /** The called pet lands: ground kicked up under it, two paw prints, and the iron tag glints at its collar. */
    static void collarCall(CueKit k) {
        Vec3 ground = k.ground();
        double yaw = Math.toRadians(k.number("yaw", 0.0D));
        Vec3 facing = new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw));
        if (k.at(0)) {
            k.scatter(k.block(k.id("ground", Id.minecraft("dirt"))), ground.add(0.0D, 0.05D, 0.0D), 4, 0.2D, 0.08D);
            Vec3 side = CueKit.side(facing);
            MeshArt.flat(k, PAWS, ground.add(side.multiply(0.12D)).subtract(facing.multiply(0.15D)), facing, 0.25D, 0.25D, 10,
                    SkillMaterial.TAMING_HIDE.packed(), 0.6D);
            MeshArt.flat(k, PAWS, ground.subtract(side.multiply(0.12D)).add(facing.multiply(0.05D)), facing, 0.25D, 0.25D, 10,
                    SkillMaterial.TAMING_HIDE.packed(), 0.6D);
        }
        Vec3 neck = k.at(0.0D, k.number("neck", 0.6D), 0.0D).add(facing.multiply(k.number("front", 0.3D)));
        GearMeshes.glint(k, 0, BUCKLE, neck, 0.08D, 2, 5);
    }

    /** A linen ring opens at the punch with one warm-iron stitch per combo step, gone by the third tick. */
    static void stitchedCombo(CueKit k) {
        if (k.age() > 3) {
            return;
        }
        Vec3 facing = GearMeshes.unit(k.vector("direction", k.heading()), new Vec3(0.0D, 0.0D, 1.0D));
        double grown = (k.age() + 1.0D) / 4.0D;
        double radius = 0.12D + 0.16D * grown;
        double alpha = Math.max(0.0D, 1.0D - k.age() / 3.0D);
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, k.anchor(), radius - 0.03D, radius).axis(facing).segments(24)
                .tint(SkillMaterial.UNARMED_LINEN.packed()).alpha(alpha));
        int steps = Math.max(1, Math.min(8, k.integer("steps", 3)));
        Vec3 side = CueKit.side(facing);
        Vec3 up = facing.cross(side).normalize();
        up = up.y() < 0.0D ? up.multiply(-1.0D) : up;
        for (int step = 0; step < steps; step++) {
            double angle = Math.PI * (step + 1.0D) / (steps + 1.0D);
            Vec3 spoke = side.multiply(Math.cos(angle)).add(up.multiply(Math.sin(angle)));
            Vec3 tangent = side.multiply(-Math.sin(angle)).add(up.multiply(Math.cos(angle)));
            Vec3 at = k.anchor().add(spoke.multiply(radius - 0.015D)).subtract(tangent.multiply(0.03D)).subtract(facing.multiply(0.002D));
            k.mesh(1 + step, WorldMeshes.card(LINE, at, new double[]{0.0075D, 0.0075D}, new double[]{0.06D, 0.0D}).axis(tangent)
                    .across(spoke).tint(WARM_IRON).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wool.hit", 0.3D, 1.2D);
        }
    }

    /** A hot-iron forge spark. */
    private static CueKit.Brush spark(CueKit k) {
        return k.brush("adapt:forge_spark").tint(SkillMaterial.CRAFTING_WARM_IRON);
    }

    private static int mix(Rgb from, Rgb to, double share) {
        double t = Math.max(0.0D, Math.min(1.0D, share));
        int red = (int) Math.round(from.red() + (to.red() - from.red()) * t);
        int green = (int) Math.round(from.green() + (to.green() - from.green()) * t);
        int blue = (int) Math.round(from.blue() + (to.blue() - from.blue()) * t);
        return new Rgb(red, green, blue).packed();
    }

    /**
     * Cut for Motion: the hit passes through a puff of air where it would have landed, a warm-iron scrape crosses the
     * armor at that point and chips of the chestplate flick off toward the attacker.
     */
    static void cutForMotion(CueKit k) {
        Vec3 from = CueKit.flat(k.vector("from", k.heading()));
        Vec3 toward = from.lengthSquared() < 1.0E-4D ? CueKit.flat(k.heading()) : from.normalize();
        Vec3 contact = k.anchor().add(toward.multiply(0.6D)).add(0.0D, 1.1D, 0.0D);
        Vec3 side = CueKit.side(toward);
        if (!k.firstPersonActor()) {
            MotionArt.gust(k, 0, contact, toward, 0.1D, 0.5D, 0, 6, SkillMaterial.AGILITY_AIR.packed());
        }
        MotionArt.thrust(k, 1, contact.add(side.multiply(0.3D)).add(0.0D, 0.15D, 0.0D),
                contact.subtract(side.multiply(0.3D)).add(0.0D, -0.15D, 0.0D), 0.03D, 0, 3, WARM_IRON);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:cloud"), contact, 3, 0.1D, 0.02D);
            k.sound("minecraft:item.armor.equip_leather", 0.7D, 1.7D);
            k.sound("minecraft:entity.breeze.jump", 0.5D, 1.3D);
        }
        if (k.at(1)) {
            k.cone(k.item(k.id("chip", LEATHER)), contact, toward, 40.0D, 4, 0.05D, 0.12D);
        }
    }

    /**
     * Catwalk: a walkway plank lands with a warm-iron tool seam across its top and leather dust kicked off it; a
     * crumbling plank breaks into chips of its own wood that fall away.
     */
    static void catwalk(CueKit k) {
        Vec3 center = k.anchor();
        Id block = k.id("block", OAK_PLANKS);
        if (k.flag("crumble")) {
            TradeArt.chipsOut(k, 0, center, new Vec3(0.0D, -1.0D, 0.0D), block, TradeArt.Chips.thrown(5, 0.05D), k.age(), 8);
            if (k.at(0)) {
                k.scatter(k.block(block), center, 4, 0.25D, 0.03D);
            }
            return;
        }
        Vec3 top = center.add(0.0D, 0.52D, 0.0D);
        Vec3 along = CueKit.flat(k.heading());
        Vec3 axis = along.lengthSquared() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : along.normalize();
        MotionArt.thrust(k, 0, top.subtract(axis.multiply(0.45D)), top.add(axis.multiply(0.45D)), 0.03D, 0, 4, WARM_IRON);
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.AGILITY_LEATHER, 0.8F), top, 3, 0.2D, 0.01D);
        }
    }

    /**
     * Wound Spring: an iron ring snaps open where the spring let go and stays there as the body leaves, iron nugget
     * crumbs drop out of it and a thin air streak trails back from the dash.
     */
    static void woundSpring(CueKit k) {
        Vec3 heading = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 direction = heading.lengthSquared() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : heading.normalize();
        Vec3 behind = k.vector("contact", k.anchor().subtract(direction.multiply(0.5D)).add(0.0D, 0.9D, 0.0D));
        double open = Shells.ease((k.age() + 1.0D) / 4.0D);
        double alpha = k.envelope(1, 6) * k.firstPersonFade(behind);
        k.mesh(0, WorldMeshes.disc(EDGE_RING, behind, 0.26D + 0.16D * open, 0.42D + 0.20D * open).axis(direction)
                .segments(32).tint(SkillMaterial.CRAFTING_COLD_IRON.packed()).alpha(alpha));
        MotionArt.thrust(k, 1, behind, behind.subtract(direction.multiply(1.2D)), 0.05D, 0, 4,
                SkillMaterial.AGILITY_AIR.packed());
        if (k.at(0)) {
            k.scatter(k.item(IRON_NUGGET), behind, 5, 0.2D, 0.04D);
            k.sound("minecraft:block.iron_trapdoor.close", 0.8D, 1.6D);
        }
    }

    /**
     * Spare Strap: a warm-iron strap whips across the off hand, leather flecks flick off it and the spare's slate rim
     * closes round the arm as it locks in.
     */
    static void spareStrap(CueKit k) {
        Vec3 heading = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
        Vec3 at = k.anchor();
        Vec3 side = CueKit.side(heading);
        MotionArt.thrust(k, 0, at.add(side.multiply(0.3D)).add(0.0D, 0.2D, 0.0D),
                at.subtract(side.multiply(0.3D)).add(0.0D, -0.2D, 0.0D), 0.03D, 0, 4, WARM_IRON);
        double close = Shells.ease((k.age() + 1.0D) / 4.0D);
        double alpha = k.envelope(1, 5) * k.firstPersonFade(at);
        k.mesh(1, WorldMeshes.disc(EDGE_RING, at, 0.42D - 0.12D * close, 0.48D - 0.12D * close).axis(heading)
                .segments(32).tint(SLATE).alpha(alpha));
        if (k.at(0)) {
            k.cone(k.item(LEATHER), at, side, 35.0D, 4, 0.05D, 0.12D);
            k.sound("minecraft:item.armor.equip_generic", 0.8D, 1.0D);
        }
        if (k.at(2)) {
            k.scatter(k.item(k.id("item", SHIELD)), at, 2, 0.1D, 0.03D);
            k.sound("minecraft:item.shield.block", 0.6D, 1.6D);
        }
    }

    /**
     * Tower Brace: when the feet set, a slate ring settles round them with iron crumbs; a hit taken off the front
     * throws warm-iron sparks off the rim on that side with a low clang, and a turned shot leaves a short streak.
     */
    static void towerBrace(CueKit k) {
        Vec3 feet = k.anchor();
        if ("brace".equals(k.args().text("kind", "block"))) {
            double settle = Shells.ease((k.age() + 1.0D) / 5.0D);
            double radius = 0.9D - 0.2D * settle;
            k.mesh(0, WorldMeshes.disc(EDGE_RING, feet.add(0.0D, 0.05D, 0.0D), radius - 0.06D, radius).axis(Vec3.UP)
                    .segments(40).tint(SLATE).alpha(k.envelope(3, 5)));
            if (k.at(0)) {
                k.ring(k.block(IRON_BLOCK), feet.add(0.0D, 0.1D, 0.0D), radius, 8, 0.02D, 0.03D);
            }
            return;
        }
        Vec3 from = CueKit.flat(k.vector("from", k.heading()));
        Vec3 toward = from.lengthSquared() < 1.0E-4D ? CueKit.flat(k.heading()) : from.normalize();
        Vec3 rim = feet.add(toward.multiply(0.55D)).add(0.0D, 1.1D, 0.0D);
        k.mesh(0, WorldMeshes.disc(EDGE_RING, rim, 0.3D, 0.36D).axis(toward).segments(24).tint(SLATE)
                .alpha(k.envelope(1, 6) * k.firstPersonFade(rim)));
        if (k.at(0)) {
            k.arc(spark(k), rim, toward, 0.05D, 120.0D, 6, 0.2D, 0.1D);
            k.sound("minecraft:item.shield.block", 0.9D, 0.7D);
        }
        if (k.flag("deflect")) {
            MotionArt.thrust(k, 1, rim, rim.add(toward.multiply(1.4D)).add(0.0D, 0.2D, 0.0D), 0.03D, 1, 4, WARM_IRON);
        }
    }

    /**
     * Rim Throw: the throw leaves a warm-iron streak along the aim with a whir; each hit throws sparks off the rim and a
     * slate ring flashes at the contact with a clang; a catch snaps a small ring shut at the arm.
     */
    static void rimThrow(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 direction = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
        int index = Math.max(0, Math.min(4, k.integer("index", 0)));
        switch (k.args().text("kind", "hit")) {
            case "throw" -> {
                MotionArt.thrust(k, 0, at, at.add(direction.multiply(1.5D)), 0.04D, 0, 4, WARM_IRON);
                if (k.at(0)) {
                    k.sound("minecraft:item.trident.throw", 0.8D, 1.4D);
                }
            }
            case "caught" -> {
                double close = Shells.ease((k.age() + 1.0D) / 3.0D);
                k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.3D - 0.1D * close, 0.35D - 0.1D * close).axis(direction)
                        .segments(24).tint(SLATE).alpha(k.envelope(1, 4) * k.firstPersonFade(at)));
                if (k.at(0)) {
                    k.sound("minecraft:item.shield.block", 0.5D, 1.6D);
                }
            }
            default -> {
                boolean blocked = "blocked".equals(k.args().text("kind", "hit"));
                k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.25D, 0.32D + 0.03D * index).axis(direction).segments(24)
                        .tint(blocked ? WARM_IRON : SLATE).alpha(k.envelope(1, 5)));
                if (k.at(0)) {
                    k.cone(spark(k), at, direction.multiply(-1.0D), 40.0D, blocked ? 3 : 6, 0.1D, 0.2D);
                    k.sound("minecraft:item.shield.block", 0.8D, blocked ? 0.8D : 1.3D);
                }
            }
        }
    }
}
