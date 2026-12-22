package art.arcane.adapt.client.wave;

import art.arcane.adapt.api.world.FlyInPath;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/** Break waves, shockwaves and fly-ins advanced one client tick at a time against a {@link WaveWorld}. */
final class WaveRuntime {
    static final int MAX_STAGE = 9;
    static final int LIMIT = 64;
    private static final double BOUNCE_SPACING = 1.5D;
    private static final int MAX_BOUNCES = 96;

    private final List<Wave> waves = new ArrayList<>();
    private final List<Shock> shocks = new ArrayList<>();
    private final List<Flight> flights = new ArrayList<>();
    private int nextProgressId = Integer.MIN_VALUE / 2;

    synchronized void accept(FxFrame.BreakWave frame) {
        if (waves.size() >= LIMIT || frame.ordered().isEmpty()) {
            return;
        }
        int[] ids = new int[frame.ordered().size()];
        for (int index = 0; index < ids.length; index++) {
            ids[index] = nextProgressId++;
        }
        waves.add(new Wave(frame, ids, new int[ids.length]));
    }

    synchronized void accept(FxFrame.Shock frame) {
        if (shocks.size() < LIMIT) {
            shocks.add(new Shock(frame));
        }
    }

    /** Takes a fly-in; one that repeats a fly-in taken this tick, item for item, is dropped. */
    synchronized void accept(FxFrame.FlyIn frame) {
        if (flights.size() >= LIMIT) {
            return;
        }
        for (Flight flight : flights) {
            if (flight.twin(frame)) {
                return;
            }
        }
        flights.add(new Flight(frame));
    }

    synchronized void tick(WaveWorld world) {
        for (Iterator<Wave> iterator = waves.iterator(); iterator.hasNext(); ) {
            if (iterator.next().tick(world)) {
                iterator.remove();
            }
        }
        for (Iterator<Shock> iterator = shocks.iterator(); iterator.hasNext(); ) {
            if (iterator.next().tick(world)) {
                iterator.remove();
            }
        }
        for (Iterator<Flight> iterator = flights.iterator(); iterator.hasNext(); ) {
            if (iterator.next().tick(world)) {
                iterator.remove();
            }
        }
        world.endTick();
    }

    /** Removes every running wave, clearing the destroy stages it set. */
    synchronized void clear(WaveWorld world) {
        if (world != null) {
            for (Wave wave : waves) {
                wave.clear(world);
            }
        }
        waves.clear();
        shocks.clear();
        flights.clear();
    }

    /** The current ring of each running shockwave as {x, y, z, radius, strength}. */
    synchronized List<double[]> rings() {
        List<double[]> out = new ArrayList<>(shocks.size());
        for (Shock shock : shocks) {
            Vec3 center = shock.frame.center();
            out.add(new double[]{center.x(), center.y(), center.z(), shock.radius(), shock.frame.strength()});
        }
        return out;
    }

    synchronized int running() {
        return waves.size() + shocks.size() + flights.size();
    }

    private static final class Wave {
        private final FxFrame.BreakWave frame;
        private final int[] ids;
        private final int[] shown;
        private int age;

        private Wave(FxFrame.BreakWave frame, int[] ids, int[] shown) {
            this.frame = frame;
            this.ids = ids;
            this.shown = shown;
            Arrays.fill(shown, -1);
        }

        private boolean tick(WaveWorld world) {
            boolean done = true;
            int stageTicks = Math.max(0, frame.stageTicks());
            int perTick = Math.max(1, frame.blocksPerTick());
            for (int index = 0; index < ids.length; index++) {
                int start = index / perTick;
                int elapsed = age - start;
                int stage;
                if (elapsed < 0) {
                    done = false;
                    continue;
                } else if (elapsed >= stageTicks) {
                    stage = -1;
                } else {
                    stage = Math.min(MAX_STAGE, (elapsed * (MAX_STAGE + 1)) / Math.max(1, stageTicks));
                    done = false;
                }
                if (stage != shown[index]) {
                    BlockPos pos = frame.ordered().get(index);
                    world.destroyProgress(ids[index], pos.x(), pos.y(), pos.z(), stage);
                    shown[index] = stage;
                }
            }
            age++;
            return done;
        }

        private void clear(WaveWorld world) {
            for (int index = 0; index < ids.length; index++) {
                if (shown[index] >= 0) {
                    BlockPos pos = frame.ordered().get(index);
                    world.destroyProgress(ids[index], pos.x(), pos.y(), pos.z(), -1);
                }
            }
        }
    }

    private static final class Shock {
        private final FxFrame.Shock frame;
        private int age;

        private Shock(FxFrame.Shock frame) {
            this.frame = frame;
        }

        private double radius() {
            return frame.radius() * Math.min(1.0D, age / (double) Math.max(1, frame.travelTicks()));
        }

        private boolean tick(WaveWorld world) {
            age++;
            double radius = radius();
            int points = (int) Math.max(6, Math.min(MAX_BOUNCES, (Math.PI * 2.0D * radius) / BOUNCE_SPACING));
            Vec3 center = frame.center();
            for (int point = 0; point < points; point++) {
                double angle = (Math.PI * 2.0D * point) / points;
                if (!inCone(frame, angle)) {
                    continue;
                }
                world.bounce(center.x() + (Math.cos(angle) * radius), center.y(), center.z() + (Math.sin(angle) * radius),
                        frame.strength() * (1.0D - (0.5D * radius / Math.max(0.001D, frame.radius()))));
            }
            return age >= Math.max(1, frame.travelTicks());
        }
    }

    /** Whether a ring point at {@code angle} radians from +X lies inside the shock's cone; a ring has none. */
    static boolean inCone(FxFrame.Shock frame, double angle) {
        Vec3 direction = frame.direction();
        double length = Math.hypot(direction.x(), direction.z());
        if (length < 1.0E-6D || frame.coneDegrees() >= 360.0D) {
            return true;
        }
        double facing = Math.atan2(direction.z(), direction.x());
        double offset = Math.abs(Math.IEEEremainder(angle - facing, Math.PI * 2.0D));
        return offset <= Math.toRadians(frame.coneDegrees()) / 2.0D;
    }

    private record SpriteKey(Flight flight, int sprite) {
    }

    private static final class Flight {
        private final FxFrame.FlyIn frame;
        private final boolean shrinks;
        private int age;

        private Flight(FxFrame.FlyIn frame) {
            this.frame = frame;
            this.shrinks = FlyInPath.shrinks(frame.end(), frame.toEntityId() != FxFrame.NO_ENTITY);
        }

        /** Whether {@code other} repeats this flight item for item: same count, path, arc, sound and pose. */
        private boolean twin(FxFrame.FlyIn other) {
            return age == 0 && frame.experience() == 0 && other.experience() == 0 && frame.item().equals(other.item())
                    && frame.count() == other.count() && frame.from().equals(other.from()) && frame.to().equals(other.to())
                    && frame.toEntityId() == other.toEntityId() && frame.travelTicks() == other.travelTicks()
                    && Double.compare(frame.arc(), other.arc()) == 0
                    && Objects.equals(frame.arriveSound(), other.arriveSound())
                    && frame.end() == other.end() && frame.orientation() == other.orientation();
        }

        private Vec3 target(WaveWorld world) {
            if (frame.toEntityId() == FxFrame.NO_ENTITY) {
                return frame.to();
            }
            Vec3 landing = world.landing(frame.toEntityId(), frame.end());
            if (landing != null) {
                return landing;
            }
            return frame.end() == FlyInSpec.FlightEnd.POINT ? frame.to() : frame.to().add(0.0D, FlyInPath.HAND_HEIGHT, 0.0D);
        }

        private boolean tick(WaveWorld world) {
            age++;
            Vec3 from = frame.from();
            Vec3 to = target(world);
            int travel = Math.max(1, frame.travelTicks());
            for (int sprite = 0; sprite < frame.count(); sprite++) {
                int elapsed = age - (sprite * FlyInPath.STAGGER_TICKS);
                if (elapsed <= 0 || elapsed > travel) {
                    continue;
                }
                if (frame.experience() > 0) {
                    Vec3 at = FlyInPath.at(from, to, frame.arc(), elapsed / (double) travel);
                    world.experienceSprite(at.x(), at.y(), at.z());
                } else {
                    world.item(new SpriteKey(this, sprite), ItemFlight.model(frame.item(), from, to, frame.arc(), elapsed,
                            travel, frame.orientation(), FlyInPath.SPIN_PER_TICK, shrinks));
                }
            }
            boolean done = age >= travel + ((frame.count() - 1) * FlyInPath.STAGGER_TICKS);
            if (done && frame.arriveSound() != null) {
                world.sound(frame.arriveSound(), to.x(), to.y(), to.z());
            }
            return done;
        }
    }
}
