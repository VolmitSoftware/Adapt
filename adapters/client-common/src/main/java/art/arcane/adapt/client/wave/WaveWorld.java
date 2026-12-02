package art.arcane.adapt.client.wave;

import art.arcane.adapt.platform.value.Id;

/** What break waves, shockwaves and fly-ins do to the client world. */
public interface WaveWorld {
    /** Sets the destroy stage 0 to 9 of a block under {@code id}; any other stage removes it. */
    void destroyProgress(int id, int x, int y, int z, int stage);

    /** Kicks the top of the block column near {@code y} at x, z upwards with block particles. */
    void bounce(double x, double y, double z, double strength);

    /** One item sprite at a point of its flight. */
    void itemSprite(Id item, double x, double y, double z);

    /** One experience orb sprite at a point of its flight. */
    void experienceSprite(double x, double y, double z);

    void sound(Id sound, double x, double y, double z);

    /** The eye-level position of an entity by network id, or null when it is not loaded. */
    double[] entityPosition(int entityId);
}
