package art.arcane.adapt.gameplay.demo;

import com.google.gson.JsonObject;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EntityProbeTest {
    @Test
    void fieldsKeepTheirOrderAndDropRepeats() {
        assertThat(EntityProbe.fields("health,pos,health,ai")).containsExactly("health", "pos", "ai");
    }

    @Test
    void playerOnlyCombatFieldsAreAbsentForAnOrdinaryMob() {
        Zombie zombie = mock(Zombie.class);
        when(zombie.getUniqueId()).thenReturn(UUID.randomUUID());
        when(zombie.getType()).thenReturn(EntityType.ZOMBIE);
        when(zombie.getRemainingAir()).thenReturn(62);
        JsonObject fields = EntityProbe.describe(zombie, EntityProbe.fields("blood,flowStacks,hourglassDeadline,remainingAir,timeDebt,comboStacks,food,saturation,apexStacks,frenzyBonus,stoneStacks,bloodTrails"), 0, 0, 0);
        assertThat(fields.get("remainingAir").getAsInt()).isEqualTo(62);
        for (String name : List.of("blood", "flowStacks", "hourglassDeadline", "timeDebt", "comboStacks", "food", "saturation", "apexStacks", "frenzyBonus", "stoneStacks", "bloodTrails")) {
            assertThat(fields.get(name).isJsonNull()).isTrue();
        }
    }

    @Test
    void anUnknownFieldIsRejected() {
        assertThatThrownBy(() -> EntityProbe.fields("health,mood")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mood");
        assertThatThrownBy(() -> EntityProbe.fields("")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void describeReportsThePlateRelativePositionAndTheLivingFields() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        Zombie zombie = mock(Zombie.class);
        when(zombie.getUniqueId()).thenReturn(id);
        when(zombie.getType()).thenReturn(EntityType.ZOMBIE);
        when(zombie.getLocation()).thenReturn(new Location(null, 104.25, 65.0, -48.5));
        when(zombie.getVelocity()).thenReturn(new Vector(0.1, -0.0784, 0));
        when(zombie.getHealth()).thenReturn(13.5);
        when(zombie.getAbsorptionAmount()).thenReturn(3.75);
        when(zombie.getFireTicks()).thenReturn(-1);
        when(zombie.getScoreboardTags()).thenReturn(Set.of("walker", "foe"));
        when(zombie.hasAI()).thenReturn(true);
        Player actor = mock(Player.class);
        when(actor.getUniqueId()).thenReturn(UUID.fromString("00000000-0000-0000-0000-00000000000b"));
        when(actor.getType()).thenReturn(EntityType.PLAYER);
        when(actor.getName()).thenReturn("Actor");
        when(zombie.getTarget()).thenReturn(actor);

        JsonObject described = EntityProbe.describe(zombie, List.of("pos", "health", "absorption", "fire", "tags", "ai", "target", "velocity"),
                100, 64, -40);

        assertThat(described.toString()).isEqualTo("{\"uuid\":\"00000000-0000-0000-0000-00000000000a\",\"type\":\"minecraft:zombie\","
                + "\"pos\":[4.25,1.0,-8.5],\"health\":13.5,\"absorption\":3.75,\"fire\":0,\"tags\":[\"foe\",\"walker\"],\"ai\":true,"
                + "\"target\":{\"uuid\":\"00000000-0000-0000-0000-00000000000b\",\"type\":\"minecraft:player\",\"name\":\"Actor\"},"
                + "\"velocity\":[0.1,-0.0784,0.0]}");
    }

    @Test
    void aDisarmedMobHasZeroItemsAndAnEntityWithoutHandsHasNoReading() {
        Zombie mob = mock(Zombie.class);
        when(mob.getUniqueId()).thenReturn(UUID.randomUUID());
        when(mob.getType()).thenReturn(EntityType.ZOMBIE);
        EntityEquipment equipment = mock(EntityEquipment.class);
        ItemStack sword = mock(ItemStack.class);
        when(sword.getType()).thenReturn(Material.IRON_SWORD);
        when(sword.getAmount()).thenReturn(1);
        when(equipment.getItemInMainHand()).thenReturn(sword).thenReturn(null);
        when(mob.getEquipment()).thenReturn(equipment);
        List<String> fields = EntityProbe.fields("mainhandCount,lastRitesMillis");

        JsonObject armed = EntityProbe.describe(mob, fields, 0, 0, 0);
        assertThat(armed.get("mainhandCount").getAsInt()).isEqualTo(1);
        assertThat(armed.get("lastRitesMillis").isJsonNull()).isTrue();
        assertThat(EntityProbe.describe(mob, fields, 0, 0, 0).get("mainhandCount").getAsInt()).isZero();
        when(mob.getEquipment()).thenReturn(null);
        assertThat(EntityProbe.describe(mob, fields, 0, 0, 0).get("mainhandCount").isJsonNull()).isTrue();
    }

    @Test
    void shieldCooldownReadsPlayerTicksAndIsNullForMobs() {
        Player blocker = mock(Player.class);
        when(blocker.getUniqueId()).thenReturn(UUID.randomUUID());
        when(blocker.getType()).thenReturn(EntityType.PLAYER);
        when(blocker.getCooldown(Material.SHIELD)).thenReturn(114, 0);
        Zombie mob = mock(Zombie.class);
        when(mob.getUniqueId()).thenReturn(UUID.randomUUID());
        when(mob.getType()).thenReturn(EntityType.ZOMBIE);
        List<String> fields = EntityProbe.fields("shieldCooldown");

        assertThat(EntityProbe.describe(blocker, fields, 0, 0, 0).get("shieldCooldown").getAsInt()).isEqualTo(114);
        assertThat(EntityProbe.describe(blocker, fields, 0, 0, 0).get("shieldCooldown").getAsInt()).isZero();
        assertThat(EntityProbe.describe(mob, fields, 0, 0, 0).get("shieldCooldown").isJsonNull()).isTrue();
    }

    @Test
    void livingFieldsOfALifelessEntityAreNull() {
        Entity item = mock(Entity.class);
        when(item.getUniqueId()).thenReturn(UUID.randomUUID());
        when(item.getType()).thenReturn(EntityType.ITEM);

        JsonObject described = EntityProbe.describe(item, List.of("health", "ai", "target", "mainhand"), 0, 0, 0);

        assertThat(described.get("health").isJsonNull()).isTrue();
        assertThat(described.get("ai").isJsonNull()).isTrue();
        assertThat(described.get("target").isJsonNull()).isTrue();
        assertThat(described.get("mainhand").isJsonNull()).isTrue();
    }
}
