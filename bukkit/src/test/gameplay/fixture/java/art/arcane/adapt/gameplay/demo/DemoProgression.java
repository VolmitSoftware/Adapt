package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.Adapt;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.adaptation.agility.upgraded.GrapplingLine;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.adaptation.discovery.LongRoad;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.entity.EntityTameEvent;

/** Equipment and route prerequisites shared by the learned take and its control. No ability is fired here. */
public final class DemoProgression {
    private static final DataKey<UUID> MAKER = DataKey.adapt("masterwork_maker", DataCodecs.UUID_STRING);
    private static final DataKey<Integer> RESERVE = DataKey.adapt("masterwork_reserve", DataCodecs.INT);
    private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
            EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final Id VILLAGE = Id.minecraft("village_plains");

    private DemoProgression() {
    }

    public static String crafted(Player actor, int slot) {
        if (slot < 0 || slot > 8) {
            throw new IllegalArgumentException("Expected a hotbar slot");
        }
        PlayerRef ref = BukkitRefs.player(actor);
        ItemRef item = ref.inventory().item(slot);
        if (item == null || item.isEmpty()) {
            throw new IllegalStateException("Empty crafting slot " + slot);
        }
        Forging.stamp(item, ref);
        ref.inventory().setItem(slot, item);
        if (!Forging.craftedBy(ref.inventory().item(slot), ref)) {
            throw new IllegalStateException("The item did not retain the crafter");
        }
        return "ADAPT_QA DEMO CRAFTED slot=" + slot;
    }

    private static LivingEntity tagged(Player actor, String tag) {
        List<LivingEntity> matches = actor.getNearbyEntities(32, 16, 32).stream()
                .filter(LivingEntity.class::isInstance).filter((entity) -> !(entity instanceof Player))
                .filter((entity) -> entity.getScoreboardTags().contains(tag))
                .map(LivingEntity.class::cast).toList();
        if (matches.size() != 1) {
            throw new IllegalArgumentException("Expected one living stage mob tagged " + tag);
        }
        return matches.getFirst();
    }

    public static String tame(Player actor, String tag) {
        if (!(tagged(actor, tag) instanceof Tameable pet)
                || (pet.getOwner() != null && !actor.getUniqueId().equals(pet.getOwner().getUniqueId()))) {
            throw new IllegalArgumentException("Expected an unowned or studio-owned pet");
        }
        EntityTameEvent tamed = new EntityTameEvent((LivingEntity) pet, actor);
        Bukkit.getPluginManager().callEvent(tamed);
        if (tamed.isCancelled()) {
            throw new IllegalStateException("Taming was refused");
        }
        pet.setOwner(actor);
        return "ADAPT_QA DEMO TAME tag=" + tag;
    }

    /** Start an encounter off camera. Navigation, hit timing and damage are all vanilla. */
    public static String aggro(Player actor, String hunter, String prey) {
        LivingEntity target = "actor".equals(prey) ? actor : tagged(actor, prey);
        if (!(tagged(actor, hunter) instanceof Mob mob) || mob.equals(target)) {
            throw new IllegalArgumentException("Expected a distinct attacking mob");
        }
        mob.setTarget(target);
        if (!target.equals(mob.getTarget())) {
            throw new IllegalStateException("Attacker refused its quarry");
        }
        return "ADAPT_QA DEMO AGGRO " + hunter + " " + prey;
    }

    public static String armor(Player actor) {
        PlayerInventoryRef inventory = BukkitRefs.player(actor).inventory();
        for (EquipmentSlot slot : ARMOR) {
            ItemRef piece = inventory.armor(slot);
            if (piece == null || piece.isEmpty() || piece.data().get(CraftingMasterwork.MASTERWORK_KEY) == null) {
                throw new IllegalStateException("Expected Masterwork equipment in " + slot);
            }
        }
        for (EquipmentSlot slot : ARMOR) {
            ItemRef piece = inventory.armor(slot);
            piece.data().set(MAKER, actor.getUniqueId());
            piece.data().set(RESERVE, 100);
            inventory.setArmor(slot, piece);
            ItemRef fitted = inventory.armor(slot);
            if (!actor.getUniqueId().equals(CraftingMasterwork.maker(fitted)) || CraftingMasterwork.reserve(fitted) != 100) {
                throw new IllegalStateException("Worn Masterwork did not retain the maker and reserve in " + slot);
            }
        }
        return "ADAPT_QA DEMO FORGE_STAMP pieces=4 reserve=400";
    }

    public static String line(Player actor, String material) {
        int tier = switch (material) {
            case "gold" -> 1;
            case "diamond" -> 2;
            case "netherite" -> 3;
            default -> throw new IllegalArgumentException("Unsupported line material " + material);
        };
        PlayerInventoryRef inventory = BukkitRefs.player(actor).inventory();
        for (int slot = 0; slot < 9; slot++) {
            ItemRef line = inventory.item(slot);
            if (line != null && !line.isEmpty() && GrapplingLine.ITEM.is(line)) {
                line.data().set(GrapplingLine.LINE_TIER, tier);
                inventory.setItem(slot, line);
                inventory.setHeldSlot(slot);
                if (!Integer.valueOf(tier).equals(inventory.mainHand().data().get(GrapplingLine.LINE_TIER))) {
                    throw new IllegalStateException("The selected line did not retain its material");
                }
                return "ADAPT_QA DEMO LINE_TIER slot=" + slot + " material=" + material;
            }
        }
        throw new IllegalStateException("A Grappling Line must be in the hotbar");
    }

    public static String pin(Player actor, int dx, int dy, int dz) {
        PlayerRef ref = BukkitRefs.player(actor);
        Omniscience atlas = AdaptApi.content().adaptation(Omniscience.ID).filter(Omniscience.class::isInstance)
                .map(Omniscience.class::cast).orElseThrow();
        Loc at = ref.location().add(dx, dy, dz);
        for (Loc pin : atlas.pinned(ref)) {
            if (pin.world().uid().equals(at.world().uid()) && pin.position().subtract(at.position()).lengthSquared() < 1D) {
                return "ADAPT_QA DEMO ATLAS_PIN existing=true";
            }
        }
        if (!atlas.pinPoint(ref, at, Text.literal("North road"))) {
            throw new IllegalStateException("Atlas refused the route waypoint");
        }
        return "ADAPT_QA DEMO ATLAS_PIN existing=false";
    }

    /** The south end of the actual village road in the ruins template. Refuse stale or missing generation. */
    public static String villageApproach(Player actor) {
        World world = actor.getWorld();
        Location start = new Location(world, 1848.5D, 67D, 2576.5D, 176F, 7F);
        if (world.getEnvironment() != World.Environment.NORMAL || world.getSeed() != 5015990014399265665L
                || actor.getLocation().distanceSquared(start) > 110D * 110D) {
            throw new IllegalStateException("Village approach requires the ruins site in the studio overworld");
        }
        // The runtime can include the terrain blend around the generated pieces in its
        // structure bounds. Both paths are flat stretches in this template, facing north.
        if (!crossesVillage(world, start)) {
            start = new Location(world, 1869.5D, 67D, 2589.5D, 180F, 7F);
            if (!crossesVillage(world, start)) {
                throw new IllegalStateException("Neither clear approach crosses the generated village boundary");
            }
        }
        if (!actor.teleport(start)) {
            throw new IllegalStateException("Cannot reach the village approach");
        }
        PlayerRef ref = BukkitRefs.player(actor);
        PlayerData data = Adapt.instance.getAdaptServer().getPlayer(ref).getData();
        String key = "discovery.trailblazer.structure." + VILLAGE;
        double previouslyLogged = data.getStat(key);
        if (previouslyLogged > 0D) {
            data.addStat(key, -previouslyLogged);
        }
        // Log the starting biome off camera so the first scan inside can discover the village itself.
        FirstVisits.record(AdaptApi.players().find(ref).orElseThrow(), ref, List.of());
        return "ADAPT_QA DEMO VILLAGE_APPROACH structure=" + VILLAGE + " origin="
                + start.getBlockX() + "," + start.getBlockY() + "," + start.getBlockZ();
    }

    private static boolean crossesVillage(World world, Location start) {
        int x = start.getBlockX();
        int y = start.getBlockY();
        for (int z = start.getBlockZ() - 7; z <= start.getBlockZ(); z++) {
            if (!world.getBlockAt(x, y - 1, z).getType().isSolid() || !world.getBlockAt(x, y, z).isPassable()
                    || !world.getBlockAt(x, y + 1, z).isPassable()) {
                return false;
            }
        }
        Loc outside = new Loc(BukkitRefs.world(world), start.getX(), start.getY(), start.getZ());
        return !insideVillage(outside) && insideVillage(outside.add(0D, 0D, -7D));
    }

    /** Align the practice bank with the native village centre without cutting into the village itself. */
    public static String surveyApproach(Player actor) {
        World world = actor.getWorld();
        Location road = new Location(world, 1848.5D, 67D, 2569.5D);
        if (world.getEnvironment() != World.Environment.NORMAL || world.getSeed() != 5015990014399265665L
                || actor.getLocation().distanceSquared(road) > 110D * 110D) {
            throw new IllegalStateException("Survey bank requires the ruins site in the studio overworld");
        }
        Loc inside = new Loc(BukkitRefs.world(world), road.getX(), road.getY(), road.getZ());
        GeneratedStructure village = FirstVisits.structuresAround(inside).stream()
                .filter((GeneratedStructure found) -> VILLAGE.equals(found.structure()))
                .findFirst().orElseThrow(() -> new IllegalStateException("The generated village is absent"));
        int x = (int) Math.floor(village.bounds().center().x());
        int z = (int) Math.floor(village.bounds().center().z()) + 12;
        int y = (int) Math.ceil(village.bounds().maxY()) + 24;
        if (y >= world.getMaxHeight() - 2 || !world.getBlockAt(x, y, z).isPassable()
                || !world.getBlockAt(x, y + 1, z).isPassable()) {
            throw new IllegalStateException("No clear space for the survey bank");
        }
        // Only use the empty volume above the village or the bank left by the preceding control run.
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -17; dz <= 2; dz++) {
                for (int dy = -14; dy < 0; dy++) {
                    Material cell = world.getBlockAt(x + dx, y + dy, z + dz).getType();
                    if (!cell.isAir() && cell != Material.DIRT && cell != Material.GRASS_BLOCK) {
                        throw new IllegalStateException("The survey bank would overwrite an existing feature");
                    }
                }
            }
        }
        world.getBlockAt(x, y - 1, z).setType(Material.GRASS_BLOCK, false);
        if (!actor.teleport(new Location(world, x + 0.5D, y, z + 0.5D, 180F, 35F))) {
            throw new IllegalStateException("Cannot reach the survey bank");
        }
        return "ADAPT_QA DEMO SURVEY_APPROACH structure=" + village.structure() + " bounds=" + village.bounds();
    }

    private static boolean insideVillage(Loc at) {
        return FirstVisits.structuresAround(at).stream()
                .anyMatch((GeneratedStructure found) -> VILLAGE.equals(found.structure()));
    }

    public static String villageReading(Player actor) {
        PlayerRef ref = BukkitRefs.player(actor);
        DiscoverySixthSense sense = AdaptApi.content().adaptation(DiscoverySixthSense.ID)
                .filter(DiscoverySixthSense.class::isInstance).map(DiscoverySixthSense.class::cast).orElseThrow();
        return "ADAPT_QA DEMO VILLAGE_READING inside=" + insideVillage(ref.location())
                + " logged=" + FirstVisits.logged(AdaptApi.players().find(ref).orElseThrow(), VILLAGE)
                + " skipped=" + LongRoad.skips(sense, ref, VILLAGE);
    }
}
