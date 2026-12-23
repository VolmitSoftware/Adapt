package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Unarmed mutation cues whose look was rebuilt: the Unarmed action in linen, the partner's material in what it
 * leaves on the target, the ground or the player.
 */
final class UnarmedPairCues {
    static final int BLOOD = SkillMaterial.TRAGOUL_BLOOD.packed();
    static final int WITHERED = BrewDrops.mix(SkillMaterial.TRAGOUL_BLOOD, new Rgb(0, 0, 0), 0.58D);
    static final int IVORY = SkillMaterial.TRAGOUL_IVORY.packed();
    static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    static final int SLATE = SkillMaterial.BLOCKING_SLATE.packed();
    static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    static final int BRASS = SkillMaterial.CHRONOS_BRASS.packed();
    static final int SAND = SkillMaterial.CHRONOS_SAND.packed();
    static final int RUNE = SkillMaterial.GOLEMANCY_RUNE.packed();
    static final int COPPER = SkillMaterial.GOLEMANCY_COPPER.packed();
    static final int LEAF = SkillMaterial.HERBALISM_LEAF.packed();
    static final int GREEN_LIGHT = SkillMaterial.RANGED_LIGHT.packed();
    static final int SMOKE = SkillMaterial.STEALTH_SMOKE.packed();
    static final int SMOKE_LIGHT = SkillMaterial.STEALTH_WOOL.packed();
    static final int HIDE = SkillMaterial.TAMING_HIDE.packed();
    static final int BITE = BrewDrops.mix(SkillMaterial.HUNTER_HIDE, new Rgb(0, 0, 0), 0.65D);
    static final int BARK = SkillMaterial.AXES_BARK.packed();
    static final int EXPERIENCE = SkillMaterial.ENCHANTING_EXPERIENCE.packed();
    /** Ticks the plague seed's droplets and pool last. */
    static final int SEED_TICKS = 30;
    /** Where the in-view parry arc sits from the first-person camera: ahead, toward the main hand, down. */
    static final double PARRY_AHEAD = 1.4D;
    static final double PARRY_SIDE = 0.6D;
    static final double PARRY_DROP = 0.55D;
    private static final Id ITEM_PARTICLE = Id.minecraft("item");

    private UnarmedPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("plague_seed", SEED_TICKS, UnarmedPairCues::plagueSeed);
        cues.cue("plague_spread", 10, UnarmedPairCues::plagueSpread);
        cues.timed("plague_carrier", 100, UnarmedPairCues::plagueCarrier);
        cues.cue("updraft_knuckles", 10, UnarmedPairCues::updraftKnuckles);
        cues.cue("hook_slide", 10, UnarmedPairCues::hookSlide);
        cues.cue("running_count", 8, UnarmedPairCues::runningCount);
        cues.cue("iron_parry", 8, UnarmedPairCues::ironParry);
        cues.timed("riposte_wrap", 60, UnarmedPairCues::riposteWrap);
        cues.cue("iron_retort", 6, UnarmedPairCues::ironRetort);
        cues.timed("hung", 48, UnarmedPairCues::hung);
        cues.cue("snare_sprout", 8, UnarmedPairCues::snareSprout);
        cues.cue("snare_release", 8, UnarmedPairCues::snareRelease);
        cues.cue("banked", 60, UnarmedPairCues::banked);
        cues.cue("banked_hit", 8, UnarmedPairCues::bankedHit);
        cues.cue("smoke_clap", 14, UnarmedPairCues::smokeClap);
        cues.cue("pack_lunge", 10, UnarmedPairCues::packLunge);
        cues.cue("pack_bite", 8, UnarmedPairCues::packBite);
        cues.cue("guard_break", 9, UnarmedPairCues::guardBreak);
        cues.timed("guard_down", 60, UnarmedPairCues::guardDown);
        cues.cue("guard_return", 5, UnarmedPairCues::guardReturn);
        cues.cue("pickpocket_crumble", 8, UnarmedPairCues::pickpocketCrumble);
        cues.cue("stripping", 10, UnarmedPairCues::stripping);
    }

    /** Plague Clap: three drops of blood thrown off the struck side fall and pool at the creature's feet. */
    static void plagueSeed(CueKit k) {
        Vec3 away = k.heading();
        Vec3 side = CueKit.side(away);
        boolean wither = k.flag("wither");
        int blood = wither ? WITHERED : BLOOD;
        Vec3 from = k.anchor();
        double floor = UnarmedArt.floorY(k, from);
        Vec3 middle = away.multiply(0.12D).add(0.0D, 0.04D, 0.0D);
        for (int drop = 0; drop < 3; drop++) {
            Vec3 velocity = middle.add(side.multiply((drop - 1) * 0.035D)).add(0.0D, drop * 0.01D, 0.0D);
            BrewDrops.fling(k, drop, blood, from, velocity, 0.05D, 0.12D, 0, floor, 20, 0.9D);
        }
        if (wither) {
            for (int fleck = 0; fleck < 2; fleck++) {
                Vec3 velocity = middle.add(side.multiply(fleck == 0 ? 0.06D : -0.06D)).add(0.0D, 0.03D, 0.0D);
                BrewDrops.fling(k, 3 + fleck, IVORY, from, velocity, 0.03D, 0.04D, 0, floor, 12, 0.9D);
            }
        }
        Vec3 pool = UnarmedArt.fall(from, middle, SEED_TICKS, floor).add(0.0D, 0.015D, 0.0D);
        int age = k.age();
        if (age >= 8) {
            double radius = age < 10 ? 0.3D * (age - 7) / 3.0D : 0.3D * (SEED_TICKS - age) / (SEED_TICKS - 10.0D);
            if (radius > 0.005D) {
                k.mesh(5, WorldMeshes.disc(GearMeshes.SPLAT, pool, 0.0D, radius).segments(16).turn(GearMeshes.lay(pool))
                        .tint(blood).alpha(0.8D));
            }
        }
        if (k.at(0) && k.integer("index", 0) < 3) {
            k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.4D, 0.9D);
        }
    }

    /** Plague Clap spreading: a thin miasma creeps along the ground from the sick creature to the one it infects. */
    static void plagueSpread(CueKit k) {
        Vec3 to = k.vector("to", null);
        if (k.at(0) && k.flag("first")) {
            k.sound("minecraft:block.sculk.spread", 0.5D, 1.0D);
        }
        if (to == null) {
            return;
        }
        Vec3 from = k.anchor();
        Vec3 path = CueKit.flat(to.subtract(from));
        if (path.lengthSquared() < 0.01D) {
            return;
        }
        Vec3 side = CueKit.side(path);
        int age = k.age();
        double creep = Math.min(1.0D, (age + 1) / 4.0D);
        double alpha = 0.35D * (age < 6 ? 1.0D : Math.max(0.0D, (10 - age) / 4.0D));
        int segments = 8;
        for (int segment = 0; segment < segments; segment++) {
            double u0 = segment / (double) segments;
            if (u0 >= creep) {
                break;
            }
            double u1 = Math.min((segment + 1) / (double) segments, creep);
            Vec3 a = miasma(k, from, to, side, u0);
            Vec3 b = miasma(k, from, to, side, u1);
            Vec3 mid = a.add(b).multiply(0.5D);
            double width = 0.14D - 0.1D * (u0 + u1) * 0.5D;
            double strength = alpha * k.nearCamera(mid);
            if (strength > 0.0D && b.subtract(a).lengthSquared() > 1.0E-6D) {
                k.mesh(segment, UnarmedArt.card(mid, b.subtract(a), side, b.subtract(a).length(), width).tint(BLOOD).alpha(strength));
            }
        }
    }

    private static Vec3 miasma(CueKit k, Vec3 from, Vec3 to, Vec3 side, double u) {
        Vec3 at = from.add(to.subtract(from).multiply(u)).add(side.multiply(0.1D * Math.sin(Math.PI * u)));
        return new Vec3(at.x(), UnarmedArt.floorY(k, at.add(0.0D, 0.5D, 0.0D)) + 0.15D, at.z());
    }

    /** A plague carrier drips a drop of blood from mid-body every 16 ticks, each leaving a small stain that dries. */
    static void plagueCarrier(CueKit k) {
        double height = k.number("height", 1.8D);
        Vec3 body = k.anchor().add(0.0D, height * 0.5D, 0.0D);
        double floor = UnarmedArt.floorY(k, k.anchor().add(0.0D, 0.5D, 0.0D));
        double alpha = 0.85D * k.firstPersonFade(body);
        int cycle = k.age() / 16;
        for (int c = Math.max(0, cycle - 1); c <= cycle; c++) {
            BrewDrops.fling(k, c % 2, BLOOD, body, new Vec3(0.0D, -0.02D, 0.0D), 0.04D, 0.1D, c * 16, floor, 10, alpha);
        }
    }

    /**
     * Updraft Knuckles: a linen dent ring and a knuckle spark where the punch lands, and a ring of pale air blowing out
     * under the hitter's feet as the fall stops. A lifted creature gets a small air ring under it too.
     */
    static void updraftKnuckles(CueKit k) {
        Vec3 contact = k.vector("contact", k.anchor());
        Vec3 toward = contact.subtract(k.anchor());
        Vec3 facing = CueKit.flat(toward).lengthSquared() > 1.0E-6D ? CueKit.flat(toward).normalize() : k.heading();
        double near = k.firstPersonFade(contact);
        UnarmedArt.dent(k, 0, contact, facing, 0.08D, 0.26D, 3, 0.03D, UnarmedArt.LINEN, 0.85D * near, 7);
        MotionArt.gust(k, 1, k.anchor().add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.2D, 0.9D, 0, 9, AIR);
        if (k.flag("lifted")) {
            MotionArt.gust(k, 2, contact.add(0.0D, -0.6D, 0.0D), Vec3.UP, 0.1D, 0.5D, 1, 7, AIR);
        }
        if (k.at(0)) {
            if (near > 0.0D) {
                k.point(k.brush("adapt:knuckle_spark", "minecraft:crit"), contact, facing.multiply(-0.05D));
            }
            k.sound("minecraft:entity.player.attack.strong", 0.6D, 1.0D);
            k.sound("minecraft:entity.breeze.jump", 0.3D, 1.2D);
        }
    }

    /**
     * Hook Slide: a linen dent ring where the sprint punch lands on the swept creature, a pale-air streak laid on the
     * ground along the slide, and leather-brown dust kicked up at the creature's feet.
     */
    static void hookSlide(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 back = heading.multiply(-1.0D);
        Vec3 side = CueKit.side(heading);
        Vec3 contact = k.anchor();
        Vec3 feet = contact.add(0.0D, k.number("floor", -0.6D), 0.0D);
        Vec3 ground = k.groundAt(feet);
        Vec3 floor = ground == null ? feet : ground;
        UnarmedArt.dent(k, 0, contact, back, 0.1D, 0.3D, 3, 0.035D, UnarmedArt.LINEN, 0.85D * k.firstPersonFade(contact), 7);
        double length = 0.4D + 0.8D * Shells.ease(Math.min(1.0D, (k.age() + 1) / 4.0D));
        double fade = 0.35D * (1.0D - k.age() / 10.0D);
        k.mesh(1, UnarmedArt.card(floor.add(back.multiply(0.3D + length * 0.5D)).add(0.0D, 0.02D, 0.0D), back, side, length, 0.2D)
                .tint(AIR).alpha(fade));
        if (k.at(0)) {
            CueKit.Brush dust = k.dust(SkillMaterial.AGILITY_LEATHER, 0.8F);
            for (int mote = 0; mote < 4; mote++) {
                k.point(dust, floor.add(side.multiply((mote - 1.5D) * 0.15D)).add(0.0D, 0.05D, 0.0D),
                        heading.multiply(0.04D).add(side.multiply((mote - 1.5D) * 0.02D)).add(0.0D, 0.05D, 0.0D));
            }
            k.sound("minecraft:entity.player.attack.knockback", 0.9D, 1.0D);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.gravel.break", 0.5D, 1.0D);
        }
    }

    /**
     * Running Count: a knuckle spark at the main hand with a linen dent ring that grows as the combo nears its cap, and a
     * short pale-air tail behind the hand. For other viewers the ring is larger and faces them.
     */
    static void runningCount(CueKit k) {
        Vec3 hand = k.handPoint(true);
        Vec3 forward = UnarmedArt.forward(k);
        boolean own = k.firstPersonActor();
        double near = k.firstPersonFade(hand);
        double share = Math.min(1.0D, k.integer("stacks", 1) / (double) Math.max(1, k.integer("cap", 1)));
        double size = own ? 1.0D : 2.5D;
        Vec3 facing = own || k.camera() == null ? forward : k.camera().position().subtract(hand);
        UnarmedArt.dent(k, 0, hand, facing, 0.04D * size, (0.08D + 0.1D * share) * size, 3, own ? 0.02D : 0.05D, UnarmedArt.LINEN,
                (own ? 0.7D : 0.9D) * near, own ? 6 : 8);
        double fade = 0.3D * near * (1.0D - k.age() / 8.0D);
        k.mesh(1, UnarmedArt.card(hand.subtract(forward.multiply(0.2D)), forward, Vec3.UP, 0.3D, 0.04D).tint(AIR).alpha(fade));
        if (k.at(0)) {
            if (near > 0.0D) {
                k.point(k.brush("adapt:knuckle_spark", "minecraft:crit"), hand, forward.multiply(-0.04D));
            }
            k.sound("minecraft:ui.button.click", 0.2D, 1.6D);
        }
    }

    /**
     * Iron Guard's parry: a short slate and blue-glass deflection arc with three steel sparks. In first person it sits
     * low and to the main-hand side of the crosshair; for everyone else it flares at the forearm toward the attacker.
     */
    static void ironParry(CueKit k) {
        Vec3 toward = CueKit.flat(UnarmedCues.offset(k));
        toward = toward.lengthSquared() > 1.0E-6D ? toward.normalize() : UnarmedArt.forward(k);
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.8D, 1.4D);
        }
        if (k.at(1)) {
            k.sound("minecraft:item.armor.equip_iron", 0.5D, 1.1D);
        }
        Vec3 view = parryView(k);
        if (view != null) {
            CueKit.Camera camera = k.camera();
            parryArc(k, view, camera.forward().multiply(-1.0D), camera.up(), 0.18D, 0.035D, 1.0D);
            if (k.at(0)) {
                k.cone(k.brush("steel_spark"), view, toward, 35.0D, 3, 0.05D, 0.1D);
            }
            return;
        }
        Vec3 contact = k.anchor().add(0.0D, 1.2D, 0.0D).add(toward.multiply(0.45D)).add(k.handSide(true).multiply(0.25D));
        parryArc(k, contact, toward, Vec3.UP, 0.42D, 0.07D, k.nearCamera(contact));
        Vec3 forearm = UnarmedArt.forearm(k, true);
        UnarmedArt.fallingCard(k, 3, forearm, k.handSide(true).multiply(0.05D).add(0.0D, 0.06D, 0.0D), 0.14D, 0.03D,
                UnarmedArt.floorY(k, forearm), 0, 8, UnarmedArt.LINEN, 0.9D);
        if (k.at(0)) {
            k.cone(k.brush("steel_spark"), contact, toward, 35.0D, 3, 0.1D, 0.2D);
        }
    }

    /** The in-view parry point for the first-person defender, or null for anyone else. */
    static Vec3 parryView(CueKit k) {
        CueKit.Camera camera = k.camera();
        Vec3 hand = k.handView(true);
        if (!k.firstPersonActor() || camera == null || hand == null) {
            return null;
        }
        double sign = hand.subtract(camera.position()).dot(camera.right()) >= 0.0D ? 1.0D : -1.0D;
        return camera.position().add(camera.forward().multiply(PARRY_AHEAD)).add(camera.right().multiply(sign * PARRY_SIDE))
                .add(camera.up().multiply(-PARRY_DROP));
    }

    /** A 110 degree arc round {@code center} facing {@code normal}, centred on {@code up}, sweeping out over 5 ticks and fading over 3. */
    private static void parryArc(CueKit k, Vec3 center, Vec3 normal, Vec3 up, double radius, double width, double strength) {
        int age = k.age();
        if (age >= 8 || strength <= 0.0D) {
            return;
        }
        double span = Math.toRadians(110.0D);
        double shown = span * Shells.ease(Math.min(1.0D, (age + 1) / 5.0D));
        double fade = age < 5 ? 1.0D : (8 - age) / 3.0D;
        double start = arcAngle(normal, up) - span * 0.5D;
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, center, radius - width * 0.4D, radius).axis(normal).segments(16).turn(start)
                .sweep(0.0D, shown).tint(SLATE).alpha(0.9D * fade * strength));
        k.mesh(1, WorldMeshes.disc(MeshArt.BAND, center, radius - width, radius - width * 0.4D).axis(normal).segments(16).turn(start)
                .sweep(0.0D, shown).tint(GLASS).alpha(0.45D * fade * strength));
    }

    /** The disc angle round {@code normal} that points along {@code up}. */
    private static double arcAngle(Vec3 normal, Vec3 up) {
        Vec3 axis = UnarmedArt.unit(normal);
        Vec3 side = Math.abs(axis.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : UnarmedArt.unit(new Vec3(axis.z(), 0.0D, -axis.x()));
        Vec3 front = axis.cross(side);
        return Math.atan2(up.dot(front), up.dot(side));
    }

    /** Iron Guard's loaded riposte: a linen wrap with a blue-glass knuckle plate on the main hand. Third person only. */
    static void riposteWrap(CueKit k) {
        if (k.firstPersonActor()) {
            return;
        }
        Vec3 forward = UnarmedArt.forward(k);
        Vec3 at = UnarmedArt.forearm(k, true);
        double in = Math.min(1.0D, (k.age() + 1) / 3.0D);
        UnarmedArt.wrap(k, 0, at, forward.add(0.0D, -0.35D, 0.0D), 0.065D, 0.2D, 2, UnarmedArt.LINEN, 0.85D * in);
        Vec3 knuckles = at.add(forward.multiply(0.13D)).add(0.0D, 0.02D, 0.0D);
        k.mesh(1, UnarmedArt.card(knuckles, k.handSide(true), Vec3.UP.add(forward.multiply(0.3D)), 0.1D, 0.06D).tint(GLASS)
                .alpha(0.3D * in));
    }

    /** Iron Guard's retaliation: a small slate dent ring on the attacker where the returned blow lands, two sparks glancing off. */
    static void ironRetort(CueKit k) {
        Vec3 facing = k.vector("direction", k.heading()).multiply(-1.0D);
        UnarmedArt.dent(k, 0, k.anchor(), facing, 0.1D, 0.22D, 3, 0.025D, SLATE, 0.7D, 5);
        UnarmedArt.dent(k, 1, k.anchor(), facing, 0.07D, 0.19D, 3, 0.02D, GLASS, 0.25D, 5);
        if (k.at(0)) {
            Vec3 side = CueKit.side(facing);
            k.point(k.brush("steel_spark"), k.anchor(), side.multiply(0.15D).add(0.0D, 0.04D, 0.0D));
            k.point(k.brush("steel_spark"), k.anchor(), side.multiply(-0.15D).add(0.0D, 0.04D, 0.0D));
            k.sound("minecraft:entity.player.attack.strong", 0.5D, 1.1D);
        }
    }

    /**
     * Hung Throw: an amber-glass shell holds the creature while a brass hand sweeps once round its waist and sand trickles
     * inside; on the tick it drops the shell cracks into shards that fall and fade.
     */
    static void hung(CueKit k) {
        int hold = Math.max(1, k.integer("hold", Math.max(1, k.lifetime() - 8)));
        double height = k.number("height", 1.8D);
        Vec3 middle = k.anchor().add(0.0D, height * 0.5D, 0.0D);
        double radius = Math.max(0.55D, 0.6D * height);
        int age = k.age();
        if (k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.4D, 1.6D);
        }
        if (age < hold) {
            shell(k, middle, radius);
            double ring = radius * 0.9D;
            k.mesh(1, WorldMeshes.disc(MeshArt.BAND, middle, ring - 0.03D, ring).segments(24).tint(BRASS).alpha(0.8D));
            double angle = Math.PI * 2.0D * (age + 1.0D) / hold;
            Vec3 hand = new Vec3(Math.cos(angle), 0.0D, -Math.sin(angle));
            k.mesh(2, UnarmedArt.card(middle.add(hand.multiply(0.175D)).add(0.0D, 0.01D, 0.0D), hand, CueKit.side(hand), 0.35D, 0.04D)
                    .tint(BRASS).alpha(0.9D));
            if (k.every(4)) {
                k.point(k.block(Id.minecraft("sand")), middle.add(0.0D, radius * 0.7D, 0.0D), new Vec3(0.0D, -0.04D, 0.0D));
            }
            return;
        }
        if (age == hold) {
            k.sound("minecraft:block.amethyst_cluster.break", 0.5D, 1.2D);
        }
        double floor = UnarmedArt.floorY(k, k.anchor().add(0.0D, 0.5D, 0.0D));
        for (int shard = 0; shard < 6; shard++) {
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), shard * 60.0D + 15.0D);
            Vec3 from = middle.add(out.multiply(radius * 0.9D)).add(0.0D, (shard % 3 - 1) * radius * 0.4D, 0.0D);
            UnarmedArt.fallingCard(k, 3 + shard, from, out.multiply(0.05D).add(0.0D, 0.02D, 0.0D), 0.14D, 0.08D, floor, hold, hold + 8,
                    SAND, 0.4D);
        }
    }

    /** The hung shell: faded as the camera nears its surface, and only its far half once the camera is inside. */
    private static void shell(CueKit k, Vec3 middle, double radius) {
        double alpha = 0.16D * Math.min(1.0D, (k.age() + 1) / 4.0D);
        CueKit.Camera camera = k.camera();
        if (camera == null) {
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, middle, radius, 8, 0.0D, 1.0D).segments(16).tint(SAND).alpha(alpha));
            return;
        }
        Vec3 out = camera.position().subtract(middle);
        double distance = out.length();
        Vec3 surface = middle.add(UnarmedArt.unit(out).multiply(radius));
        double strength = alpha * k.nearCamera(surface);
        if (distance < radius + 0.2D) {
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, middle, radius, 8, 0.0D, 0.5D).axis(UnarmedArt.unit(out.multiply(-1.0D)))
                    .segments(16).tint(SAND).alpha(alpha));
            return;
        }
        if (strength > 0.0D) {
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, middle, radius, 8, 0.0D, 1.0D).segments(16).tint(SAND).alpha(strength));
        }
    }

    /** Snaring Finish: four grass tufts spring up just outside the bramble round the creature's feet. */
    static void snareSprout(CueKit k) {
        Vec3 base = k.ground();
        int age = k.age();
        double grow = Math.min(1.0D, (age + 1) / 3.0D);
        double alpha = age < 5 ? 1.0D : Math.max(0.0D, (8 - age) / 3.0D);
        double lean = Math.toRadians(15.0D);
        for (int tuft = 0; tuft < 4; tuft++) {
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), tuft * 90.0D);
            Vec3 root = base.add(out.multiply(0.6D));
            Vec3 blade = out.multiply(Math.sin(lean)).add(0.0D, Math.cos(lean), 0.0D).multiply(0.35D * grow);
            Vec3[] points = {Vec3.ZERO, blade.multiply(0.55D).add(out.multiply(0.01D)), blade};
            k.mesh(tuft, WorldMeshes.ribbon(MeshArt.BAND, root, points, new double[]{0.06D, 0.04D, 0.002D}).tint(LEAF).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.vine.step", 0.7D, 0.9D);
            k.sound("minecraft:block.grass.place", 0.6D, 0.8D);
        }
    }

    /** Snaring Finish letting go: four leaf cards drift down from shin height. */
    static void snareRelease(CueKit k) {
        Vec3 shin = k.anchor().add(0.0D, 0.4D, 0.0D);
        double floor = UnarmedArt.floorY(k, shin);
        for (int leaf = 0; leaf < 4; leaf++) {
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), leaf * 90.0D + 45.0D);
            UnarmedArt.fallingCard(k, leaf, shin.add(out.multiply(0.25D)), out.multiply(0.02D).add(0.0D, 0.01D, 0.0D), 0.08D, 0.05D,
                    floor, 0, 8, LEAF, 0.9D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.grass.break", 0.4D, 1.2D);
        }
    }

    /** Banked Combo: the banked arrow trails a linen wrap ribbon, longer and brighter the more stacks were banked. */
    static void banked(CueKit k) {
        Vec3 motion = k.motion();
        if (motion.lengthSquared() < 0.01D) {
            return;
        }
        int stacks = Math.max(1, Math.min(5, k.integer("stacks", 1)));
        double length = bankedLength(stacks);
        Vec3 back = motion.normalize().multiply(-1.0D);
        double alpha = (0.5D + 0.08D * stacks) * (k.age() < 3 ? k.nearCamera(k.anchor()) : 1.0D);
        Vec3 middle = back.multiply(length * 0.5D);
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), new Vec3[]{Vec3.ZERO, middle}, new double[]{0.06D, 0.035D})
                .tint(UnarmedArt.LINEN).alpha(alpha));
        k.mesh(1, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), new Vec3[]{middle, back.multiply(length)}, new double[]{0.035D, 0.002D})
                .tint(GREEN_LIGHT).alpha(alpha * 0.8D));
    }

    static double bankedLength(int stacks) {
        return 0.4D + 0.12D * Math.max(1, Math.min(5, stacks));
    }

    /** Banked Combo's hit: a small linen dent ring at the contact point and two fletching cards shed from it. */
    static void bankedHit(CueKit k) {
        int stacks = Math.max(1, Math.min(5, k.integer("stacks", 1)));
        Vec3 along = k.vector("direction", k.heading());
        UnarmedArt.dent(k, 0, k.anchor(), along.multiply(-1.0D), 0.12D, bankedRing(stacks), 3, 0.025D, UnarmedArt.LINEN, 0.7D, 6);
        double floor = UnarmedArt.floorY(k, k.anchor());
        Vec3 side = CueKit.side(along);
        for (int card = 0; card < 2; card++) {
            Vec3 velocity = side.multiply(card == 0 ? 0.03D : -0.03D).add(0.0D, 0.03D, 0.0D);
            UnarmedArt.fallingCard(k, 1 + card, k.anchor(), velocity, 0.1D, 0.05D, floor, 0, 8, card == 0 ? UnarmedArt.LINEN : GREEN_LIGHT,
                    0.9D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.8D);
        }
    }

    static double bankedRing(int stacks) {
        return Math.min(0.28D, 0.18D + 0.02D * Math.max(1, Math.min(5, stacks)));
    }

    /** Smoke Clap: three low tongues of smoke run from the front of the hiding cloud along the ground into the new one. */
    static void smokeClap(CueKit k) {
        Vec3 to = k.vector("to", null);
        if (to == null) {
            return;
        }
        Vec3 path = to.subtract(k.anchor());
        double length = CueKit.flat(path).length();
        if (length < 0.2D) {
            return;
        }
        int travel = Math.max(1, k.integer("ticks", 8));
        int age = k.age();
        double head = Shells.ease(Math.min(1.0D, (age + 1.0D) / travel));
        double tail = Math.max(0.0D, head - 0.45D);
        double fade = age < travel ? 1.0D : Math.max(0.0D, 1.0D - (age - travel + 1.0D) / (k.lifetime() - travel));
        double rise = path.y() / length;
        for (int tongue = 0; tongue < 3; tongue++) {
            Vec3 dir = CueKit.turn(CueKit.flat(path).normalize(), (tongue - 1) * 15.0D);
            Vec3[] points = new Vec3[10];
            double[] widths = new double[points.length];
            for (int i = 0; i < points.length; i++) {
                double u = tail + (head - tail) * i / (points.length - 1.0D);
                double lift = (tongue == 1 ? 0.0D : 0.15D) * Math.sin(Math.PI * u) + (age >= travel ? 0.3D * (1.0D - fade) : 0.0D);
                points[i] = dir.multiply(u * length).add(0.0D, u * length * rise + lift - 0.2D, 0.0D);
                widths[i] = 0.5D + 0.4D * i / (points.length - 1.0D);
            }
            k.mesh(tongue, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, widths).tint(tongue == 1 ? SMOKE : SMOKE_LIGHT)
                    .alpha(0.35D * fade));
        }
    }

    /** Tossed to the Pack, per pet: two paw prints and a kick of dust where it springs off, with its own growl. */
    static void packLunge(CueKit k) {
        Vec3 ahead = k.heading();
        Vec3 side = CueKit.side(ahead);
        Vec3 floor = k.ground();
        int age = k.age();
        double alpha = 0.6D * (age < 4 ? 1.0D : Math.max(0.0D, (10 - age) / 6.0D));
        for (int paw = 0; paw < 2; paw++) {
            Vec3 at = floor.add(ahead.multiply(-0.35D)).add(side.multiply(paw == 0 ? 0.08D : -0.08D)).add(0.0D, 0.005D * paw, 0.0D);
            k.mesh(paw, WorldMeshes.disc(GearMeshes.SPLAT, at, 0.0D, 0.06D).segments(12).turn(GearMeshes.lay(at)).tint(HIDE).alpha(alpha));
        }
        if (k.at(0)) {
            CueKit.Brush dust = k.dust(SkillMaterial.UNARMED_LINEN, 0.8F);
            for (int mote = 0; mote < 4; mote++) {
                k.point(dust, floor.add(ahead.multiply(-0.2D)).add(side.multiply((mote - 1.5D) * 0.08D)).add(0.0D, 0.05D, 0.0D),
                        ahead.multiply(-0.06D).add(0.0D, 0.02D, 0.0D));
            }
            Id species = k.id("species", null);
            if (species != null && k.integer("index", 0) < 3) {
                Id voice = SpeciesSounds.of(species, SpeciesSounds.Voice.ANGRY)
                        .orElse(SpeciesSounds.of(species, SpeciesSounds.Voice.AMBIENT).orElse(null));
                if (voice != null) {
                    k.sound(voice, k.anchor(), 0.6D, 1.0D);
                }
            }
        }
    }

    /** Tossed to the Pack's boosted bite: a jaw-shaped nick on the target and two flecks of its skin dropping away. */
    static void packBite(CueKit k) {
        Vec3 along = k.vector("direction", k.heading());
        Vec3 facing = along.multiply(-1.0D);
        int age = k.age();
        double alpha = 0.7D * (age < 3 ? 1.0D : Math.max(0.0D, (8 - age) / 5.0D));
        Vec3 nick = k.anchor().add(facing.multiply(0.01D));
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, nick.add(0.0D, 0.025D, 0.0D), 0.045D, 0.06D).axis(UnarmedArt.unit(facing)).segments(10)
                .sweep(0.0D, Math.PI).tint(BITE).alpha(alpha));
        k.mesh(1, WorldMeshes.disc(MeshArt.BAND, nick.add(0.0D, -0.025D, 0.0D), 0.045D, 0.06D).axis(UnarmedArt.unit(facing)).segments(10)
                .sweep(Math.PI, Math.PI * 2.0D).tint(BITE).alpha(alpha));
        int skin = k.color("tint", new Rgb(138, 58, 46)).packed();
        double floor = UnarmedArt.floorY(k, k.anchor());
        Vec3 side = CueKit.side(facing);
        for (int fleck = 0; fleck < 2; fleck++) {
            Vec3 velocity = facing.multiply(0.03D).add(side.multiply(fleck == 0 ? 0.02D : -0.02D)).add(0.0D, 0.02D, 0.0D);
            UnarmedArt.fallingCard(k, 2 + fleck, nick, velocity, 0.05D, 0.05D, floor, 0, 8, skin, 0.9D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.4D, 1.2D);
        }
    }

    /**
     * Turning Palm: a shield locked by a turned shot cracks as it always did; a clapped bow or crossbow knocks dust and two chips off
     * the hand as the server's item display leaves it, and dust where it lands.
     */
    static void guardBreak(CueKit k) {
        String kind = k.args().text("kind", "shield");
        if ("shield".equals(kind)) {
            shieldCrack(k);
            return;
        }
        double height = k.number("height", 1.8D);
        Vec3 hand = k.anchor().add(0.0D, height * 0.65D, 0.0D).add(k.handSide(true).multiply(0.3D));
        Vec3 rest = k.vector("rest", null);
        CueKit.Brush dust = k.dust(SkillMaterial.UNARMED_LINEN, 0.8F);
        if (k.at(0)) {
            k.scatter(dust, hand, 3, 0.08D, 0.02D);
            k.sound("minecraft:entity.player.attack.knockback", 0.6D, 1.2D);
        }
        double floor = UnarmedArt.floorY(k, hand);
        for (int chip = 0; chip < 2; chip++) {
            Vec3 velocity = k.handSide(true).multiply(chip == 0 ? 0.04D : 0.02D).add(0.0D, 0.04D, 0.0D);
            UnarmedArt.fallingCard(k, chip, hand, velocity, 0.06D, 0.04D, floor, 0, 9, BARK, 0.9D);
        }
        if (k.at(8) && rest != null) {
            Vec3 ground = k.groundAt(rest);
            k.scatter(dust, ground == null ? rest : ground, 3, 0.1D, 0.02D);
            k.sound(Id.minecraft("block.wood.hit"), rest, 0.4D, 1.2D);
        }
    }

    /** The shield crack drawn on a shield a turned shot locked: a crack and a flash at the shield face. */
    private static void shieldCrack(CueKit k) {
        Vec3 shield = k.at(0.0D, 1.1D, 0.0D).add(CueKit.flat(k.look()).multiply(0.4D));
        MotionArt.crack(k, 0, shield, k.look().multiply(-1.0D), 0.45D, 0, 6, MotionArt.WHITE);
        MotionArt.impact(k, 1, shield, 0.8D, 0, 4, 0xDCE4EE);
        if (k.at(0)) {
            k.sound("minecraft:item.shield.break", 0.9D, 0.8D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.wood.fall", 0.6D, 0.7D);
        }
    }

    /** Turning Palm on a locked shield: a slate crack seam across the shield face for as long as the lock holds. */
    static void guardDown(CueKit k) {
        if (k.firstPersonActor()) {
            return;
        }
        Vec3 forward = UnarmedArt.forward(k);
        Vec3 side = k.handSide(false);
        Vec3 face = k.anchor().add(0.0D, 0.9D, 0.0D).add(side.multiply(0.35D)).add(forward.multiply(0.27D));
        double in = Math.min(1.0D, (k.age() + 1) / 2.0D);
        Vec3 along = side.multiply(0.8D).add(0.0D, 0.6D, 0.0D);
        Vec3 across = side.multiply(-0.6D).add(0.0D, 0.8D, 0.0D);
        k.mesh(0, UnarmedArt.card(face, along, across, 0.32D, 0.045D).tint(GLASS).alpha(0.35D * in));
        k.mesh(1, UnarmedArt.card(face.add(forward.multiply(0.005D)), along, across, 0.3D, 0.025D).tint(SLATE).alpha(0.8D * in));
    }

    /** Turning Palm giving a bow back: two dust motes lift where it lay as it flies home. */
    static void guardReturn(CueKit k) {
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.UNARMED_LINEN, 0.8F), k.ground(), 2, 0.08D, 0.03D);
            k.sound("minecraft:item.armor.equip_generic", 0.4D, 1.0D);
        }
    }

    /** Pickpocket Jab, not kept: the lifted item breaks apart at the mob's hand in a small curl of smoke. */
    static void pickpocketCrumble(CueKit k) {
        if (k.at(0)) {
            Id item = k.id("item", null);
            if (item != null) {
                CueKit.Brush crack = k.item(item);
                if (ITEM_PARTICLE.equals(crack.spec().type())) {
                    k.scatter(crack, k.anchor(), 5, 0.08D, 0.06D);
                }
            }
            k.sound("minecraft:block.wool.step", 0.35D, 1.4D);
        }
        double share = (k.age() + 1.0D) / 8.0D;
        Vec3[] points = new Vec3[5];
        double[] widths = new double[points.length];
        for (int i = 0; i < points.length; i++) {
            double u = i / (points.length - 1.0D);
            double curl = 0.06D * Math.sin(Math.PI * u + share * 2.0D);
            points[i] = new Vec3(curl, u * 0.3D * Math.min(1.0D, share * 1.5D), curl * 0.5D);
            widths[i] = 0.05D + 0.07D * u;
        }
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, widths).tint(SMOKE).alpha(0.3D * (1.0D - share * 0.9D)));
    }

    /** Stripping Blow: a linen dent ring at the struck chest and green experience beads peeled out of it that fall to the feet. */
    static void stripping(CueKit k) {
        Vec3 along = k.vector("direction", k.heading());
        UnarmedArt.dent(k, 0, k.anchor(), along.multiply(-1.0D), 0.1D, 0.24D, 3, 0.03D, UnarmedArt.LINEN, 0.75D, 5);
        double floor = UnarmedArt.floorY(k, k.anchor());
        Vec3 side = CueKit.side(along);
        double fade = 1.0D - Math.max(0.0D, (k.age() - 6) / 4.0D);
        for (int bead = 0; bead < 4; bead++) {
            Vec3 velocity = along.multiply(-0.04D).add(side.multiply((bead - 1.5D) * 0.025D)).add(0.0D, 0.03D + 0.008D * bead, 0.0D);
            Vec3 at = UnarmedArt.fall(k.anchor(), velocity, k.age(), floor + 0.04D);
            k.mesh(1 + bead, WorldMeshes.sphere(MeshArt.BAND, at, 0.04D, 4, 0.0D, 1.0D).segments(6).tint(EXPERIENCE).alpha(0.9D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.3D);
        }
    }
}
