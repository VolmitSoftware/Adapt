package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Brewing's coded cues. Stand cues read the three bottle slots around the stand's stem. Brew completions, passive stand
 * bonuses, drink procs and held-item ambience are sound only; thrown brews, areas, targets and hits keep one short beat.
 */
public final class BrewingCues {
    private static final Vec3[] BOTTLES = {new Vec3(0.31D, 0.0D, 0.0D), new Vec3(-0.16D, 0.0D, 0.27D), new Vec3(-0.16D, 0.0D, -0.27D)};
    private static final Vec3 DOWN = new Vec3(0.0D, -1.0D, 0.0D);
    private static final Rgb AMETHYST = Rgb.of(0xB48CF0);
    private static final Rgb WITCH = Rgb.of(0x8A4FA0);
    private static final Rgb SALVE = Rgb.of(0x7DE08A);
    private static final Rgb WARD = Rgb.of(0x5FB86A);
    private static final Rgb WET = Rgb.of(0x7A5A9A);
    private static final Rgb SHADOW = Rgb.of(0x4A4458);
    private static final Rgb CHAIN = Rgb.of(0x5A5F66);
    private static final Rgb WHITE = Rgb.of(0xFFFFFF);
    private static final Rgb CURSE = Rgb.of(0xC8323C);
    private static final Rgb TONIC = Rgb.of(0xF58FA0);
    private static final Rgb GLASS = Rgb.of(0xE6F4FF);

    private BrewingCues() {
    }

    public static void register(CueSet cues) {
        standCues(cues);
        potionCues(cues);
        mutationCues(cues);
        actionCues(cues);
        BrewingHitCues.register(cues);
    }

    private static void standCues(CueSet cues) {
        cues.cue("lingering_curl", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 0.7D);
            }
        });
        cues.cue("superheat", 1, (CueKit k) -> {
        });
        cues.cue("superheat_finish", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.blaze.shoot", 0.3D, 1.3D);
            }
        });
        cues.cue("stand_preview", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.25D, 1.6D);
            }
        });
        cues.cue("arrow_dip", 12, (CueKit k) -> {
            if (k.during(0, 8)) {
                for (Vec3 bottle : BOTTLES) {
                    k.point(k.brush("adapt:brewing/drip"), k.anchor().add(bottle.x(), -0.1D - 0.04D * k.age(), bottle.z()),
                            new Vec3(0.0D, -0.02D, 0.0D));
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.empty", 0.4D, 1.3D);
            }
            if (k.at(9)) {
                k.cone(k.brush("adapt:fletch"), k.anchor(), Vec3.UP, 20.0D, 5, 0.05D, 0.1D);
                k.sound("minecraft:item.crossbow.loading_end", 0.3D, 1.5D);
            }
        });
        cues.cue("soulfire_distillery", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.soul_sand.place", 0.4D, 0.8D);
            }
            if (k.at(8)) {
                k.sound("minecraft:particle.soul_escape", 0.6D, 1.0D);
            }
        });
        cues.cue("ingredient_bounce", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.item.pickup", 0.4D, 1.6D);
            }
        });
        cues.cue("blood_fill", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.4D, 0.8D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.bottle.fill", 0.35D, 0.7D);
            }
        });
        cues.cue("shade_smoke", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.candle.extinguish", 0.3D, 0.8D);
            }
        });
        cues.cue("mineral_crackle", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.comparator.click", 0.25D, 1.5D);
            }
        });
        cues.cue("heat_shimmer", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.upwards_ambient", 0.25D, 1.6D);
            }
        });
        cues.cue("mud_seal", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.mud.place", 0.35D, 1.1D);
            }
        });
        cues.cue("frost_steep", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.powder_snow.step", 0.35D, 1.3D);
            }
        });
        cues.cue("dust_film", 1, (CueKit k) -> {
        });
        cues.cue("fuel_fill", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.composter.fill", 0.5D, 1.2D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.composter.ready", 0.35D, 1.5D);
            }
        });
        cues.cue("ender_drop", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.ender_chest.open", 0.4D, 1.4D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.ender_chest.close", 0.4D, 1.4D);
            }
        });
        cues.cue("campfire_climb", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.campfire.crackle", 0.6D, 1.0D);
            }
        });
        cues.cue("batch_loop", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.3D, 1.8D);
            }
        });
        cues.cue("xp_distill", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.4D, 0.8D);
            }
            if (k.at(8)) {
                k.sound("minecraft:item.bottle.fill", 0.4D, 1.2D);
            }
        });
    }

    private static void potionCues(CueSet cues) {
        cues.cue("absorption_ring", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.6D, 1.4D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.beacon.power_select", 0.3D, 1.8D);
            }
        });
        cues.cue("blindness_ink", 10, (CueKit k) -> {
            GearMeshes.shock(k, 0, GearMeshes.VEIL, 0x1C1A2A, k.anchor(), 0.2D, 1.2D, 0, 10);
            if (k.at(0)) {
                k.sound("minecraft:entity.glow_squid.squirt", 0.6D, 0.7D);
            }
        });
        cues.cue("darkness_souls", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.sculk.charge", 0.5D, 1.2D);
            }
        });
        cues.cue("decay_ash", 1, (CueKit k) -> {
        });
        cues.cue("haste_chime", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.2D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.5D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.8D);
            }
        });
        cues.cue("health_hearts", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.6D, 1.2D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.note_block.bell", 0.4D, 1.4D);
            }
        });
        cues.cue("nausea_helix", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.witch.ambient", 0.35D, 1.3D);
            }
        });
        cues.cue("elixir_swirl", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.6D, 1.1D);
            }
            if (k.at(9)) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.35D, 1.3D);
            }
        });
        cues.cue("fatigue_sag", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 0.6D);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.slime.squish_small", 0.4D, 0.6D);
            }
        });
        cues.cue("hunger_gnaw", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.eat", 0.25D, 0.7D);
            }
            if (k.at(3)) {
                k.sound("minecraft:entity.generic.eat", 0.25D, 0.8D);
            }
            if (k.at(6)) {
                k.sound("minecraft:entity.generic.eat", 0.25D, 0.9D);
            }
        });
        cues.cue("saturation_steam", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.0D);
            }
        });
        cues.cue("resistance_plate", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_iron", 0.5D, 0.9D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.anvil.place", 0.25D, 1.6D);
            }
        });
    }

    private static void mutationCues(CueSet cues) {
        cues.cue("splash_ring", 12, (CueKit k) -> {
            double radius = Math.max(0.5D, k.number("radius", 2.0D));
            Rgb color = k.color("color", WITCH);
            if (k.at(0)) {
                k.sound("minecraft:entity.splash_potion.break", 0.6D, 0.8D);
            }
            GearMeshes.shock(k, 0, GearMeshes.RIPPLE, color.packed(), k.anchor(), 0.3D, radius, 0, 12);
            GearMeshes.crown(k, 1, GearMeshes.SPLASH, color.packed() | 0x404040, k.anchor(), 0.2D, radius * 0.6D, 0.6D, 0, 8);
        });
        cues.cue("mix_pour", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 0.9D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.bottle.fill", 0.5D, 0.8D);
            }
        });
        cues.cue("rift_seam", 16, (CueKit k) -> {
            Vec3 target = k.vector("to", null);
            Vec3 destination = target == null ? null : target.add(0.0D, 1.0D, 0.0D);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, 0xB070F0, k.at(0.0D, -0.9D, 0.0D), k.at(0.0D, 0.9D, 0.0D), 0.1D, 0, 12);
            if (k.at(0)) {
                k.cone(k.brush("minecraft:reverse_portal"), k.anchor(), Vec3.UP, 90.0D, 10, 0.02D, 0.06D);
                k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.3D);
            }
            if (destination != null) {
                Vec3 path = destination.subtract(k.anchor());
                Vec3 along = path.lengthSquared() > 1.0E-6D ? path.normalize() : Vec3.UP;
                GearMeshes.streak(k, 1, GearMeshes.STRAND, 0x8A4FD0, k.anchor(), destination, 0.06D, 1, 8);
                GearMeshes.streak(k, 2, GearMeshes.STRAND, 0xB070F0, destination.add(0.0D, -0.9D, 0.0D), destination.add(0.0D, 0.9D, 0.0D), 0.1D, 2, 12);
                if (k.at(8)) {
                    k.scatter(k.brush("adapt:pocket_rift"), destination, 6, 0.4D, 0.03D);
                }
                if (k.at(1)) {
                    k.point(k.brush("adapt:pocket_rift"), k.anchor(), along.multiply(0.3D));
                }
            }
            if (k.at(8)) {
                k.scatter(k.brush("adapt:pocket_rift"), k.anchor(), 6, 0.4D, 0.03D);
                k.sound("minecraft:block.respawn_anchor.deplete", 0.25D, 1.8D);
            }
        });
        cues.cue("curse_burn", 20, (CueKit k) -> {
            if (k.during(0, 9) && k.every(2)) {
                k.point(k.brush("adapt:glyph").tint(CURSE), k.at(0.0D, 0.2D + 0.06D * k.age(), 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 0.7D);
            }
            Vec3 burn = k.at(0.0D, 0.85D, 0.0D);
            GearMeshes.face(k, 0, GearMeshes.RUNES, CURSE.packed(), burn, Vec3.UP, 0.1D + 0.2D * Math.max(0.0D, GearMeshes.window(k, 10, 8)), 0.35D,
                    k.age() * 0.2D, GearMeshes.flare(Math.max(0.0D, GearMeshes.window(k, 10, 8))));
            GearMeshes.glint(k, 1, 0xFFFFFF, burn, 0.4D, 10, 5);
            if (k.at(10)) {
                k.sound("minecraft:block.fire.extinguish", 0.4D, 1.6D);
            }
        });
        cues.cue("echo_ghost", 80, (CueKit k) -> {
            double radius = k.number("radius", 1.0D);
            int delay = Math.max(1, k.integer("delay", 40));
            if (!k.flag("echo")) {
                double fade = Math.max(0.15D, 1.0D - (double) k.age() / delay);
                k.mesh(0, Shells.ring(GearMeshes.RIPPLE, k.at(0.0D, 0.06D, 0.0D), radius).tint(0x9A7AC8).alpha(0.7D * fade * Shells.ease((k.age() + 1.0D) / 6.0D)));
                if (k.at(0)) {
                    k.sound("minecraft:block.bell.resonate", 0.15D, 1.8D);
                }
                return;
            }
            int since = Math.max(0, k.age() - delay);
            GearMeshes.shock(k, 0, GearMeshes.RUNES, 0xE8C878, k.anchor(), radius + 0.2D, 0.2D, delay, 8);
            if (since == 0) {
                k.sound("minecraft:block.bell.resonate", 0.3D, 1.4D);
            }
            if (since == 6) {
                k.sound("minecraft:entity.splash_potion.break", 0.3D, 1.6D);
            }
        });
        cues.cue("salve_seam", 20, (CueKit k) -> {
            if (k.during(0, 10)) {
                double closing = k.age() / 10.0D;
                Vec3 top = k.at(0.0D, 0.4D - 0.7D * closing, 0.0D);
                Vec3 bottom = k.at(0.0D, -1.0D + 0.7D * closing, 0.0D);
                GearMeshes.strand(k, 0, GearMeshes.STRAND, SALVE.packed(), bottom, top, 0.07D, Math.sin(Math.PI * Math.min(1.0D, closing + 0.1D)), k.age() * 0.1D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.honey_bottle.drink", 0.3D, 1.4D);
            }
            if (k.at(11)) {
                k.cone(k.brush("minecraft:heart"), k.at(0.0D, 0.2D, 0.0D), Vec3.UP, 30.0D, 2, 0.03D, 0.06D);
                k.sound("minecraft:block.amethyst_block.resonate", 0.3D, 1.6D);
            }
        });
        cues.cue("ward_ring", 8, (CueKit k) -> {
            double rise = GearMeshes.window(k, 0, 8);
            if (rise >= 0.0D) {
                GearMeshes.fence(k, 0, GearMeshes.RUNES, WARD.packed(), k.at(0.0D, 1.6D * rise, 0.0D), 0.7D, 0.25D, 2.0D, rise * 0.3D, GearMeshes.flare(rise));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.activate", 0.25D, 2.0D);
            }
        });
        cues.cue("patina_front", 13, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.axe.scrape", 0.4D, 1.2D);
            }
            if (k.at(12)) {
                k.sound("minecraft:item.honeycomb.wax_on", 0.4D, 1.1D);
            }
        });
        cues.cue("seep_stain", 160, (CueKit k) -> {
            int since = k.age() - Math.max(0, k.integer("delay", 0));
            if (since < 0 || since > 14) {
                return;
            }
            Vec3 face = k.at(0.0D, 0.52D, 0.0D);
            if (since == 0) {
                k.sound("minecraft:block.pointed_dripstone.drip_water", 0.25D, 1.2D);
            }
            GearMeshes.shock(k, 0, GearMeshes.RIPPLE, WET.packed(), face, 0.1D, 0.5D, k.age() - since, 14);
        });
        cues.cue("cleave_wedge", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.axe.strip", 0.4D, 1.5D);
            }
        });
        cues.cue("growth_pulse", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bone_meal.use", 0.2D, 1.4D);
            }
        });
        cues.cue("fungal_spores", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fungus.place", 0.6D, 1.0D);
            }
        });
        cues.cue("haste_wave", 10, (CueKit k) -> {
            double share = GearMeshes.window(k, 0, 8);
            if (share >= 0.0D) {
                GearMeshes.swirl(k, 0, GearMeshes.SWIRL, AMETHYST.packed(), k.at(0.0D, 0.3D, 0.0D), Vec3.UP, 0.6D + 2.2D * share, 0.5D, share * 2.0D,
                        GearMeshes.flare(share));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.8D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.stone.place", 0.3D, 1.5D);
            }
        });
        cues.cue("petal_burst", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.flowering_azalea.place", 0.5D, 1.2D);
            }
        });
        cues.cue("vial_glint", 11, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.3D);
            }
            if (k.at(10)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
            }
        });
        cues.cue("shackle", 10, (CueKit k) -> {
            double close = Shells.ease((k.age() + 1.0D) / 6.0D);
            GearMeshes.fence(k, 0, GearMeshes.ROPE, 0x9A9A9A, k.at(0.0D, 0.1D, 0.0D), 0.7D - 0.35D * close, 0.12D, 0.5D, 0.0D, GearMeshes.life(k, 2, 3));
            GearMeshes.fence(k, 1, GearMeshes.ROPE, CHAIN.packed() | 0x404040, k.at(0.0D, 0.3D, 0.0D), 0.7D - 0.35D * close, 0.08D, 0.5D, 0.5D,
                    GearMeshes.life(k, 4, 3));
            if (k.at(0)) {
                k.sound("minecraft:block.chain.place", 0.5D, 1.0D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.chain.hit", 0.4D, 0.8D);
            }
        });
        cues.cue("diggers_drill", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.break", 0.4D, 1.4D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
            }
        });
        cues.cue("shared_pool", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.empty", 0.3D, 1.6D);
            }
        });
    }

    private static void actionCues(CueSet cues) {
        cues.cue("knuckle_sparks", 6, (CueKit k) -> {
            GearMeshes.slash(k, 0, 0xFFE0B0, k.anchor(), Vec3.UP, k.heading(), 0.4D, 120.0D, 40.0D, 0, 6);
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark"), k.anchor(), k.heading(), 50.0D, 3, 0.1D, 0.15D);
                k.sound("minecraft:block.anvil.land", 0.25D, 1.9D);
            }
        });
        cues.cue("quench_steam", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.5D, 1.2D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.lava.extinguish", 0.3D, 1.8D);
            }
        });
        cues.cue("timer_drain", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.totem.use", 0.2D, 1.6D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.note_block.hat", 0.3D, 1.75D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.note_block.hat", 0.3D, 1.6D);
            }
        });
        cues.cue("decoy_smoke", 18, (CueKit k) -> {
            double coil = Math.min(1.0D, k.age() / 12.0D);
            GearMeshes.swirl(k, 0, GearMeshes.VEIL, SHADOW.packed(), k.anchor(), Vec3.UP, 0.8D - 0.4D * coil, 0.6D + 1.0D * coil, k.age() * 0.4D,
                    0.85D * GearMeshes.life(k, 3, 6));
            if (k.every(4)) {
                k.scatter(k.brush("adapt:smoke_volume").tint(SHADOW), k.at(0.0D, 0.6D, 0.0D), 2, 0.4D, 0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.3D, 0.6D);
            }
            if (k.at(14)) {
                k.sound("minecraft:entity.illusioner.mirror_move", 0.4D, 1.2D);
            }
        });
        cues.cue("fist_badge", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.strong", 0.4D, 1.4D);
            }
        });
        cues.cue("scent_tint", 1, (CueKit k) -> {
        });
        cues.cue("blood_rim", 1, (CueKit k) -> {
        });
        cues.cue("red_wisp", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.5D, 1.4D);
            }
        });
        cues.cue("bottle_shatter", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.dust(GLASS, 0.6F), k.at(0.0D, 0.4D, 0.0D), 8, 0.1D, 0.15D);
                k.sound("minecraft:block.glass.break", 0.6D, 1.4D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.splash_potion.break", 0.4D, 1.2D);
            }
            if (k.during(1, 5) && k.every(2)) {
                k.cone(k.brush("adapt:brewing/drip").tint(TONIC), k.at(0.0D, 0.4D, 0.0D), DOWN, 50.0D, 6, 0.05D, 0.12D);
            }
        });
        cues.cue("quick_drink", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.drink", 0.5D, 1.5D);
            }
        });
        cues.cue("last_heartbeat", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.drink", 0.5D, 1.4D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.note_block.bass", 0.4D, 0.9D);
            }
        });
        cues.cue("steady_stance", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.place", 0.4D, 0.7D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.armor.equip_netherite", 0.3D, 1.2D);
            }
        });
    }
}
