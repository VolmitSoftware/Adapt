package art.arcane.adapt.mod.fidelity.hold;

import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.HostPlatform;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.registry.ModRegistries;
import art.arcane.adapt.mod.registry.entity.AdaptHoldAnchor;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Holds: mounts the target on a hold anchor at the holder's hand and marks it held. */
public final class ModHoldPort implements HoldPort {
    private final HoldRuntime runtime = HoldRuntime.INSTANCE;

    public ModHoldPort() {
        AdaptHoldAnchor.install();
        runtime.start(HoldSettings.load());
        FidelityChannels.receive(MotionFrame.HoldAct.class, runtime::onAct);
    }

    @Override
    public boolean available() {
        return HoldBodies.ready() && ModRegistries.registered();
    }

    @Override
    public Optional<Hold> begin(EntityRef holderEntity, EntityRef target, HoldSpec spec) {
        if (!(holderEntity instanceof LivingRef holder) || !holder.isValid() || holder.isDead()) {
            return Optional.empty();
        }
        if (!available() || target == null || holder.uuid().equals(target.uuid())) {
            return Optional.empty();
        }
        LivingRef living = holdable(target);
        if (living == null || runtime.busy(holder) || runtime.busy(target) || !HoldRuntime.mayHurt(holder, target)) {
            return Optional.empty();
        }
        double mass = HoldMath.mass(target.width(), target.height(), living.maxHealth());
        double maxMass = Math.min(spec.maxMass(), runtime.settings().massCap());
        if (!HoldMath.holdable(mass, maxMass)) {
            return Optional.empty();
        }
        if (target.vehicle() != null) {
            target.vehicle().eject();
        }
        return runtime.begin(holder, living, spec, mass, maxMass);
    }

    @Override
    public Optional<Hold> beginFixed(EntityRef target, Loc at, HoldSpec spec) {
        if (!available() || target == null || at == null || at.world() == null || !at.world().equals(target.world())) {
            return Optional.empty();
        }
        LivingRef living = holdable(target);
        if (living == null || runtime.busy(target)) {
            return Optional.empty();
        }
        double mass = HoldMath.mass(target.width(), target.height(), living.maxHealth());
        double maxMass = Math.min(spec.maxMass(), runtime.settings().massCap());
        if (!HoldMath.holdable(mass, maxMass)) {
            return Optional.empty();
        }
        if (target.vehicle() != null) {
            target.vehicle().eject();
        }
        return runtime.beginFixed(living, at, spec, mass, maxMass);
    }

    private LivingRef holdable(EntityRef target) {
        if (!(target instanceof LivingRef living) || !target.isValid() || target.isDead()
                || target.has(EntityTrait.BOSS) || !target.passengers().isEmpty()) {
            return null;
        }
        if (target instanceof PlayerRef player
                && (!runtime.settings().playersHoldable() || !player.gameMode().isSurvivalLike())) {
            return null;
        }
        return living;
    }

    @Override
    public Optional<Hold> beginBlock(PlayerRef holder, BlockRef block, HoldSpec spec) {
        if (!available() || holder == null || block == null || runtime.busy(holder)) {
            return Optional.empty();
        }
        if (block.isAir() || block.isLiquid() || block.blockEntityData() != null) {
            return Optional.empty();
        }
        HostPlatform platform = ModPlatform.platform();
        if (platform == null || !platform.protection().allows(holder, ProtectionCheck.BLOCK_BREAK, block.location(), null)) {
            return Optional.empty();
        }
        double mass = HoldMath.blockMass(block.hardness());
        double maxMass = Math.min(spec.maxMass(), runtime.settings().massCap());
        if (!HoldMath.holdable(mass, maxMass)) {
            return Optional.empty();
        }
        return runtime.beginBlock(holder, block, spec, mass, maxMass);
    }

    @Override
    public Optional<Hold> of(EntityRef holder) {
        return holder == null ? Optional.empty() : runtime.of(holder);
    }

    @Override
    public Optional<Hold> holding(EntityRef target) {
        return target == null ? Optional.empty() : runtime.holding(target);
    }

    @Override
    public Subscription onPass(BiConsumer<Hold, EntityRef> listener) {
        return listener == null ? Subscription.NONE : runtime.onPass(listener);
    }

    /** Whether {@code attacker} holds {@code target}: a holder cannot hurt what it holds. */
    public static boolean shields(UUID target, UUID attacker) {
        return HoldRuntime.shields(target, attacker);
    }

    /** Whether a hold switched off {@code target}'s AI, which then must not be saved with it. */
    public static boolean stillsAi(UUID target) {
        return HoldRuntime.stillsAi(target);
    }
}
