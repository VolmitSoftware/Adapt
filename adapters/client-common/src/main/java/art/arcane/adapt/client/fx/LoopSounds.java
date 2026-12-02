package art.arcane.adapt.client.fx;

import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.HashMap;
import java.util.Map;

/**
 * Sustained sounds held by cues: one looping copy per entity and sound. A cue holds it each tick with the volume and
 * pitch it wants; the copy eases to them, and fades out and stops once nothing holds it.
 */
final class LoopSounds {
    /** Volume gained per tick while fading in, and lost per tick while fading out. */
    static final float FADE_IN = 0.06F;
    static final float FADE_OUT = 0.04F;
    /** Ticks without a hold before the loop starts to fade out. */
    static final int RELEASE_TICKS = 3;
    /** Client ticks a loop gets to start before one the sound engine does not play is started again. */
    static final int RESTART_TICKS = 10;
    private static final Map<Key, Loop> ACTIVE = new HashMap<>();
    private static int clock;

    private LoopSounds() {
    }

    private record Key(int entityId, Id sound) {
    }

    /** Keeps {@code sound} looping at {@code at} for another tick, easing to {@code volume} and {@code pitch}. */
    static void hold(Id sound, int entityId, Vec3 at, float volume, float pitch) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || sound == null) {
            return;
        }
        int now = clock;
        Key key = new Key(entityId, sound);
        Loop loop = ACTIVE.get(key);
        if (loop != null && (loop.isStopped() || (lapsed(now, loop.startedAt) && !minecraft.getSoundManager().isActive(loop)))) {
            loop = null;
        }
        if (loop == null) {
            loop = new Loop(key, at, pitch, now);
            ACTIVE.put(key, loop);
            minecraft.getSoundManager().play(loop);
        }
        loop.hold(at, volume, pitch);
    }

    /** Counts one client tick; the cue runtime calls it while a world is loaded. */
    static void tick() {
        clock++;
    }

    /** Forgets every loop; the sound engine has already dropped them when the world goes. */
    static void clear() {
        ACTIVE.clear();
    }

    /**
     * Whether a loop started at client tick {@code startedAt} has had its chance to play by tick {@code now}; past
     * that, one the sound engine no longer plays (refused, or stopped with every other sound) is started again.
     */
    static boolean lapsed(int now, int startedAt) {
        return now - startedAt >= RESTART_TICKS || now < startedAt;
    }

    /** Volume after one tick of easing from {@code current} to {@code target}. */
    static float eased(float current, float target) {
        return target > current ? Math.min(target, current + FADE_IN) : Math.max(target, current - FADE_OUT);
    }

    private static final class Loop extends AbstractTickableSoundInstance {
        private final Key key;
        private float targetVolume;
        private float targetPitch;
        private final int startedAt;
        private int idle;

        private Loop(Key key, Vec3 at, float pitch, int startedAt) {
            super(SoundEvent.createVariableRangeEvent(ModRefs.identifier(key.sound())), SoundSource.PLAYERS,
                    SoundInstance.createUnseededRandom());
            this.key = key;
            this.startedAt = startedAt;
            this.looping = true;
            this.delay = 0;
            this.volume = 0.0F;
            this.pitch = pitch;
            this.targetPitch = pitch;
            place(at);
        }

        private void hold(Vec3 at, float volume, float pitch) {
            targetVolume = Math.max(0.0F, volume);
            targetPitch = pitch;
            idle = 0;
            place(at);
        }

        private void place(Vec3 at) {
            x = at.x();
            y = at.y();
            z = at.z();
        }

        @Override
        public void tick() {
            if (++idle > RELEASE_TICKS) {
                targetVolume = 0.0F;
            }
            volume = eased(volume, targetVolume);
            pitch += (targetPitch - pitch) * 0.2F;
            if (volume <= 0.0F && idle > RELEASE_TICKS) {
                ACTIVE.remove(key, this);
                stop();
            }
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
