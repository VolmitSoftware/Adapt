package art.arcane.adapt.clientui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.random.RandomGenerator;

public final class UiBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("AdaptUiBridge");
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final ArrayBlockingQueue<Request> REQUESTS = new ArrayBlockingQueue<>(64);
    private static final Deque<Step> STEPS = new ArrayDeque<>();
    private static HttpServer server;
    private static String token;
    private static long ticks;
    private static double partial;
    // `state` is read-only and answered on the next frame: on a loaded host a reply that waits for the tick cost a tick
    // per read, and a beat makes several (site proof run, 2026-12-17).
    private static final Set<String> FRAME_OPS = Set.of("look", "track", "film", "drift", "interest", "state", "project");
    private static boolean muted;
    private static double cursorX;
    private static double cursorY;
    private static boolean screenWasOpen;
    private static final CursorMotion POINTER = new CursorMotion();

    private UiBridge() {
    }

    public static void tick(Minecraft client) {
        if (server == null && token == null) {
            start();
        }
        ticks++;
        partial = 0.0D;
        Footage.tick();
        Gameplay.tick(client);
        TakeEvidence.sample(client);
        MarkProbe.tick(ticks);
        if (!muted) {
            mute(client);
        }
        Step step = STEPS.peekFirst();
        if (step != null) {
            runStep(client, step);
        }
        for (int processed = 0; processed < 16; processed++) {
            Request request = REQUESTS.poll();
            if (request == null) {
                break;
            }
            run(client, request);
        }
    }

    /**
     * Called before every rendered frame: runs the view requests at the head of the queue now instead of at the next
     * tick, so a turn or a camera move starts within a frame of its command. Every other request keeps its tick.
     */
    static void frame(Minecraft client, float framePartial) {
        partial = framePartial;
        for (int processed = 0; processed < 16; processed++) {
            Request request = REQUESTS.peek();
            if (request == null || !FRAME_OPS.contains(Json.string(request.input(), "op", "state"))) {
                break;
            }
            REQUESTS.poll();
            run(client, request);
        }
    }

    private static void run(Minecraft client, Request request) {
        if (request.result().isDone()) {
            return;
        }
        try {
            execute(client, request);
        } catch (RuntimeException failure) {
            LOGGER.error("Adapt UI bridge command failed", failure);
            request.result().completeExceptionally(failure);
        }
    }

    static long ticks() {
        return ticks;
    }

    /** The bridge time of the frame being drawn: the tick plus the partial of the last frame since it. */
    static double now() {
        return ticks + partial;
    }

    public static double cursorX() {
        return cursorX;
    }

    public static double cursorY() {
        return cursorY;
    }

    public static void close() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private static void start() {
        token = System.getProperty("adapt.ui.token", "");
        String mailbox = System.getProperty("adapt.ui.mailbox");
        if (mailbox != null) {
            Path directory = Path.of(mailbox);
            Thread reader = new Thread(() -> processFiles(directory), "Adapt UI file commands");
            reader.setDaemon(true);
            reader.start();
            return;
        }
        int port = Integer.getInteger("adapt.ui.port", 0);
        if (token.length() < 16 || port <= 0) {
            LOGGER.warn("Adapt UI bridge disabled: adapt.ui.port or adapt.ui.token missing");
            return;
        }
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port), 8);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot bind Adapt UI bridge on port " + port, failure);
        }
        server.createContext("/state", exchange -> handle(exchange, false));
        server.createContext("/command", exchange -> handle(exchange, true));
        server.setExecutor(Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "Adapt UI bridge");
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
        LOGGER.info("Adapt UI bridge listening on 127.0.0.1:{}", port);
    }

    /** One writer per private client directory. A rename publishes each complete command and reply. */
    private static void processFiles(Path directory) {
        Path input = directory.resolve("command.json");
        Path output = directory.resolve("result.json");
        Path temp = directory.resolve("result.tmp");
        try {
            while (!Thread.currentThread().isInterrupted()) {
                if (!Files.exists(input) || Files.exists(output)) {
                    Thread.sleep(2);
                    continue;
                }
                String data = Files.readString(input);
                Files.delete(input);
                JsonObject response;
                try {
                    response = dispatch(JsonParser.parseString(data).getAsJsonObject());
                } catch (RuntimeException | ExecutionException | TimeoutException failure) {
                    response = error(failure.toString());
                }
                Files.writeString(temp, GSON.toJson(response));
                Files.move(temp, output, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException failure) {
            LOGGER.error("Cannot read or publish UI file commands", failure);
        }
    }

    private static void mute(Minecraft client) {
        for (SoundSource source : SoundSource.values()) {
            if (client.options.getSoundSourceOptionInstance(source).get() != 0.0D) {
                client.options.getSoundSourceOptionInstance(source).set(0.0D);
            }
        }
        muted = true;
    }

    private static void handle(HttpExchange exchange, boolean command) throws IOException {
        int status = 200;
        JsonObject response;
        try {
            String supplied = exchange.getRequestHeaders().getFirst("X-Adapt-UI-Token");
            if (supplied == null || !MessageDigest.isEqual(supplied.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
                status = 403;
                response = error("Invalid token");
            } else if (command != "POST".equals(exchange.getRequestMethod())) {
                status = 405;
                response = error("Use GET /state or POST /command");
            } else {
                JsonObject input = command
                        ? JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject()
                        : new JsonObject();
                if (!command) {
                    input.addProperty("op", "state");
                }
                response = dispatch(input);
            }
        } catch (TimeoutException failure) {
            status = 504;
            response = error("Timed out waiting for the client thread");
        } catch (RuntimeException | ExecutionException | InterruptedException failure) {
            status = 500;
            Throwable cause = failure instanceof ExecutionException && failure.getCause() != null ? failure.getCause() : failure;
            response = error(cause.getClass().getSimpleName() + ": " + cause.getMessage());
        }
        byte[] body = GSON.toJson(response).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream stream = exchange.getResponseBody()) {
            stream.write(body);
        }
    }

    private static JsonObject dispatch(JsonObject input) throws ExecutionException, InterruptedException, TimeoutException {
        String op = Json.string(input, "op", "state");
        if (op.equals("wait-screen")) {
            return waitScreen(input);
        }
        long timeout = Json.integer(input, "timeoutMs", 20_000);
        return submit(input).get(timeout, TimeUnit.MILLISECONDS);
    }

    private static CompletableFuture<JsonObject> submit(JsonObject input) {
        Request request = new Request(input, new CompletableFuture<>());
        if (!REQUESTS.offer(request)) {
            throw new IllegalStateException("Request queue full");
        }
        return request.result();
    }

    private static JsonObject waitScreen(JsonObject input) throws ExecutionException, InterruptedException, TimeoutException {
        String expectedClass = Json.string(input, "class", null);
        String expectedTitle = Json.string(input, "title", null);
        boolean none = input.has("none") && input.get("none").getAsBoolean();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Json.integer(input, "timeoutMs", 20_000));
        JsonObject state = new JsonObject();
        while (System.nanoTime() < deadline) {
            JsonObject probe = new JsonObject();
            probe.addProperty("op", "state");
            state = submit(probe).get(5, TimeUnit.SECONDS);
            JsonElement screen = state.get("screen");
            if (ScreenInfo.matches(screen, expectedClass, expectedTitle, none)) {
                return state;
            }
            Thread.sleep(50L);
        }
        JsonObject failure = error("Screen did not match within the timeout");
        failure.add("state", state);
        return failure;
    }

    private static void execute(Minecraft client, Request request) {
        JsonObject input = request.input();
        String op = Json.string(input, "op", "state");
        switch (op) {
            case "state" -> request.result().complete(state(client));
            case "take-start" -> {
                TakeEvidence.start();
                request.result().complete(ok());
            }
            case "take-stop" -> request.result().complete(TakeEvidence.stop(client));
            case "chat-visibility" -> {
                TakeEvidence.visibility(client, input.get("value").getAsString());
                request.result().complete(ok());
            }
            case "command" -> {
                LocalPlayer player = requirePlayer(client);
                String command = Json.string(input, "command", "");
                player.connection.sendCommand(command.startsWith("/") ? command.substring(1) : command);
                request.result().complete(ok());
            }
            case "chat" -> {
                requirePlayer(client).connection.sendChat(Json.string(input, "text", ""));
                request.result().complete(ok());
            }
            case "mouse-move" -> {
                double x = Json.number(input, "x");
                double y = Json.number(input, "y");
                long moveTicks = Json.integer(input, "ticks", -1);
                JsonObject reply = ok();
                if (moveTicks == 0) {
                    moveCursor(client, x, y);
                    POINTER.place(x, y);
                    reply.addProperty("moveTicks", 0);
                } else {
                    POINTER.observe(cursorX, cursorY);
                    double land = input.has("land") ? Json.number(input, "land") : CursorMotion.LAND;
                    reply.addProperty("moveTicks", POINTER.move(ticks, x, y, (int) Math.max(0L, moveTicks), land, pointerRandom()));
                }
                request.result().complete(reply);
            }
            case "mouse-down", "mouse-up" -> {
                int button = button(input);
                int mask = Modifiers.mask(input);
                boolean down = op.equals("mouse-down");
                Step press = new Step(request.result());
                if (input.has("x")) {
                    press.until(new Glide(Json.number(input, "x"), Json.number(input, "y"), 1.0D));
                }
                press.add(() -> Platform.button(client, button, down, mask));
                STEPS.addLast(press);
            }
            case "click" -> {
                double x = Json.number(input, "x");
                double y = Json.number(input, "y");
                int button = button(input);
                int mask = Modifiers.mask(input);
                long count = Json.integer(input, "count", 1);
                boolean human = !input.has("human") || input.get("human").getAsBoolean();
                Step click = new Step(request.result());
                if (mask != 0) {
                    click.add(() -> Modifiers.hold(client, input, true));
                }
                Glide glide = new Glide(x, y, CursorMotion.LAND);
                click.until(() -> glide.getAsBoolean() && POINTER.dwelled(ticks));
                for (long index = 0; index < count; index++) {
                    click.add(() -> {
                        Gameplay.view().clicked(ticks);
                        Platform.button(client, button, true, mask);
                    });
                    for (long held = human ? Gameplay.view().clickHold() : 1; held > 1; held--) {
                        click.add(() -> {
                        });
                    }
                    click.add(() -> Platform.button(client, button, false, mask));
                }
                if (mask != 0) {
                    click.add(() -> Modifiers.hold(client, input, false));
                }
                STEPS.addLast(click);
            }
            case "drag" -> {
                JsonArray from = input.getAsJsonArray("from");
                JsonArray to = input.getAsJsonArray("to");
                int button = button(input);
                int mask = Modifiers.mask(input);
                long steps = Math.max(1, Json.integer(input, "steps", 8));
                double startX = from.get(0).getAsDouble();
                double startY = from.get(1).getAsDouble();
                double endX = to.get(0).getAsDouble();
                double endY = to.get(1).getAsDouble();
                Step drag = new Step(request.result());
                drag.add(() -> Modifiers.hold(client, input, true));
                drag.until(new Glide(startX, startY, 0.0D));
                drag.until(() -> POINTER.dwelled(ticks));
                drag.add(() -> Platform.button(client, button, true, mask));
                drag.add(() -> POINTER.move(ticks, endX, endY, (int) steps, 0.0D, pointerRandom()));
                drag.until(() -> !POINTER.moving());
                drag.add(() -> Platform.button(client, button, false, mask));
                drag.add(() -> Modifiers.hold(client, input, false));
                STEPS.addLast(drag);
            }
            case "scroll" -> {
                Platform.scroll(client, 0.0D, Json.number(input, "amount"));
                request.result().complete(ok());
            }
            case "key" -> {
                int key = Keys.code(Json.string(input, "name", ""));
                int mask = Modifiers.mask(input);
                String action = Json.string(input, "action", "tap");
                Step press = new Step(request.result());
                if (mask != 0) {
                    press.add(() -> Modifiers.hold(client, input, true));
                }
                if (!action.equals("release")) {
                    press.add(() -> {
                        Keys.hold(key, true);
                        Platform.key(client, key, true, mask);
                    });
                }
                if (!action.equals("press")) {
                    press.add(() -> {
                        Keys.hold(key, false);
                        Platform.key(client, key, false, mask);
                    });
                }
                if (mask != 0) {
                    press.add(() -> Modifiers.hold(client, input, false));
                }
                STEPS.addLast(press);
            }
            case "keys" -> {
                requirePlayer(client);
                JsonObject keys = input.getAsJsonObject("keys");
                keys.keySet().forEach(Gameplay.Action::of);
                Gameplay.keys(client, keys, Json.integer(input, "ticks", 0), !input.has("human") || input.get("human").getAsBoolean());
                if (input.has("stopNear")) {
                    Gameplay.walkTo(input.getAsJsonObject("stopNear"));
                }
                request.result().complete(ok());
            }
            case "hold" -> {
                boolean down = !input.has("down") || input.get("down").getAsBoolean();
                Gameplay.hold(client, Json.string(input, "action", ""), down, Json.integer(input, "ticks", 0));
                request.result().complete(state(client));
            }
            case "press-action" -> {
                requirePlayer(client);
                Gameplay.click(client, Json.string(input, "action", ""), !input.has("human") || input.get("human").getAsBoolean());
                request.result().complete(ok());
            }
            case "jump-sequence" -> {
                requirePlayer(client);
                JsonArray offsets = input.getAsJsonArray("presses");
                long[] presses = new long[offsets.size()];
                for (int index = 0; index < presses.length; index++) {
                    presses[index] = offsets.get(index).getAsLong();
                }
                Gameplay.jumpSequence(client, Json.string(input, "action", "jump"), presses, Json.integer(input, "tap", 2));
                request.result().complete(ok());
            }
            case "trace-entities" -> {
                requirePlayer(client);
                Gameplay.traceEntities(Json.integer(input, "ticks", 60), Json.number(input, "radius"));
                request.result().complete(ok());
            }
            case "clear-events" -> {
                Recorder.clear();
                MarkProbe.reset();
                request.result().complete(ok());
            }
            case "release" -> {
                Gameplay.releaseAll(client);
                request.result().complete(state(client));
            }
            case "look" -> {
                requirePlayer(client);
                int turnTicks = Gameplay.look(client, Json.number(input, "yaw"), Json.number(input, "pitch"),
                        (int) Json.integer(input, "ticks", 0), ViewMotion.Style.of(Json.string(input, "style", "saccade")),
                        input.has("aimError") ? Json.number(input, "aimError") : 0.0D,
                        input.has("size") ? Json.number(input, "size") : 0.0D,
                        input.has("maxSpeed") ? Json.number(input, "maxSpeed") / FrameSchedule.TICKS_PER_SECOND : 0.0D);
                JsonObject reply = state(client);
                reply.addProperty("turnTicks", turnTicks);
                request.result().complete(reply);
            }
            case "human-seed" -> {
                Gameplay.view().reseed(input.get("seed").getAsLong(),
                        input.has("sensitivity") ? Json.number(input, "sensitivity") : ViewMotion.DEFAULT_SENSITIVITY);
                request.result().complete(ok());
            }
            case "track" -> {
                requirePlayer(client);
                Gameplay.track(input);
                request.result().complete(state(client));
            }
            case "film" -> {
                requirePlayer(client);
                Gameplay.film(input);
                request.result().complete(ok());
            }
            case "drift" -> {
                Gameplay.drift(input);
                request.result().complete(ok());
            }
            case "interest" -> {
                Gameplay.interest(input);
                request.result().complete(ok());
            }
            case "pose-trail" -> {
                String action = Json.string(input, "action", "");
                JsonObject reply = ok();
                switch (action) {
                    case "start" -> {
                        Gameplay.poseTrail(true, input.getAsJsonObject("framing"));
                        reply.addProperty("framing", input.has("framing"));
                    }
                    case "stop" -> {
                        reply.add("trail", Gameplay.poseTrailRows());
                        reply.add("frames", Gameplay.frameTrailRows());
                        Gameplay.addFraming(reply);
                        Gameplay.poseTrail(false, null);
                    }
                    default -> throw new IllegalArgumentException("pose-trail action must be start or stop");
                }
                request.result().complete(reply);
            }
            case "project" -> {
                JsonObject reply = ok();
                reply.add("screen", Gameplay.project(client, input.getAsJsonArray("points")));
                request.result().complete(reply);
            }
            case "type" -> {
                Platform.type(client, Json.string(input, "text", ""));
                request.result().complete(ok());
            }
            case "connect" -> {
                Connect.to(client, Json.string(input, "address", ""));
                request.result().complete(ok());
            }
            case "close-screen" -> {
                Platform.setScreen(client, null);
                request.result().complete(ok());
            }
            case "gamma" -> {
                double gamma = Json.number(input, "value");
                if (!(gamma >= 0.0 && gamma <= 1.0)) {
                    throw new IllegalArgumentException("gamma must be 0.0 to 1.0, got " + gamma);
                }
                client.options.gamma().set(gamma);
                request.result().complete(state(client));
            }
            case "gui-scale" -> {
                Platform.setGuiScale(client, (int) Json.integer(input, "scale", 0));
                request.result().complete(state(client));
            }
            case "resize" -> {
                int width = (int) Math.max(320, Math.min(7680, Json.integer(input, "width", 1280)));
                int height = (int) Math.max(240, Math.min(4320, Json.integer(input, "height", 720)));
                Platform.resize(client, width, height);
                Step settle = new Step(request.result());
                settle.add(() -> {
                });
                settle.add(() -> {
                });
                STEPS.addLast(settle);
            }
            case "record-start" -> request.result().complete(Footage.start(client, input));
            case "record-stop" -> Footage.stop(request.result());
            case "record-until" -> request.result().complete(Footage.until(Json.integer(input, "tick", 0)));
            case "screenshot" -> {
                Path path = Path.of(Json.string(input, "path", ""));
                if (!path.isAbsolute()) {
                    throw new IllegalArgumentException("screenshot needs an absolute path");
                }
                try {
                    Files.createDirectories(path.getParent());
                } catch (IOException failure) {
                    throw new IllegalStateException("Cannot create " + path.getParent(), failure);
                }
                Platform.screenshot(client, path, request.result());
            }
            case "adapt" -> {
                try {
                    request.result().complete(AdaptLink.handle(client, input));
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Adapt link: " + failure, failure);
                }
            }
            case "quit" -> {
                Gameplay.releaseAll(client);
                request.result().complete(ok());
                client.stop();
            }
            default -> throw new IllegalArgumentException("Unknown op " + op);
        }
    }

    private static void runStep(Minecraft client, Step step) {
        try {
            BooleanSupplier action = step.actions().peekFirst();
            if (action != null && action.getAsBoolean()) {
                step.actions().pollFirst();
            }
            if (step.actions().isEmpty()) {
                STEPS.pollFirst();
                step.result().complete(state(client));
            }
        } catch (RuntimeException failure) {
            STEPS.pollFirst();
            Keys.clear();
            step.result().completeExceptionally(failure);
        }
    }

    /**
     * Applies the pointer at the start of a tick. A screen that opens puts the pointer at its centre, where a player's
     * hand starts after the game releases the mouse.
     */
    static void cursorTick(Minecraft client) {
        boolean open = Platform.screen(client) != null;
        if (open && !screenWasOpen) {
            double x = client.getWindow().getGuiScaledWidth() / 2.0D;
            double y = client.getWindow().getGuiScaledHeight() / 2.0D;
            moveCursor(client, x, y);
            POINTER.place(x, y);
        }
        screenWasOpen = open;
        pointerAt(client, ticks);
    }

    /** Applies the pointer for a rendered frame {@code partial} of a tick after the last one. */
    static void cursorFrame(Minecraft client, float partial) {
        pointerAt(client, ticks + (double) partial);
    }

    private static void pointerAt(Minecraft client, double now) {
        boolean open = Platform.screen(client) != null;
        if (!open && !POINTER.moving()) {
            return;
        }
        double factor = (double) client.getWindow().getScreenWidth() / Math.max(1, client.getWindow().getGuiScaledWidth());
        POINTER.quantum(1.0D / Math.max(1.0e-6D, factor));
        POINTER.observe(cursorX, cursorY);
        double[] point = POINTER.evaluate(now, open, pointerRandom());
        if (point[0] != cursorX || point[1] != cursorY) {
            moveCursor(client, point[0], point[1]);
        }
    }

    static boolean cursorMoving() {
        return POINTER.moving();
    }

    private static RandomGenerator pointerRandom() {
        return Gameplay.view().pointerRandom();
    }

    private static void moveCursor(Minecraft client, double scaledX, double scaledY) {
        cursorX = scaledX;
        cursorY = scaledY;
        double factor = (double) client.getWindow().getScreenWidth() / Math.max(1, client.getWindow().getGuiScaledWidth());
        double factorY = (double) client.getWindow().getScreenHeight() / Math.max(1, client.getWindow().getGuiScaledHeight());
        Platform.moveMouse(client, scaledX * factor, scaledY * factorY);
    }

    private static int button(JsonObject input) {
        return switch (Json.string(input, "button", "left")) {
            case "left" -> Platform.BUTTON_LEFT;
            case "right" -> Platform.BUTTON_RIGHT;
            case "middle" -> Platform.BUTTON_MIDDLE;
            default -> throw new IllegalArgumentException("button must be left, right or middle");
        };
    }

    private static LocalPlayer requirePlayer(Minecraft client) {
        if (client.player == null || client.getConnection() == null) {
            throw new IllegalStateException("Not connected to a server");
        }
        return client.player;
    }

    private static JsonObject state(Minecraft client) {
        JsonObject result = new JsonObject();
        result.addProperty("ticks", ticks);
        result.addProperty("minecraft", BuildInfo.MINECRAFT);
        result.addProperty("loader", BuildInfo.LOADER);
        result.addProperty("pendingSteps", STEPS.size());
        result.addProperty("cursorMoving", POINTER.moving());
        Gameplay.describeView(client, result);
        result.add("capture", Footage.describe());
        Screen screen = Platform.screen(client);
        result.add("screen", ScreenInfo.describe(screen));
        Overlay overlay = Overlays.current(client);
        result.addProperty("overlay", overlay == null ? null : overlay.getClass().getName());
        JsonArray packs = new JsonArray();
        for (String pack : client.getResourcePackRepository().getSelectedIds()) {
            packs.add(pack);
        }
        result.add("resourcePacks", packs);
        result.add("uiTree", UiTree.snapshot());
        JsonObject window = Platform.windowState(client);
        window.addProperty("width", client.getWindow().getWidth());
        window.addProperty("height", client.getWindow().getHeight());
        window.addProperty("screenWidth", client.getWindow().getScreenWidth());
        window.addProperty("screenHeight", client.getWindow().getScreenHeight());
        window.addProperty("guiScale", client.getWindow().getGuiScale());
        window.addProperty("guiScaleOption", client.options.guiScale().get());
        window.addProperty("scaledWidth", client.getWindow().getGuiScaledWidth());
        window.addProperty("scaledHeight", client.getWindow().getGuiScaledHeight());
        window.addProperty("cursorX", cursorX);
        window.addProperty("cursorY", cursorY);
        result.add("window", window);
        JsonObject audio = new JsonObject();
        double loudest = 0.0D;
        for (SoundSource source : SoundSource.values()) {
            loudest = Math.max(loudest, client.options.getSoundSourceOptionInstance(source).get());
        }
        audio.addProperty("loudestCategory", loudest);
        result.add("audio", audio);
        LocalPlayer player = client.player;
        JsonObject playerState = new JsonObject();
        playerState.addProperty("connected", player != null && client.getConnection() != null);
        if (player != null) {
            playerState.addProperty("name", player.getName().getString());
            playerState.addProperty("uuid", player.getUUID().toString());
            playerState.addProperty("x", player.getX());
            playerState.addProperty("y", player.getY());
            playerState.addProperty("z", player.getZ());
            playerState.add("inventory", inventory(player));
        }
        Gameplay.describe(client, playerState);
        Skins.describe(client, playerState);
        result.add("player", playerState);
        result.add("players", Skins.players(client));
        result.add("events", Recorder.snapshot());
        result.add("marks", MarkProbe.snapshot());
        return result;
    }

    private static JsonArray inventory(LocalPlayer player) {
        JsonArray slots = new JsonArray();
        for (int index = 0; index < player.getInventory().getContainerSize(); index++) {
            ItemStack stack = player.getInventory().getItem(index);
            if (!stack.isEmpty()) {
                JsonObject entry = new JsonObject();
                entry.addProperty("slot", index);
                entry.addProperty("item", String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem())));
                entry.addProperty("count", stack.getCount());
                slots.add(entry);
            }
        }
        return slots;
    }

    static JsonObject ok() {
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        result.addProperty("ticks", ticks);
        return result;
    }

    private static JsonObject error(String message) {
        JsonObject result = new JsonObject();
        result.addProperty("error", message);
        return result;
    }

    private record Request(JsonObject input, CompletableFuture<JsonObject> result) {
    }

    /** Actions run one per tick; an {@link #until} action repeats each tick until it reports done. */
    private record Step(Deque<BooleanSupplier> actions, CompletableFuture<JsonObject> result) {
        Step(CompletableFuture<JsonObject> result) {
            this(new ArrayDeque<>(), result);
        }

        void add(Runnable action) {
            actions.addLast(() -> {
                action.run();
                return true;
            });
        }

        void until(BooleanSupplier done) {
            actions.addLast(done);
        }
    }

    /**
     * Done once the pointer rests within {@link CursorMotion#CLICK_REACH} of (x, y). A pointer further away glides
     * there first, landing within {@code land} units, as a hand would before it clicks.
     */
    private static final class Glide implements BooleanSupplier {
        private final double x;
        private final double y;
        private final double land;
        private boolean planned;

        private Glide(double x, double y, double land) {
            this.x = x;
            this.y = y;
            this.land = land;
        }

        @Override
        public boolean getAsBoolean() {
            if (POINTER.moving()) {
                return false;
            }
            if (planned || Math.hypot(cursorX - x, cursorY - y) <= CursorMotion.CLICK_REACH && land > 0.0D) {
                return true;
            }
            planned = true;
            POINTER.observe(cursorX, cursorY);
            POINTER.move(ticks, x, y, 0, land, pointerRandom());
            return false;
        }
    }
}
