package art.arcane.adapt.client.wave;

import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** What break waves, shockwaves and fly-ins do to the client world. */
public interface WaveWorld {
    /** Sets the destroy stage 0 to 9 of a block under {@code id}; any other stage removes it. */
    void destroyProgress(int id, int x, int y, int z, int stage);

    /** Kicks the top of the block column near {@code y} at x, z upwards with block particles. */
    void bounce(double x, double y, double z, double strength);

    /** Shows one flown item model under {@code key} for this tick. */
    void item(Object key, ItemFlight.Model model);

    /** One experience orb sprite at a point of its flight. */
    void experienceSprite(double x, double y, double z);

    void sound(Id sound, double x, double y, double z);

    /** Where a flight ending at {@code end} lands on an entity by network id, or null when it is not loaded. */
    Vec3 landing(int entityId, FlyInSpec.FlightEnd end);

    /** Called once at the end of every tick, after every flight showed its models. */
    void endTick();
}
