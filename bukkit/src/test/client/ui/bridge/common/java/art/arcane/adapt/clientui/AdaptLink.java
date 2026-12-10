package art.arcane.adapt.clientui;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.lang.reflect.RecordComponent;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Raw Adapt frames for exploit proofs, sent the way a modified client would: extra Hello frames on adapt:ui, and a
 * MotionAct whose position is moved before it leaves (the local player is moved with it, so later movement packets
 * agree with the claim). Everything is reflective, so the bridge still builds and runs without the Adapt mod.
 */
final class AdaptLink {
    private static final String NET = "art.arcane.adapt.client.AdaptClient";
    private static final String HELLO = "art.arcane.adapt.client.protocol.ClientFrame$Hello";
    private static final String PROTOCOL = "art.arcane.adapt.client.protocol.ClientProtocol";
    private static final String MOTION = "art.arcane.adapt.client.motion.MotionClient";
    private static final String OUTBOX = "art.arcane.adapt.client.motion.MotionClient$Outbox";
    private static final String FIDELITY = "art.arcane.adapt.client.fx.FidelityClientNet";
    private static final String TO_SERVER = "art.arcane.adapt.client.protocol.fidelity.MotionFrame$ToServer";
    private static final String VEC3 = "art.arcane.adapt.platform.value.Vec3";
    private static final AtomicInteger CATALOGS = new AtomicInteger();
    private static final AtomicInteger ACTS = new AtomicInteger();
    private static Object watched;
    private static boolean tapped;
    private static double[] forge;
    private static JsonObject forged;

    private AdaptLink() {
    }

    static JsonObject handle(Minecraft client, JsonObject input) throws ReflectiveOperationException {
        String action = Json.string(input, "action", "state");
        switch (action) {
            case "state" -> {
                return state(client);
            }
            case "hello" -> {
                return hello(client, (int) Json.integer(input, "count", 1), (int) Json.integer(input, "maskOff", 0));
            }
            case "forge-motion" -> {
                tap();
                forge = new double[]{Json.number(input, "dx"), Json.number(input, "dy"), Json.number(input, "dz")};
                forged = null;
                return state(client);
            }
            case "disarm" -> {
                forge = null;
                return state(client);
            }
            case "buy-mastery" -> {
                return buyMastery(client, Json.string(input, "skill", ""), Json.string(input, "mastery", ""));
            }
            default -> throw new IllegalArgumentException("adapt action must be state, hello, forge-motion, disarm or buy-mastery");
        }
    }

    private static Object net() throws ReflectiveOperationException {
        Object adapt = Class.forName(NET).getMethod("instance").invoke(null);
        if (adapt == null) {
            throw new IllegalStateException("Adapt client is not running");
        }
        return adapt.getClass().getMethod("net").invoke(adapt);
    }

    private static Object clientState(Object net) throws ReflectiveOperationException {
        Object state = net.getClass().getMethod("state").invoke(net);
        if (watched != state) {
            watched = state;
            Consumer<Object> counter = (Object view) -> CATALOGS.incrementAndGet();
            state.getClass().getMethod("onCatalog", Consumer.class).invoke(state, counter);
        }
        return state;
    }

    private static JsonObject state(Minecraft client) throws ReflectiveOperationException {
        Object net = net();
        Object state = clientState(net);
        JsonObject result = new JsonObject();
        result.addProperty("negotiated", (Boolean) state.getClass().getMethod("negotiated").invoke(state));
        Object catalog = state.getClass().getMethod("catalog").invoke(state);
        result.addProperty("catalogIdentity", catalog == null ? 0 : System.identityHashCode(catalog));
        result.addProperty("catalogsReceived", CATALOGS.get());
        result.addProperty("helloMask", field(net, "helloMask").getInt(net));
        result.addProperty("motionActsSent", ACTS.get());
        result.add("kernels", kernels());
        result.add("skills", skills(state));
        if (forged != null) {
            result.add("forged", forged);
        }
        result.addProperty("forgeArmed", forge != null);
        LocalPlayer player = client.player;
        if (player != null) {
            result.addProperty("x", player.getX());
            result.addProperty("y", player.getY());
            result.addProperty("z", player.getZ());
        }
        return result;
    }

    /** The skill lines of the last PlayerView the server pushed: id to xp, level and knowledge. */
    private static JsonObject skills(Object state) throws ReflectiveOperationException {
        JsonObject result = new JsonObject();
        Object view = state.getClass().getMethod("player").invoke(state);
        if (view == null) {
            return result;
        }
        for (Object line : (Iterable<?>) view.getClass().getMethod("skills").invoke(view)) {
            JsonObject entry = new JsonObject();
            entry.addProperty("xp", (Double) line.getClass().getMethod("xp").invoke(line));
            entry.addProperty("level", (Integer) line.getClass().getMethod("level").invoke(line));
            entry.addProperty("knowledge", (Long) line.getClass().getMethod("knowledge").invoke(line));
            result.add((String) line.getClass().getMethod("skillId").invoke(line), entry);
        }
        return result;
    }

    /** Sends count Hello frames on the session's private writer: the current mask, or the mask without maskOff bits. */
    private static JsonObject hello(Minecraft client, int count, int maskOff) throws ReflectiveOperationException {
        Object net = net();
        clientState(net);
        int mask = field(net, "helloMask").getInt(net) & ~maskOff;
        int version = Class.forName(PROTOCOL).getField("VERSION").getInt(null);
        Object build = ((Supplier<?>) field(net, "build").get(net)).get();
        Class<?> hello = Class.forName(HELLO);
        Constructor<?> create = hello.getDeclaredConstructor(int.class, int.class, build.getClass());
        Method write = net.getClass().getDeclaredMethod("write", Class.forName("art.arcane.adapt.client.protocol.ClientFrame"));
        write.setAccessible(true);
        int sent = 0;
        for (int index = 0; index < count; index++) {
            if ((Boolean) write.invoke(net, create.newInstance(version, mask, build))) {
                sent++;
            }
        }
        JsonObject result = state(client);
        result.addProperty("hellosSent", sent);
        result.addProperty("sentMask", mask);
        return result;
    }

    /** A BuyMastery frame through the client's own actions, as the Masterwork screen's buy button sends it; an empty mastery buys the capstone. */
    private static JsonObject buyMastery(Minecraft client, String skill, String mastery) throws ReflectiveOperationException {
        Object net = net();
        Object actions = net.getClass().getMethod("actions").invoke(net);
        boolean sent = (Boolean) actions.getClass().getMethod("buyMastery", String.class, String.class).invoke(actions, skill, mastery);
        JsonObject result = state(client);
        result.addProperty("buySent", sent);
        return result;
    }

    private static Field field(Object owner, String name) throws NoSuchFieldException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static com.google.gson.JsonObject kernels() throws ReflectiveOperationException {
        JsonObject result = new JsonObject();
        Field runs = Class.forName(MOTION).getDeclaredField("RUNS");
        runs.setAccessible(true);
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) runs.get(null)).entrySet()) {
            Field stateField = entry.getValue().getClass().getDeclaredField("state");
            stateField.setAccessible(true);
            Object state = stateField.get(entry.getValue());
            JsonObject kernel = new JsonObject();
            for (String name : new String[]{"charges", "cooldownTicks", "phase"}) {
                kernel.addProperty(name, ((Number) state.getClass().getMethod(name).invoke(state)).intValue());
            }
            result.add(String.valueOf(entry.getKey()), kernel);
        }
        return result;
    }

    /** Puts a counting, optionally forging outbox in front of the fidelity channel (once per client). */
    private static void tap() throws ReflectiveOperationException {
        if (tapped) {
            return;
        }
        Class<?> outbox = Class.forName(OUTBOX);
        Method send = Class.forName(FIDELITY).getMethod("send", Class.forName(TO_SERVER));
        Object proxy = Proxy.newProxyInstance(outbox.getClassLoader(), new Class<?>[]{outbox}, (Object self, Method method, Object[] args) -> {
            if (!method.getName().equals("send")) {
                return method.getDeclaringClass() == Object.class ? objectMethod(self, method, args) : null;
            }
            Object frame = args[0];
            if (frame.getClass().getSimpleName().equals("MotionAct")) {
                ACTS.incrementAndGet();
                if (forge != null) {
                    frame = forged(frame, forge);
                    forge = null;
                }
            }
            send.invoke(null, frame);
            return null;
        });
        Class.forName(MOTION).getMethod("install", outbox).invoke(null, proxy);
        tapped = true;
    }

    private static Object objectMethod(Object self, Method method, Object[] args) {
        return switch (method.getName()) {
            case "hashCode" -> System.identityHashCode(self);
            case "equals" -> self == args[0];
            default -> "AdaptLinkOutbox";
        };
    }

    /** The same act with its position moved by offset; the local player moves there too. */
    private static Object forged(Object act, double[] offset) throws ReflectiveOperationException {
        RecordComponent[] components = act.getClass().getRecordComponents();
        Object[] values = new Object[components.length];
        Class<?>[] types = new Class<?>[components.length];
        Class<?> vec = Class.forName(VEC3);
        Object claimed = null;
        Object original = null;
        for (int index = 0; index < components.length; index++) {
            types[index] = components[index].getType();
            values[index] = components[index].getAccessor().invoke(act);
            if (components[index].getName().equals("position")) {
                original = values[index];
                double x = (Double) vec.getMethod("x").invoke(original) + offset[0];
                double y = (Double) vec.getMethod("y").invoke(original) + offset[1];
                double z = (Double) vec.getMethod("z").invoke(original) + offset[2];
                claimed = vec.getDeclaredConstructor(double.class, double.class, double.class).newInstance(x, y, z);
                values[index] = claimed;
                LocalPlayer player = Minecraft.getInstance().player;
                if (player != null) {
                    player.setPos(x, y, z);
                }
            }
        }
        forged = new JsonObject();
        forged.addProperty("ability", String.valueOf(act.getClass().getMethod("ability").invoke(act)));
        forged.addProperty("replayPosition", String.valueOf(original));
        forged.addProperty("claimedPosition", String.valueOf(claimed));
        return act.getClass().getDeclaredConstructor(types).newInstance(values);
    }
}
