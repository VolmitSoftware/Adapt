package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter's marks on bodies and the ground: wounds, falls, drops of blood, push-offs and the marks a hunter shares. */
final class HunterBodyCues {
    static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    static final int HIDE = SkillMaterial.HUNTER_HIDE.packed();
    static final Id BONE_BLOCK = Id.minecraft("bone_block");
    /** Ticks a regen drop takes from the ground to the chest. */
    static final int REGEN_TRAVEL = 7;
    /** Highest point above the feet a regen drop reaches for the player who is healed, seen through their own eyes. */
    static final double REGEN_OWN_TOP = 0.6D;
    static final double REGEN_CHEST = 1.05D;
    static final int SPEED_CHIP_TICKS = 12;
    static final int SPEED_SCUFF_HOLD = 6;
    static final double SHAFT_BACK = 0.35D;
    static final double SHOT_MIN_SPEED = 0.3D;

    private HunterBodyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("big_game", 6, HunterBodyCues::bigGame);
        cues.cue("big_game_fall", 14, HunterBodyCues::bigGameFall);
        cues.cue("regen", 10, HunterBodyCues::regen);
        cues.cue("speed_burst", 2, HunterBodyCues::speedBurst);
        cues.timed("speed_burst_run", 20, HunterBodyCues::speedBurstRun);
        cues.timed("shared_instinct", 100, HunterBodyCues::sharedInstinct);
        cues.timed("spooked_shot", 40, HunterBodyCues::spookedShot);
        cues.timed("spooked_pin", 40, HunterBodyCues::spookedPin);
        cues.cue("desperate_bleed", 18, HunterBodyCues::desperateBleed);
        cues.cue("snare_rift", 12, HunterBodyCues::snareRift);
    }

    /** A boosted hit on big game: a small dark-red nick opens on the near side of the body and two drops leave it. */
    static void bigGame(CueKit k) {
        Vec3 direction = k.heading();
        Vec3 at = HunterArt.nearFace(k.anchor(), k.number("mid", 0.9D), direction, k.number("half_width", 0.3D));
        k.mesh(0, HunterArt.nick(at, HunterArt.cut(direction, 35.0D), direction, 0.22D, 0.035D, BLOOD,
                HunterArt.fadeAfter(k.age(), 1, 6)));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.5D, 0.8D);
        }
        if (k.at(1)) {
            for (int drop = 0; drop < 2; drop++) {
                k.point(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), at, new Vec3(0.0D, -0.08D, 0.0D));
            }
        }
    }

    /** Big game falls: a hide-brown dust ring runs out on the ground, bone chips hop out and settle, a short pool spreads. */
    static void bigGameFall(CueKit k) {
        Vec3 ground = k.anchor();
        Looks.wave(k, 0, ground.add(0.0D, 0.02D, 0.0D), 0.4D, 1.4D, 0, 8, 6, HIDE);
        TradeArt.chipsOut(k, 2, ground.add(0.0D, 0.05D, 0.0D), null, BONE_BLOCK,
                TradeArt.Chips.settle(4, 0.08D, 0.11D, ground.y()), k.age(), 14);
        if (k.age() >= 1) {
            double spread = Shells.ease(k.age() / 4.0D);
            k.mesh(8, HunterArt.spot(ground.add(0.0D, 0.03D, 0.0D), 0.3D * spread, BLOOD, 0.6D * HunterArt.fadeAfter(k.age(), 8, 14)));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.ravager.step", 0.8D, 0.8D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.bone_block.break", 0.6D, 0.9D);
        }
    }

    /**
     * Regen on a hit: three drops lift off the ground round the feet and are drawn into the chest. Through the healed
     * player's own eyes they stop low and thin as they rise, and the chest bead is not drawn.
     */
    static void regen(CueKit k) {
        boolean own = k.firstPersonActor();
        Vec3 feet = k.anchor();
        Vec3 end = feet.add(0.0D, own ? REGEN_OWN_TOP : REGEN_CHEST, 0.0D);
        Vec3 behind = k.heading().multiply(-1.0D);
        if (k.age() < REGEN_TRAVEL) {
            for (int drop = 0; drop < 3; drop++) {
                Vec3 spoke = CueKit.turn(behind, 120.0D * drop);
                Vec3 tip = regenPoint(feet, end, spoke, Math.min(1.0D, (k.age() + 1.0D) / REGEN_TRAVEL));
                Vec3 top = regenPoint(feet, end, spoke, Math.max(0.0D, (k.age() - 0.5D) / REGEN_TRAVEL));
                double height = tip.y() - feet.y();
                double alpha = 0.85D * (own ? Math.max(0.0D, Math.min(1.0D, (0.9D - height) / 0.9D)) : 1.0D);
                double width = 0.05D * (1.0D - 0.7D * (k.age() + 1.0D) / REGEN_TRAVEL);
                WorldMeshes.Mesh mesh = HunterArt.drop(top, tip, width, BLOOD, alpha);
                if (mesh != null) {
                    k.mesh(drop, mesh);
                }
            }
        } else if (!own) {
            double pulse = HunterArt.fadeAfter(k.age(), REGEN_TRAVEL, 10);
            k.mesh(3, WorldMeshes.sphere(MeshArt.BAND, end, 0.05D + 0.05D * pulse).tint(BLOOD).alpha(0.8D * pulse));
        }
        if (k.at(3)) {
            k.sound("minecraft:block.honey_block.slide", 0.25D, 0.7D);
        }
    }

    /** A regen drop's place {@code share} of the way from the ground {@code spoke} out to {@code end}, bowed outward. */
    private static Vec3 regenPoint(Vec3 feet, Vec3 end, Vec3 spoke, double share) {
        Vec3 start = feet.add(spoke.multiply(0.55D)).add(0.0D, 0.02D, 0.0D);
        double eased = Shells.ease(share);
        return start.add(end.subtract(start).multiply(eased)).add(spoke.multiply(0.15D * Math.sin(Math.PI * eased)));
    }

    /** The predicted push-off on the runner's own client: its sound on the tick of the input. */
    static void speedBurst(CueKit k) {
        if (k.at(0)) {
            pushOff(k);
        }
    }

    private static void pushOff(CueKit k) {
        k.sound("minecraft:entity.goat.long_jump", 0.4D, 1.2D);
        k.sound("minecraft:block.rooted_dirt.step", 0.6D, 0.9D);
    }

    /**
     * The speed burst as everyone sees it: chips of the ground block hop up behind the heel at push-off and settle, and
     * a dark scuff stays on that spot while the hunter runs on. Positions come from the server, latched at push-off.
     */
    static void speedBurstRun(CueKit k) {
        if (k.at(0) && !k.followsSelf()) {
            pushOff(k);
        }
        Vec3 ground = k.vector("ground", null);
        Id block = k.id("block", null);
        if (ground == null || block == null) {
            return;
        }
        Vec3 direction = HunterArt.level(k.vector("direction", null), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 heel = ground.subtract(direction.multiply(0.3D)).add(0.0D, 0.02D, 0.0D);
        if (k.age() < SPEED_CHIP_TICKS) {
            TradeArt.chipsOut(k, 0, heel, null, block, TradeArt.Chips.settle(4, 0.05D, 0.12D, heel.y()), k.age(), SPEED_CHIP_TICKS);
        }
        int fadeEnd = Math.min(20, k.integer("ticks", 20));
        double alpha = 0.7D * HunterArt.fadeAfter(k.age(), SPEED_SCUFF_HOLD, fadeEnd);
        if (alpha > 0.0D) {
            k.mesh(6, WorldMeshes.card(TradeArt.blockTexture(block), heel, new double[]{0.1D, 0.1D}, new double[]{0.225D, -0.225D})
                    .axis(direction).across(CueKit.side(direction)).tint(0x666666).alpha(alpha));
        }
    }

    /** Where a golem's eyes and chest seam sit: heights in blocks above the feet, reach forward and across. */
    record GolemFace(double eyeHeight, double eyeForward, double eyeSide, double eyeSize, double seamHeight,
                     double seamForward, double seamWidth) {
        static GolemFace of(String body) {
            return switch (body) {
                case "frost" -> new GolemFace(0.84D * 1.9D, 0.32D, 0.10D, 0.08D, 0.50D * 1.9D, 0.32D, 0.45D);
                case "copper" -> new GolemFace(0.66D, 0.28D, 0.10D, 0.07D, 0.30D, 0.22D, 0.35D);
                default -> new GolemFace(0.88D * 2.7D, 0.32D, 0.12D, 0.09D, 0.62D * 2.7D, 0.42D, 0.7D);
            };
        }
    }

    /**
     * A golem catches the hunter's instinct: its eyes and a rune seam across its chest light turquoise for the share
     * time, and a dark-red pulse runs in from both ends of the seam at the start. The marks turn with the head.
     */
    static void sharedInstinct(CueKit k) {
        GolemFace face = GolemFace.of(k.args().text("body", "iron"));
        Vec3 forward = HunterArt.level(k.look(), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 across = CueKit.side(forward);
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        double light = Math.min(Shells.ease((k.age() + 1.0D) / 4.0D), Shells.ease((ticks - k.age()) / 8.0D));
        int rune = SkillMaterial.GOLEMANCY_RUNE.packed();
        double half = face.eyeSize() * 0.5D;
        for (int eye = 0; eye < 2; eye++) {
            Vec3 at = k.anchor().add(0.0D, face.eyeHeight(), 0.0D).add(forward.multiply(face.eyeForward()))
                    .add(across.multiply(eye == 0 ? face.eyeSide() : -face.eyeSide()));
            k.mesh(eye, WorldMeshes.card(MeshArt.BAND, at, new double[]{half, half}, new double[]{half, -half})
                    .axis(Vec3.UP).across(across).tint(rune).alpha(light));
        }
        Vec3 seam = k.anchor().add(0.0D, face.seamHeight(), 0.0D).add(forward.multiply(face.seamForward()));
        double seamHalf = face.seamWidth() * 0.5D;
        k.mesh(2, WorldMeshes.card(GolemArt.RUNES, seam, new double[]{seamHalf, seamHalf}, new double[]{0.04D, -0.04D})
                .axis(Vec3.UP).across(across).tint(rune).alpha(0.6D * light));
        if (k.age() <= 6) {
            double run = k.age() / 6.0D;
            for (int end = 0; end < 2; end++) {
                double out = (seamHalf - 0.06D) * (1.0D - run) * (end == 0 ? 1.0D : -1.0D);
                Vec3 at = seam.add(forward.multiply(0.005D)).add(across.multiply(out));
                k.mesh(3 + end, WorldMeshes.card(MeshArt.BAND, at, new double[]{0.06D, 0.06D}, new double[]{0.04D, -0.04D})
                        .axis(Vec3.UP).across(across).tint(BLOOD).alpha(1.0D - run));
            }
        }
        if (k.at(0)) {
            for (int fleck = 0; fleck < 3; fleck++) {
                Vec3 shoulder = k.anchor().add(0.0D, face.eyeHeight() - 0.25D, 0.0D).add(across.multiply((fleck - 1) * face.seamWidth() * 0.5D));
                k.point(k.brush("adapt:rock_chip", "minecraft:wax_off").tint(SkillMaterial.GOLEMANCY_COPPER), shoulder,
                        new Vec3(0.0D, -0.06D, 0.0D));
            }
            if (!k.flag("quiet")) {
                k.sound("minecraft:block.copper.place", 0.6D, 1.0D);
            }
        }
    }

    /**
     * The edged arrow in flight: a short pale fletching tail with a thin dark-red core behind its current position,
     * drawn only while it flies. Close to the shooter's own eyes it starts a tick later.
     */
    static void spookedShot(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.shoot", 0.6D, 1.4D);
        }
        Vec3 motion = k.motion();
        CueKit.Camera camera = k.camera();
        boolean close = camera != null && camera.firstPerson() && camera.position().distanceSquared(k.anchor()) < 16.0D;
        if (k.age() < (close ? 2 : 1) || motion.length() <= SHOT_MIN_SPEED) {
            return;
        }
        Vec3 back = motion.normalize().multiply(-1.0D);
        k.mesh(0, WorldMeshes.lathe(MeshArt.BAND, k.anchor(), new double[]{0.0D, 0.04D, 0.0D}, new double[]{0.0D, 0.25D, 0.9D})
                .axis(back).segments(6).fades(1.0D, 0.85D, 0.0D).tint(SkillMaterial.RANGED_FLETCHING.packed()));
        k.mesh(1, WorldMeshes.lathe(MeshArt.BAND, k.anchor(), new double[]{0.0D, 0.015D, 0.0D}, new double[]{0.0D, 0.25D, 0.9D})
                .axis(back).segments(6).fades(1.0D, 0.85D, 0.0D).tint(BLOOD).alpha(0.5D));
    }

    /** Where the pinning shaft stands: in the ground {@link #SHAFT_BACK} out from the target toward the shooter. */
    static Vec3 shaftBase(Vec3 ground, Vec3 direction) {
        return ground.subtract(direction.multiply(SHAFT_BACK));
    }

    /**
     * The pinned target: a second arrow shaft stands slanted in the ground at its feet on the shooter's side with a hide
     * cord tied from it to the ankle until the pin wears off.
     */
    static void spookedPin(CueKit k) {
        Vec3 ankle = k.anchor().add(0.0D, 0.15D, 0.0D);
        Vec3 ground = k.vector("ground", null);
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.hit", 0.6D, 0.8D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.tripwire.attach", 0.4D, 1.0D);
        }
        if (ground == null) {
            double loose = HunterArt.fadeAfter(k.age(), 4, 12);
            if (loose > 0.0D) {
                GearMeshes.rope(k, 4, ankle, ankle.add(0.0D, -0.4D, 0.0D), 0.02D, 0.04D, loose, HIDE);
            }
            return;
        }
        Vec3 direction = HunterArt.level(k.vector("direction", null), new Vec3(0.0D, 0.0D, 1.0D));
        double sunk = 0.15D * Shells.ease((k.age() + 1.0D) / 3.0D);
        Vec3 lean = Vec3.UP.multiply(Math.cos(Math.toRadians(25.0D))).add(direction.multiply(Math.sin(Math.toRadians(25.0D))));
        Vec3 base = shaftBase(ground, direction).subtract(lean.multiply(sunk));
        Vec3 top = base.add(lean.multiply(0.55D));
        k.mesh(0, WorldMeshes.lathe(TradeArt.blockTexture(Id.minecraft("oak_planks")), base, new double[]{0.015D, 0.015D},
                new double[]{0.55D, 0.0D}).axis(lean).segments(4).turn(Math.PI / 4.0D));
        Vec3 side = CueKit.side(direction);
        for (int vane = 0; vane < 2; vane++) {
            Vec3 across = vane == 0 ? side : lean.cross(side).normalize();
            k.mesh(1 + vane, WorldMeshes.card(MeshArt.BAND, top.subtract(lean.multiply(0.05D)), new double[]{0.05D, 0.05D},
                    new double[]{0.04D, -0.04D}).axis(lean).across(across).tint(SkillMaterial.RANGED_FLETCHING.packed()));
        }
        GearMeshes.rope(k, 4, top.subtract(lean.multiply(0.1D)), ankle, 0.08D, 0.04D, 1.0D, HIDE);
    }

    /**
     * A desperate wither wound: a nick with a black rim opens on the near side of the body and drops of blood leave it
     * one by one, each falling straight down from where it left and spotting the ground.
     */
    static void desperateBleed(CueKit k) {
        int tint = k.color("tint", SkillMaterial.HUNTER_BLOOD).packed();
        int drips = Math.max(1, Math.min(5, k.integer("drips", 1)));
        Vec3 direction = k.heading();
        Vec3 cut = HunterArt.cut(direction, 40.0D);
        Vec3 nick = HunterArt.nearFace(k.anchor(), k.number("mid", 0.9D), direction, k.number("half_width", 0.3D));
        double open = HunterArt.fadeAfter(k.age(), 8, 18);
        k.mesh(0, HunterArt.nick(nick.add(direction.multiply(0.01D)), cut, direction, 0.26D, 0.039D, HunterArt.WITHER_RIM, 0.7D * open));
        k.mesh(1, HunterArt.nick(nick, cut, direction, 0.2D, 0.03D, tint, open));
        if (k.age() < 3) {
            k.mesh(2, HunterArt.nick(nick.subtract(direction.multiply(0.005D)), cut, direction, 0.2D, 0.006D,
                    SkillMaterial.SWORDS_STEEL.packed(), 1.0D));
        }
        Vec3 ground = k.vector("ground", null);
        double floor = ground == null ? Double.NaN : ground.y();
        for (int drop = 0; drop < drips; drop++) {
            int start = 2 + 2 * drop;
            Vec3 from = nick.subtract(direction.multiply(0.01D));
            if (k.at(start)) {
                int life = Math.max(6, 18 - start);
                k.flourish(life, (int age) -> bleedDrop(from, floor, age, life, tint));
            }
            if (ground != null && drop < 2 && k.at(start + HunterArt.fallTicks(from.y() - floor))) {
                k.sound(Id.minecraft("block.pointed_dripstone.drip_water"), new Vec3(from.x(), floor, from.z()), 0.5D, 0.7D);
            }
        }
    }

    /** One drop of {@link #desperateBleed} {@code age} ticks after it left the wound at {@code from}. */
    static WorldMeshes.Mesh bleedDrop(Vec3 from, double floor, int age, int life, int tint) {
        boolean grounded = !Double.isNaN(floor);
        double limit = grounded ? floor : from.y() - 1.0D;
        int landed = HunterArt.fallTicks(from.y() - limit);
        if (age < landed || !grounded) {
            Vec3 tip = HunterArt.fallen(from, age + 1.0D, limit);
            Vec3 top = HunterArt.fallen(from, Math.max(0.0D, age - 0.5D), limit).add(0.0D, 0.06D, 0.0D);
            double alpha = grounded ? 1.0D : HunterArt.fadeAfter(age, landed, Math.max(landed + 1, life));
            return HunterArt.drop(top, tip, 0.045D, tint, alpha);
        }
        double soak = Shells.ease((life - age) / (double) Math.max(1, life - landed));
        return HunterArt.spot(new Vec3(from.x(), floor + 0.02D, from.z()), 0.08D * soak, tint, 0.8D * soak);
    }

    /**
     * Rifting to the snare: the snare's hide cord pulls taut from the trapped mob to the spot behind it, and a violet
     * fold opens there and closes as the hunter steps out of it, with two pinpricks of light.
     */
    static void snareRift(CueKit k) {
        Vec3 spot = k.anchor();
        Vec3 mob = k.vector("mob", spot.add(0.0D, 0.0D, 1.5D));
        Vec3 toward = HunterArt.level(mob.subtract(spot), k.heading());
        if (k.age() <= 8) {
            double taut = Shells.ease((k.age() + 1.0D) / 4.0D);
            Vec3 from = mob.add(0.0D, 0.2D, 0.0D);
            Vec3 to = spot.add(0.0D, 0.2D, 0.0D);
            Vec3 reach = from.add(to.subtract(from).multiply(Math.min(1.0D, (k.age() + 1.0D) / 3.0D)));
            double alpha = HunterArt.fadeAfter(k.age(), 4, 8) * k.firstPersonFade(from.add(reach).multiply(0.5D));
            if (alpha > 0.0D) {
                GearMeshes.rope(k, 0, from, reach, 0.25D * (1.0D - taut) + 0.03D, 0.04D, alpha, HIDE);
            }
        }
        double open = Shells.ease((k.age() + 1.0D) / 3.0D) * HunterArt.fadeAfter(k.age(), 4, 9);
        Vec3 fold = spot.subtract(toward.multiply(0.5D)).add(0.0D, 0.95D, 0.0D);
        if (open > 0.0D) {
            RiftArt.tear(k, fold, toward, 1.9D, 0.6D, open, SkillMaterial.RIFT_VIOLET.packed());
        }
        int pinprick = SkillMaterial.RIFT_PINPRICK.packed();
        GearMeshes.glint(k, 4, pinprick, fold.add(CueKit.side(toward).multiply(0.22D)).add(0.0D, 0.5D, 0.0D), 0.08D, 1, 5);
        GearMeshes.glint(k, 5, pinprick, fold.add(CueKit.side(toward).multiply(-0.18D)).add(0.0D, -0.35D, 0.0D), 0.06D, 3, 5);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.1D);
        }
        if (k.at(1)) {
            k.sound(Id.minecraft("block.tripwire.click_on"), mob, 0.5D, 0.9D);
        }
    }
}
