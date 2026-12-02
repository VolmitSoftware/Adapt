package art.arcane.adapt.mod.registry;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.declare.DeclarationSet;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.client.link.DeclarationFingerprint;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/**
 * The declaration phase of a mod platform. Each loader's content registry calls {@link #declare()} at mod construction
 * on both sides, then registers what the set holds through its own registry events.
 */
public final class ModRegistries {
    private static DeclarationSet declared;
    private static volatile boolean registered;

    private ModRegistries() {
    }

    /** Collects Adapt's own declarations once and returns everything declared so far. */
    public static synchronized DeclarationSet declare() {
        if (declared == null) {
            DeclarationLog.declare(new BuiltinAddon());
            AdaptPorts.install(DeclarationFingerprint.class, ModRegistries::fingerprints);
            declared = DeclarationLog.snapshot();
        }
        return declared;
    }

    /** Adds an addon mod's declarations; valid until registries freeze. */
    public static synchronized DeclarationSet declare(AdaptAddon addon) {
        declare();
        DeclarationLog.declare(addon);
        declared = DeclarationLog.snapshot();
        return declared;
    }

    /** True once the loader has registered the declared content. */
    public static boolean registered() {
        return registered;
    }

    static void markRegistered() {
        registered = true;
    }

    private static synchronized Map<String, String> fingerprints() {
        return Map.of(Id.ADAPT, declared.fingerprint());
    }
}
