package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Stand effects stay near the bottle necks. A thrown brew draws at the impact or follows the affected creature.
 */
public final class BrewingCues {
    private static final Vec3[] BOTTLES = {new Vec3(0.31D, 0.0D, 0.0D), new Vec3(-0.16D, 0.0D, 0.27D), new Vec3(-0.16D, 0.0D, -0.27D)};
    private static final Vec3 DOWN = new Vec3(0.0D, -1.0D, 0.0D);
    private static final Rgb AMETHYST = Rgb.of(0xB48CF0);
    private static final Rgb SALVE = Rgb.of(0x7DE08A);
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
            if (k.at(0)) {
                k.point(k.brush("minecraft:small_flame"), k.at(0.11, 0, 0), new Vec3(-0.012, 0.02, 0));
            }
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
            if (k.at(0)) {
                k.point(k.brush("minecraft:ash"), k.at(0, 0.1, 0), new Vec3(0.01, 0.016, 0));
            }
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
        cues.cue("nausea_helix", 13, BrewDrops::nausea);
        cues.cue("elixir_swirl", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.6D, 1.1D);
            }
            if (k.at(9)) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.35D, 1.3D);
            }
        });
        cues.cue("fatigue_sag", 9, BrewDrops::fatigue);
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
        cues.cue("splash_ring", 12, BrewDrops::shelf);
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
        cues.cue("curse_burn", 13, BrewDrops::cleanse);
        cues.cue("echo_ghost", 80, BrewDrops::echo);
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
        cues.cue("pet_flick", 8, BrewDrops::pet);
        cues.cue("brawler_grip", 7, BrewDrops::grip);
        cues.cue("ward_ring", 10, BrewDrops::golem);
        cues.cue("patina_front", 13, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.axe.scrape", 0.4D, 1.2D);
            }
            if (k.at(12)) {
                k.sound("minecraft:item.honeycomb.wax_on", 0.4D, 1.1D);
            }
        });
        cues.cue("seep_stain", 160, BrewDrops::seep);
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
        cues.cue("shackle", 10, BrewDrops::hobble);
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
        cues.cue("decoy_smoke", 1, (CueKit k) -> {
            if (k.at(0)) {
                // The decoy itself already has a single wisp where it split.
                k.sound("minecraft:item.bottle.empty", 0.16D, 0.78D);
            }
        });
        cues.cue("fist_badge", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.strong", 0.4D, 1.4D);
            }
        });
        cues.cue("scent_tint", 11, BrewDrops::scent);
        cues.cue("blood_rim", 9, BrewDrops::vintage);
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
