package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.world.FlyInPath;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemFlightTest {
    private static final Id DIAMOND = Id.minecraft("diamond");

    @AfterEach
    void clear() {
        ItemFlight.clear();
    }

    @Test
    void aShownModelIsEasedFromLastTicksPose() {
        ItemFlight.show("a", model(0.0D));
        ItemFlight.tick();
        ItemFlight.show("a", model(2.0D));

        List<ItemFlight.Model> frame = ItemFlight.frame(0.25F);

        assertEquals(1, frame.size());
        assertEquals(0.5D, frame.get(0).position().x(), 1.0E-9D);
    }

    @Test
    void aModelNotShownAgainIsDropped() {
        ItemFlight.show("a", model(0.0D));
        ItemFlight.tick();
        ItemFlight.tick();

        assertTrue(ItemFlight.frame(0.0F).isEmpty());
    }

    @Test
    void aModelShrunkToNothingIsNotDrawn() {
        ItemFlight.show("a", new ItemFlight.Model(DIAMOND, Vec3.ZERO, Quat.IDENTITY, 0.0D));

        assertTrue(ItemFlight.frame(1.0F).isEmpty());
    }

    @Test
    void aLaunchedItemFliesByItselfAndShrinksIntoItsEnd() {
        CueKit kit = kit();
        Vec3 from = new Vec3(0, 65, 0);
        Vec3 to = new Vec3(0, 64, 0);
        ItemFlight.launch(kit, DIAMOND, from, to, 5, 0.0D, 0.2D);
        ItemFlight.launch(kit, DIAMOND, from, to, 5, 0.0D, 0.2D);

        ItemFlight.tick();
        List<ItemFlight.Model> first = ItemFlight.frame(1.0F);
        assertEquals(1, first.size());
        assertEquals(64.8D, first.get(0).position().y(), 1.0E-9D);
        assertEquals(FlyInPath.ITEM_SCALE, first.get(0).scale(), 1.0E-9D);

        ItemFlight.tick();
        ItemFlight.tick();
        ItemFlight.tick();
        assertEquals(FlyInPath.ITEM_SCALE / 3.0D, ItemFlight.frame(1.0F).get(0).scale(), 1.0E-9D);
        ItemFlight.tick();
        assertTrue(ItemFlight.frame(1.0F).isEmpty());
        ItemFlight.tick();
        ItemFlight.tick();
        assertTrue(ItemFlight.frame(0.0F).isEmpty());
    }

    @Test
    void aModelOfAFlightFollowsTheSharedPath() {
        Vec3 from = Vec3.ZERO;
        Vec3 to = new Vec3(4, 0, 0);
        ItemFlight.Model middle = ItemFlight.model(DIAMOND, from, to, 1.0D, 4.0D, 8, FlyInSpec.Orientation.SPIN,
                FlyInPath.SPIN_PER_TICK, true);

        assertEquals(new Vec3(2.0D, 1.0D, 0.0D), middle.position());
        assertEquals(FlyInPath.turn(FlyInSpec.Orientation.SPIN, new Vec3(1, 0, 0), 4.0D, FlyInPath.SPIN_PER_TICK),
                middle.rotation());
    }

    private static ItemFlight.Model model(double x) {
        return new ItemFlight.Model(DIAMOND, new Vec3(x, 0, 0), Quat.IDENTITY, FlyInPath.ITEM_SCALE);
    }

    private static CueKit kit() {
        CueKit.Sink sink = new CueKit.Sink() {
            @Override
            public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy,
                                 double vz) {
            }

            @Override
            public void sound(Id sound, Vec3 at, float volume, float pitch) {
            }

            @Override
            public boolean known(Id particle) {
                return true;
            }

            @Override
            public double density() {
                return 1.0D;
            }

            @Override
            public Vec3 motion(int entityId) {
                return null;
            }

            @Override
            public Vec3 look(int entityId) {
                return null;
            }

            @Override
            public Vec3 position(UUID entity) {
                return null;
            }

            @Override
            public boolean firstPersonActor(int entityId, Vec3 anchor) {
                return false;
            }
        };
        return new CueKit(sink, 0, 10, false, new Vec3(0, 64, 0), FxArgs.EMPTY, -1, Id.adapt("herbalism"), new Random(1));
    }
}
