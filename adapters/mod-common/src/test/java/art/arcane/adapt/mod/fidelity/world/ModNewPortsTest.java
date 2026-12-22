package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.FireworkPort;
import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Rgb;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.component.UseEffects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A unit test has no registry load to bind default components, so the items used here are bound by hand. */
class ModNewPortsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (Item item : List.of(Items.STICK, Items.CROSSBOW, Items.ARROW, Items.FIREWORK_ROCKET)) {
            if (!item.builtInRegistryHolder().areComponentsBound()) {
                item.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build());
            }
        }
    }

    private static ItemRef stack(Item item) {
        return ModRefs.item(new ItemStack(item));
    }

    @Test
    void rocketsCarryClampedFlightAndTheirBursts() {
        FireworkPort.Burst burst = new FireworkPort.Burst(FireworkPort.Shape.STAR, List.of(new Rgb(255, 0, 0)), List.of(), true,
            false);
        ItemRef rocket = new ModFireworkPort().rocket(9, List.of(burst));

        assertNotNull(rocket);
        Fireworks fireworks = ModRefs.item(rocket).get(DataComponents.FIREWORKS);
        assertEquals(3, fireworks.flightDuration());
        FireworkExplosion explosion = fireworks.explosions().getFirst();
        assertEquals(FireworkExplosion.Shape.STAR, explosion.shape());
        assertEquals(0xFF0000, explosion.colors().getInt(0));
        assertTrue(explosion.hasTrail());
        assertFalse(explosion.hasTwinkle());
    }

    @Test
    void burstsWithoutColorsGoOffWhite() {
        FireworkPort.Burst burst = new FireworkPort.Burst(FireworkPort.Shape.BURST, List.of(), List.of(), false, false);
        Fireworks fireworks = ModRefs.item(new ModFireworkPort().rocket(-1, List.of(burst))).get(DataComponents.FIREWORKS);

        assertEquals(0, fireworks.flightDuration());
        assertEquals(0xFFFFFF, fireworks.explosions().getFirst().colors().getInt(0));
    }

    @Test
    void launchingNeedsAWorld() {
        assertNull(new ModFireworkPort().launch(null, art.arcane.adapt.platform.value.Vec3.UP, stack(Items.FIREWORK_ROCKET), null));
    }

    @Test
    void crossbowChargesRoundTrip() {
        ModItemComponentPort components = new ModItemComponentPort();
        ItemRef crossbow = stack(Items.CROSSBOW);

        assertTrue(components.setChargedProjectiles(crossbow, List.of(stack(Items.ARROW), stack(Items.ARROW))));
        List<ItemRef> charged = components.chargedProjectiles(crossbow);

        assertEquals(2, charged.size());
        assertTrue(ModRefs.item(charged.getFirst()).is(Items.ARROW));
    }

    @Test
    void chargesAreRefusedForOtherItems() {
        ModItemComponentPort components = new ModItemComponentPort();

        assertFalse(components.setChargedProjectiles(stack(Items.STICK), List.of(stack(Items.ARROW))));
        assertTrue(components.chargedProjectiles(stack(Items.STICK)).isEmpty());
    }

    @Test
    void blockingIsStampedAndClearedBackToThePrototype() {
        ModItemComponentPort components = new ModItemComponentPort();
        ItemRef stick = stack(Items.STICK);

        assertTrue(components.blocksAttacks(stick, new ItemComponentPort.BlocksAttacksSpec(0.5F, 2.0F, 0.6F, 60.0F)));
        BlocksAttacks stamped = ModRefs.item(stick).get(DataComponents.BLOCKS_ATTACKS);
        assertEquals(0.5F, stamped.blockDelaySeconds());
        assertEquals(2.0F, stamped.disableCooldownScale());
        assertEquals(0.6F, stamped.damageReductions().getFirst().factor());
        assertEquals(60.0F, stamped.damageReductions().getFirst().horizontalBlockingAngle());

        assertTrue(components.blocksAttacks(stick, null));
        assertNull(ModRefs.item(stick).get(DataComponents.BLOCKS_ATTACKS));
    }

    @Test
    void useEffectsAreStampedAndCleared() {
        ModUseTimePort uses = new ModUseTimePort();
        ItemRef stick = stack(Items.STICK);

        assertTrue(uses.stampUseEffects(stick, 1.5D, true));
        UseEffects stamped = ModRefs.item(stick).get(DataComponents.USE_EFFECTS);
        assertEquals(1.0F, stamped.speedMultiplier());
        assertTrue(stamped.canSprint());

        uses.clearUseEffects(stick);
        assertNull(ModRefs.item(stick).get(DataComponents.USE_EFFECTS));
        assertFalse(uses.stampUseEffects(stick, Double.NaN, false));
        assertFalse(uses.setUseRemaining(null, 5));
    }

    @Test
    void harvestHooksOnlyAnswerServerPlayers() {
        Subscription subscription = new ModDestroySpeedPort().onHarvestCheck((player, block) -> true);
        try {
            assertFalse(ModDestroySpeedPort.harvest(null, null));
        } finally {
            subscription.cancel();
        }
        assertSame(Subscription.NONE, new ModDestroySpeedPort().onHarvestCheck(null));
    }

    @Test
    void worldPortsRefuseMissingWorlds() {
        assertNull(new ModCloudPort().spawnCloud(null, PotionContents.EMPTY, 3.0D, 100, null));
        assertSame(PotionContents.EMPTY, new ModCloudPort().contents(null));
        assertEquals(0.0D, new ModCloudPort().radius(null));
        assertNull(new ModFallingBlockPort().spawn(null, null, true, true));
        assertNull(new ModEntitySnapshotPort().capture(null, true));
        assertNull(new ModEntitySnapshotPort().spawn(new byte[] {0, 1}, null, false));
    }
}
