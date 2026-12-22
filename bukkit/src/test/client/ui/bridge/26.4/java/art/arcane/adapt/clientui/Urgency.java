package art.arcane.adapt.clientui;

import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.macosx.DynamicLinkLoader;
import org.lwjgl.system.macosx.ObjCRuntime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.IntBuffer;

/**
 * Holds the calling thread at the user-interactive quality of service while a take records, and keeps the hidden client
 * out of App Nap. At the default class a loaded host let a 0.2 ms park in the capture loop sleep 20 to 120 ms, each
 * oversleep past a tick cost the camera a tick, and the take fell below real time (pace 0.5 to 0.8 with three stages).
 */
final class Urgency {
    private static final Logger LOGGER = LoggerFactory.getLogger("AdaptUiBridge");
    private static final int USER_INTERACTIVE = 0x21;
    private static final int DEFAULT = 0x15;
    private static final int UNSPECIFIED = 0;
    private static final long RTLD_DEFAULT = -2L;
    // NSActivityUserInitiatedAllowingIdleSystemSleep | NSActivityLatencyCritical
    private static final long ACTIVITY_OPTIONS = 0x00EFFFFFL | 0xFF00000000L;
    private static final long SET_SELF = symbol("pthread_set_qos_class_self_np");
    private static final long GET = symbol("pthread_get_qos_class_np");
    private static final long SELF = symbol("pthread_self");
    private static boolean warned;

    private final int previous;
    private final int previousPriority;
    private final long activity;

    private Urgency(int previous, int previousPriority, long activity) {
        this.previous = previous;
        this.previousPriority = previousPriority;
        this.activity = activity;
    }

    /** Raises the calling thread; {@link #restore()} must run on the same thread. */
    static Urgency raise() {
        if (SET_SELF == 0L || GET == 0L || SELF == 0L) {
            return new Urgency(UNSPECIFIED, 0, 0L);
        }
        int previous = DEFAULT;
        int previousPriority = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer qos = stack.mallocInt(1);
            IntBuffer priority = stack.mallocInt(1);
            if (JNI.invokePPPI(JNI.invokeP(SELF), MemoryUtil.memAddress(qos), MemoryUtil.memAddress(priority), GET) == 0) {
                previous = qos.get(0) == UNSPECIFIED ? DEFAULT : qos.get(0);
                previousPriority = qos.get(0) == UNSPECIFIED ? 0 : priority.get(0);
            }
        }
        int result = JNI.invokeI(USER_INTERACTIVE, 0, SET_SELF);
        if (result != 0) {
            warn("pthread_set_qos_class_self_np returned " + result);
        }
        return new Urgency(previous, previousPriority, beginActivity());
    }

    /** Raises a capture worker thread for the rest of its life; it ends with the take. */
    static void raiseWorker() {
        if (SET_SELF != 0L) {
            int result = JNI.invokeI(USER_INTERACTIVE, 0, SET_SELF);
            if (result != 0) {
                warn("pthread_set_qos_class_self_np returned " + result);
            }
        }
    }

    void restore() {
        if (SET_SELF != 0L) {
            JNI.invokeI(previous, previousPriority, SET_SELF);
        }
        if (activity != 0L) {
            try {
                long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
                long info = JNI.invokePPP(ObjCRuntime.objc_getClass("NSProcessInfo"), ObjCRuntime.sel_getUid("processInfo"), send);
                JNI.invokePPPV(info, ObjCRuntime.sel_getUid("endActivity:"), activity, send);
                JNI.invokePPP(activity, ObjCRuntime.sel_getUid("release"), send);
            } catch (RuntimeException | LinkageError failure) {
                warn("Could not end the latency activity: " + failure);
            }
        }
    }

    private static long beginActivity() {
        try {
            long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
            long info = JNI.invokePPP(ObjCRuntime.objc_getClass("NSProcessInfo"), ObjCRuntime.sel_getUid("processInfo"), send);
            long reason;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                long allocated = JNI.invokePPP(ObjCRuntime.objc_getClass("NSString"), ObjCRuntime.sel_getUid("alloc"), send);
                reason = JNI.invokePPPP(allocated, ObjCRuntime.sel_getUid("initWithUTF8String:"),
                        MemoryUtil.memAddress(stack.UTF8("Adapt footage capture")), send);
            }
            long token = JNI.invokePPJPP(info, ObjCRuntime.sel_getUid("beginActivityWithOptions:reason:"), ACTIVITY_OPTIONS, reason, send);
            JNI.invokePPP(reason, ObjCRuntime.sel_getUid("release"), send);
            return token == 0L ? 0L : JNI.invokePPP(token, ObjCRuntime.sel_getUid("retain"), send);
        } catch (RuntimeException | LinkageError failure) {
            warn("Could not begin a latency activity: " + failure);
            return 0L;
        }
    }

    private static long symbol(String name) {
        if (Platform.get() != Platform.MACOSX) {
            return 0L;
        }
        try {
            return DynamicLinkLoader.dlsym(RTLD_DEFAULT, name);
        } catch (RuntimeException | LinkageError failure) {
            warn("Could not find " + name + ": " + failure);
            return 0L;
        }
    }

    private static void warn(String message) {
        if (!warned) {
            warned = true;
            LOGGER.warn("{}; the capture keeps the default scheduling", message);
        }
    }
}
