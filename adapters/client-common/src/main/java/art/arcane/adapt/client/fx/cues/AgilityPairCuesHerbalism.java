package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Herbalism: Grazing Stride's pollen, Bramble Dash's vines and Swarm Wake's pollen stream. */
final class AgilityPairCuesHerbalism {
    static final int GRAZE_TICKS = 10;
    static final int BRAMBLE_TICKS = 48;
    static final int SWARM_TICKS = 14;
    private static final int GROW_TICKS = 3;
    private static final int WILT_TICKS = 5;
    private static final int PATH_VINES = 6;
    private static final int CAGE_VINES = 4;
    private static final Id VINE = Id.minecraft("vine");
    private static final Id GRASS = Id.minecraft("short_grass");

    private AgilityPairCuesHerbalism() {
    }

    static void register(CueSet cues) {
        cues.cue("grazing_stride", GRAZE_TICKS, AgilityPairCuesHerbalism::grazingStride);
        cues.cue("bramble_dash", BRAMBLE_TICKS, AgilityPairCuesHerbalism::brambleDash);
        cues.cue("swarm_wake", SWARM_TICKS, AgilityPairCuesHerbalism::swarmWake);
    }

    /** Pollen motes lift off the shins and a torn scrap of the brushed plant flicks back; every few plants a chew. */
    static void grazingStride(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        int pollen = k.color("pollen", SkillMaterial.HERBALISM_POLLEN).packed();
        Id plant = k.id("plant", GRASS);
        Vec3 back = AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D)).multiply(-1.0D);
        Vec3 shins = k.anchor();
        int motes = Math.min(6, 2 + k.integer("count", 1));
        for (int i = 0; i < motes; i++) {
            Vec3 start = shins.add(k.gauss(0.15D), k.gauss(0.1D), k.gauss(0.15D));
            k.flourish(GRAZE_TICKS, (int age) -> WorldMeshes.sprite(AgilityArt.SOLID,
                    start.add(back.multiply(0.02D * age)).add(0.0D, 0.03D * age, 0.0D), 0.06D, 0.06D)
                    .tint(pollen).alpha(AgilityArt.fade(age, 3, GRAZE_TICKS)));
        }
        double spin = k.random().nextDouble() * Math.PI;
        k.flourish(GRAZE_TICKS - 2, (int age) -> {
            double lift = age <= 2 ? 0.25D * age / 2.0D : 0.25D - 0.5D * Math.min(1.0D, (age - 2) / 5.0D);
            return WorldMeshes.sprite(TradeArt.blockTexture(plant), shins.add(back.multiply(0.05D * age)).add(0.0D, lift, 0.0D),
                    0.15D, 0.15D).turn(spin + age * 0.8D).tint(SkillMaterial.HERBALISM_LEAF.packed())
                    .alpha(AgilityArt.fade(age, 3, GRAZE_TICKS - 2));
        });
        k.sound("minecraft:block.grass.step", 0.2D, 1.3D);
        if (k.flag("chew")) {
            k.sound("minecraft:entity.generic.eat", 0.25D, 1.4D);
        }
    }

    /**
     * Without {@code snare}: a line of vines springs up along the dash path one after another. With it: vines rise in
     * a ring around the caught creature's legs, snap shut with thorn tips, hold for {@code ticks} and wilt.
     */
    static void brambleDash(CueKit k) {
        int vine = k.color("vine", SkillMaterial.HERBALISM_LEAF).packed();
        if (!k.flag("snare")) {
            path(k, vine);
            return;
        }
        int hold = (int) Math.min(BRAMBLE_TICKS - WILT_TICKS, k.number("ticks", 20.0D));
        double radius = k.number("width", 0.6D) * 0.5D + 0.15D;
        double grow = Math.min(1.0D, (k.age() + 1.0D) / GROW_TICKS);
        double wilt = k.age() <= hold ? 1.0D : Math.max(0.0D, 1.0D - (k.age() - hold) / (double) WILT_TICKS);
        double height = 0.8D * grow * wilt;
        double close = 1.0D - 0.35D * grow;
        int thorn = k.color("thorn", SkillMaterial.HERBALISM_ROOT).packed();
        Vec3 ground = k.ground();
        for (int i = 0; i < CAGE_VINES; i++) {
            double angle = Math.PI * 0.5D * i + Math.PI * 0.25D;
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 base = ground.add(out.multiply(radius * close));
            if (height <= 0.001D) {
                k.mesh(i, WorldMeshes.sprite(AgilityArt.SOLID, base, 0.001D, 0.001D).alpha(0.0D));
                continue;
            }
            k.mesh(i, AgilityArt.card(TradeArt.blockTexture(VINE), base.add(0.0D, height * 0.5D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D),
                    CueKit.side(out), height, 0.22D).tint(vine).alpha(0.95D));
            k.mesh(CAGE_VINES + i, WorldMeshes.sprite(AgilityArt.SOLID, base.add(out.multiply(-0.06D)).add(0.0D, height, 0.0D),
                    0.08D, 0.08D).tint(thorn).alpha(wilt));
        }
        if (k.at(GROW_TICKS)) {
            k.scatter(k.brush("composter"), ground.add(0.0D, 0.4D, 0.0D), k.count(4), radius, 0.02D);
            k.sound("minecraft:block.sweet_berry_bush.pick_berries", 0.7D, 0.7D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.grass.break", 0.6D, 0.6D);
        }
    }

    private static void path(CueKit k, int vine) {
        Vec3 along = AgilityArt.flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading());
        Vec3 across = CueKit.side(along);
        Vec3 ground = k.ground();
        for (int i = 0; i < PATH_VINES; i++) {
            int start = i;
            int life = 10 + i;
            if (k.age() < start || k.age() > life) {
                continue;
            }
            double grow = Math.min(1.0D, (k.age() - start + 1.0D) / GROW_TICKS);
            double height = 0.55D * grow;
            Vec3 base = ground.add(along.multiply(0.5D + 0.5D * i)).add(across.multiply(i % 2 == 0 ? 0.25D : -0.25D));
            k.mesh(i, AgilityArt.card(TradeArt.blockTexture(VINE), base.add(0.0D, height * 0.5D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D),
                    across, height, 0.2D).tint(vine).alpha(AgilityArt.fade(k.age(), life - WILT_TICKS, life + 1)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.sweet_berry_bush.pick_berries", 0.8D, 0.7D);
        }
    }

    /** A stream of pollen motes runs from the plant to the target, with a buzz rising from the plant. */
    static void swarmWake(CueKit k) {
        int pollen = k.color("pollen", SkillMaterial.HERBALISM_POLLEN).packed();
        Vec3 from = k.anchor();
        Vec3 span = new Vec3(k.number("dx", 0.0D), k.number("dy", 1.0D), k.number("dz", 0.0D));
        if (k.age() < SWARM_TICKS - 4 && k.every(2)) {
            int motes = Math.min(4, 1 + k.integer("bees", 2));
            for (int i = 0; i < motes; i++) {
                double offset = k.random().nextDouble() * 0.3D;
                Vec3 start = from.add(k.gauss(0.1D), 0.2D, k.gauss(0.1D));
                k.flourish(6, (int age) -> {
                    double t = Math.min(1.0D, offset + age / 6.0D);
                    Vec3 at = start.add(span.multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.4D, 0.0D);
                    return WorldMeshes.sprite(AgilityArt.SOLID, at, 0.06D, 0.06D).tint(pollen).alpha(AgilityArt.fade(age, 3, 6));
                });
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.bee.pollinate", 0.9D, 1.0D);
        }
        if (k.at(6)) {
            k.sound("minecraft:entity.bee.pollinate", 0.7D, 1.3D);
        }
    }
}
