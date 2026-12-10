package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/** A thrown item or block in flight on a mod server. */
final class ModThrown implements Thrown, ProjectileRuntime.Ticking {
    private static final double MIN_REDIRECT_SPEED = 0.6D;

    private final FlightBody body;
    private final ThrownFlight flight;
    private final ThrownSpec spec;
    private final EntityRef thrower;
    private final boolean block;
    private @Nullable EntityRef rider;
    private boolean removed;

    ModThrown(FlightBody body, ThrownFlight flight, ThrownSpec spec, EntityRef thrower, boolean block) {
        this.body = body;
        this.flight = flight;
        this.spec = spec;
        this.thrower = thrower;
        this.block = block;
    }

    @Override
    public EntityRef entity() {
        return body.entity();
    }

    @Override
    public boolean active() {
        return flight.phase() != ThrownFlight.Phase.DONE && body.entity().isValid();
    }

    @Override
    public void recall() {
        flight.recall(home());
    }

    @Override
    public void remove() {
        removed = true;
        flight.stop();
        setDown();
        body.discard();
    }

    @Override
    public boolean carry(PlayerRef player) {
        return carryBody(player);
    }

    /** Carries any entity on the flight and sets it down where the flight ends. */
    boolean carryBody(EntityRef passenger) {
        if (passenger == null || rider != null || !active() || flight.phase() != ThrownFlight.Phase.FLYING
                || !passenger.world().equals(body.entity().world())) {
            return false;
        }
        if (passenger.vehicle() != null) {
            passenger.vehicle().eject();
        }
        if (!body.entity().addPassenger(passenger)) {
            return false;
        }
        flight.ignore(passenger.entityId());
        rider = passenger;
        return true;
    }

    @Override
    public boolean redirect(EntityRef target) {
        if (target == null || !target.isValid() || !target.world().equals(body.entity().world())) {
            return false;
        }
        Vec3 toward = ProjectileRuntime.middle(target).subtract(flight.position());
        double distance = toward.length();
        if (distance < 1.0E-4D) {
            return false;
        }
        double speed = Math.max(MIN_REDIRECT_SPEED, flight.velocity().length());
        return flight.redirect(toward.multiply(speed / distance));
    }

    /** Turns the flight home to the thrower now, whatever its spec, to be handed over when it arrives. */
    boolean returnHome() {
        return flight.recall(home(), 1.0D);
    }

    @Override
    public boolean redirect(Vec3 velocity) {
        return flight.redirect(velocity);
    }

    @Override
    public boolean tick() {
        if (!body.entity().isValid()) {
            flight.stop();
            setDown();
            return false;
        }
        List<ThrownFlight.Event> events = flight.step(body.collider(), home());
        body.place(flight.position(), flight.velocity(), flight.angle());
        for (ThrownFlight.Event event : events) {
            if (removed) {
                return false;
            }
            handle(event);
        }
        boolean flying = flight.phase() != ThrownFlight.Phase.DONE;
        if (!flying || flight.phase() == ThrownFlight.Phase.STUCK) {
            setDown();
        }
        return flying;
    }

    /** Takes the carried entity off and stands it where the flight ended. */
    private void setDown() {
        EntityRef carried = rider;
        if (carried == null) {
            return;
        }
        rider = null;
        if (carried.vehicle() != null) {
            carried.vehicle().eject();
        }
        if (carried.isValid() && carried.world().equals(body.entity().world())) {
            Vec3 at = flight.position();
            Loc now = carried.location();
            carried.teleport(new Loc(now.world(), at.x(), at.y() + 0.1D, at.z(), now.yaw(), now.pitch()),
                TeleportCause.PLUGIN);
        }
    }

    private void handle(ThrownFlight.Event event) {
        Contact contact = event.contact();
        WorldRef world = body.entity().world();
        switch (event.type()) {
            case HIT_ENTITY -> {
                EntityRef struck = contact == null ? null : body.entity(contact.entityId());
                if (struck == null || !ProjectileRuntime.mayHurt(thrower, struck)) {
                    return;
                }
                if (spec.damage() > 0.0D && struck instanceof LivingRef living) {
                    living.damage(spec.damage(), thrower);
                }
                hit(new ThrownHit(this, struck, null, Loc.of(world, contact.point()), flight.velocity()));
            }
            case HIT_BLOCK -> {
                if (contact != null && contact.block() != null) {
                    BlockRef struck = world.blockAt(contact.block());
                    hit(new ThrownHit(this, null, struck, Loc.of(world, contact.point()), flight.velocity()));
                }
            }
            case LANDED -> {
                if (block && !spec.placeOnLand() && spec.keeps() == null) {
                    body.discard();
                } else {
                    body.land(flight.position(), spec.placeOnLand());
                }
            }
            case RETURNED -> {
                Consumer<Thrown> onReturn = spec.onReturn();
                if (onReturn != null) {
                    onReturn.accept(this);
                }
                body.discard();
            }
            case EXPIRED -> {
                if (spec.keeps() != null) {
                    body.land(flight.position(), false);
                } else {
                    body.discard();
                }
            }
            default -> {
            }
        }
    }

    private void hit(ThrownHit hit) {
        Consumer<ThrownHit> onHit = spec.onHit();
        if (onHit != null) {
            onHit.accept(hit);
        }
    }

    /** Ends the flight as the server stops; the item it keeps drops where it is. */
    @Override
    public void discard() {
        flight.stop();
        setDown();
        if (spec.keeps() != null && body.entity().isValid()) {
            body.land(flight.position(), false);
        } else {
            body.discard();
        }
    }

    private @Nullable Vec3 home() {
        if (!thrower.isValid() || thrower.isDead() || !thrower.world().equals(body.entity().world())) {
            return null;
        }
        return ProjectileRuntime.middle(thrower);
    }
}
