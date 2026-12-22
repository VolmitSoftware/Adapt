package art.arcane.adapt.clientui;

import art.arcane.adapt.clientui.mixin.KeyMappingClicks;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gameplay input at the key-mapping layer. The hidden client never grabs the pointer, so mouse callbacks only grab and
 * return; held actions here set the mappings directly every tick and let continueAttack run without a grabbed pointer.
 * Held, clicked and sequenced actions also press the mapping's bound key or mouse button as the physical state reports
 * it, for code that reads keys past the key table. The view is a continuous function of time ({@link ViewMotion}) applied
 * at the start of the local player's tick, so the server sees it, and again before every rendered frame where the
 * version's frame hook calls {@link #frame}; there both the current and the previous rotation are set, as mouse input
 * does, so nothing interpolates between ticks. Without a frame hook only the tick rotation is set and frames
 * interpolate between the last two.
 */
public final class Gameplay {
    private static final Map<Action, Long> HELD = new EnumMap<>(Action.class);
    private static final Map<Action, Long> TAPPED = new EnumMap<>(Action.class);
    private static final Map<Action, long[]> ONSET = new EnumMap<>(Action.class);
    private static final Set<Action> MOVEMENT = Set.of(Action.FORWARD, Action.BACK, Action.LEFT, Action.RIGHT);
    private static final ViewMotion VIEW = new ViewMotion();
    private static final Set<Integer> MOUSE = ConcurrentHashMap.newKeySet();
    private static final long CLICK_TICKS = 2L;
    private static long tick;
    private static JumpSequence jumps;
    private static JsonArray jumpTrace = new JsonArray();
    private static JsonArray entityTrace = new JsonArray();
    private static JsonArray effectTrace = new JsonArray();
    private static long entityTraceEnd;
    private static double entityTraceRadius;
    private static JsonArray poseTrail;
    private static UUID trackEntity;
    private static Vec3 trackPoint;
    private static Vec3 trackOffset = Vec3.ZERO;
    private static double[] trackAim;
    private static final FilmFraming FILM = new FilmFraming();
    private static boolean filming;
    private static final List<Interest> INTEREST = new ArrayList<>();
    private static Interest watched;
    private static JsonArray frameTrail;
    private static FramingTrail framing;
    private static boolean framesDriven;
    /** Ground friction keeps 0.546 of a walker's speed a tick, so letting go carries it 0.546 / 0.454 ticks of its speed on. */
    private static final double COAST_TICKS = 0.546D / 0.454D;
    private static Vec3 walkPoint;
    private static UUID walkEntity;
    private static double walkWithin;
    private static long walkArrived = -1L;

    private Gameplay() {
    }

    enum Action {
        ATTACK, USE, FORWARD, BACK, LEFT, RIGHT, JUMP, SNEAK, SPRINT;

        KeyMapping mapping(Options options) {
            return switch (this) {
                case ATTACK -> options.keyAttack;
                case USE -> options.keyUse;
                case FORWARD -> options.keyUp;
                case BACK -> options.keyDown;
                case LEFT -> options.keyLeft;
                case RIGHT -> options.keyRight;
                case JUMP -> options.keyJump;
                case SNEAK -> options.keyShift;
                case SPRINT -> options.keySprint;
            };
        }

        static Action of(String name) {
            try {
                return valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException("action must be attack, use, forward, back, left, right, jump, sneak or sprint");
            }
        }
    }

    static void hold(Minecraft client, String name, boolean down, long ticks) {
        hold(client, Action.of(name), down, ticks);
    }

    private static void hold(Minecraft client, Action action, boolean down, long ticks) {
        KeyMapping mapping = action.mapping(client.options);
        ONSET.remove(action);
        if (down) {
            // A held mouse button has one down edge. Vanilla uses consumeClick() for
            // the initial swing and isDown() for the continuing mine or draw.
            if ((action == Action.ATTACK || action == Action.USE)
                    && !HELD.containsKey(action) && !TAPPED.containsKey(action)) {
                pressButton(mapping);
            }
            HELD.put(action, ticks > 0 ? tick + ticks : Long.MAX_VALUE);
            mapping.setDown(true);
            physical(mapping, true);
        } else {
            HELD.remove(action);
            mapping.setDown(false);
            physical(mapping, false);
        }
    }

    /**
     * Sets the named keys down or up for a lease of {@code lease} ticks (0 holds until released). With {@code human}
     * each press and release lands 0 to 2 seeded ticks late, and sprint going down with forward follows it by 3 to 6.
     */
    static void keys(Minecraft client, JsonObject keys, long lease, boolean human) {
        Map<Action, Boolean> wanted = new EnumMap<>(Action.class);
        for (Map.Entry<String, JsonElement> entry : keys.entrySet()) {
            wanted.put(Action.of(entry.getKey()), entry.getValue().getAsBoolean());
        }
        if (!human) {
            wanted.forEach((action, down) -> hold(client, action, down, lease));
            return;
        }
        boolean sprintStart = Boolean.TRUE.equals(wanted.get(Action.FORWARD)) && Boolean.TRUE.equals(wanted.get(Action.SPRINT));
        long forwardOnset = 0L;
        for (Map.Entry<Action, Boolean> entry : wanted.entrySet()) {
            Action action = entry.getKey();
            if (!entry.getValue()) {
                long delay = VIEW.keyOffset();
                ONSET.remove(action);
                if (delay == 0L || !HELD.containsKey(action)) {
                    hold(client, action, false, 0L);
                } else {
                    HELD.put(action, Math.min(HELD.get(action), tick + delay));
                }
                continue;
            }
            long onset = VIEW.keyOffset();
            if (action == Action.FORWARD) {
                forwardOnset = onset;
            } else if (action == Action.SPRINT && sprintStart) {
                onset = forwardOnset + VIEW.sprintDelay();
            }
            long held = lease > 0L ? Math.max(1L, lease - onset + VIEW.keyOffset()) : 0L;
            if (onset == 0L) {
                hold(client, action, true, held);
            } else {
                ONSET.put(action, new long[]{tick + onset, held});
            }
        }
    }

    /**
     * Queues one press of the mapping, as a real click would: attack swings at the crosshair entity or the air. A human
     * click holds the button 1 to 3 seeded ticks; either kind pauses view drift briefly.
     */
    static void click(Minecraft client, String name, boolean human) {
        Action action = Action.of(name);
        KeyMapping mapping = action.mapping(client.options);
        pressButton(mapping);
        TAPPED.put(action, tick + (human ? VIEW.clickHold() : CLICK_TICKS));
        physical(mapping, true);
    }

    private static void pressButton(KeyMapping mapping) {
        KeyMappingClicks clicks = (KeyMappingClicks) mapping;
        clicks.adaptUiSetClicks(clicks.adaptUiClicks() + 1);
        VIEW.clicked(UiBridge.ticks());
    }

    static void releaseAll(Minecraft client) {
        for (Action action : HELD.keySet()) {
            action.mapping(client.options).setDown(false);
            physical(action.mapping(client.options), false);
        }
        for (Action action : TAPPED.keySet()) {
            physical(action.mapping(client.options), false);
        }
        HELD.clear();
        TAPPED.clear();
        ONSET.clear();
        MOUSE.clear();
        walkPoint = null;
        walkEntity = null;
    }

    /** Whether mouse button {@code button} (0 left, 1 right, 2 middle) is held by a synthetic action. */
    public static boolean mouseDown(int button) {
        return MOUSE.contains(button);
    }

    /** The mouse key value as 0 left, 1 right, 2 middle; the version's own button constants differ (26.3 counts from 1). */
    private static int button(int value) {
        if (value == InputConstants.MOUSE_BUTTON_LEFT) {
            return 0;
        }
        if (value == InputConstants.MOUSE_BUTTON_RIGHT) {
            return 1;
        }
        return value == InputConstants.MOUSE_BUTTON_MIDDLE ? 2 : -1;
    }

    /** Presses or lets go of the key or mouse button the mapping is bound to, as the physical state reports it. */
    private static void physical(KeyMapping mapping, boolean down) {
        InputConstants.Key key = InputConstants.getKey(mapping.saveString());
        if (key.equals(InputConstants.UNKNOWN)) {
            return;
        }
        if (key.getType() == InputConstants.Type.MOUSE) {
            int button = button(key.getValue());
            if (down) {
                MOUSE.add(button);
            } else {
                MOUSE.remove(button);
            }
        } else {
            Keys.hold(key.getValue(), down);
        }
    }

    /**
     * Presses {@code action} (jump unless named) for {@code tap} ticks at each offset of {@code presses} (client ticks
     * after the call, the first normally 0) and records every tick until the player lands after the last press, at most
     * 80 ticks. Exact tick offsets make double taps that HTTP round trips under load can merge into one tick.
     */
    static void jumpSequence(Minecraft client, String action, long[] presses, long tap) {
        if (jumps != null) {
            jumps.mapping.setDown(false);
            physical(jumps.mapping, false);
        }
        jumps = new JumpSequence(Action.of(action).mapping(client.options), presses, Math.max(1L, tap));
        jumpTrace = new JsonArray();
    }

    /**
     * Records every client tick for {@code ticks} ticks the arrows and living entities within {@code radius} blocks of
     * the player as the client simulates them: position, motion and hurt time.
     */
    static void traceEntities(long ticks, double radius) {
        entityTrace = new JsonArray();
        effectTrace = new JsonArray();
        entityTraceEnd = tick + Math.max(1L, ticks);
        entityTraceRadius = radius;
    }

    static void tick(Minecraft client) {
        tick++;
        if (poseTrail != null && client.player != null) {
            LocalPlayer player = client.player;
            JsonArray row = new JsonArray();
            row.add(UiBridge.ticks());
            row.add(player.getX());
            row.add(player.getY());
            row.add(player.getZ());
            row.add(player.getYRot());
            row.add(player.getXRot());
            row.add(player.onGround());
            row.add(player.isSprinting());
            Screen screen = Platform.screen(client);
            row.add(screen != null);
            row.add(screen == null ? "" : screen.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(screen))
                    + ":" + screen.getTitle().getString());
            row.add(UiBridge.cursorX());
            row.add(UiBridge.cursorY());
            row.add(player.getHealth());
            row.add(player.hurtTime);
            poseTrail.add(row);
        }
        stopNear(client);
        UiBridge.cursorTick(client);
        Map<Action, long[]> due = new EnumMap<>(Action.class);
        ONSET.forEach((action, onset) -> {
            if (tick >= onset[0]) {
                due.put(action, onset);
            }
        });
        due.forEach((action, onset) -> hold(client, action, true, onset[1]));
        if (jumps != null) {
            jumps.tick(client);
        }
        if (tick <= entityTraceEnd) {
            sampleEntities(client);
            if (client.player != null) {
                effectTrace.add(Effects.sample(client.player, tick));
            }
        }
        TAPPED.entrySet().removeIf(entry -> {
            if (tick < entry.getValue()) {
                return false;
            }
            if (!HELD.containsKey(entry.getKey())) {
                physical(entry.getKey().mapping(client.options), false);
            }
            return true;
        });
        if (HELD.isEmpty()) {
            return;
        }
        HELD.entrySet().removeIf(entry -> {
            KeyMapping mapping = entry.getKey().mapping(client.options);
            if (tick >= entry.getValue()) {
                mapping.setDown(false);
                physical(mapping, false);
                return true;
            }
            mapping.setDown(true);
            return false;
        });
    }

    /**
     * Lets go of the movement keys on the tick where the walker's coast would end within {@code within} blocks of the
     * {@code point} or the {@code entity} (read here on the client, where it is drawn), so a walk stops where it should
     * whatever the command round trip costs.
     */
    static void walkTo(JsonObject near) {
        walkPoint = near.has("point") ? vector(near.getAsJsonArray("point")) : null;
        walkEntity = near.has("entity") ? UUID.fromString(Json.string(near, "entity", "")) : null;
        walkWithin = Json.number(near, "within");
        walkArrived = -1L;
    }

    private static void stopNear(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || (walkPoint == null && walkEntity == null)) {
            return;
        }
        Vec3 goal = walkPoint;
        if (walkEntity != null) {
            Entity entity = entity(client, walkEntity);
            goal = entity == null ? null : entity.position();
        }
        if (goal == null) {
            return;
        }
        double remaining = Math.hypot(goal.x - player.getX(), goal.z - player.getZ());
        Vec3 motion = player.getDeltaMovement();
        double coast = Math.hypot(motion.x, motion.z) * COAST_TICKS;
        if (remaining - coast <= walkWithin) {
            for (Action action : new Action[]{Action.FORWARD, Action.SPRINT, Action.BACK, Action.LEFT, Action.RIGHT}) {
                ONSET.remove(action);
                if (HELD.containsKey(action)) {
                    hold(client, action, false, 0L);
                }
            }
            walkPoint = null;
            walkEntity = null;
            walkArrived = UiBridge.ticks();
        }
    }

    public static boolean attacking() {
        return HELD.containsKey(Action.ATTACK);
    }

    static ViewMotion view() {
        return VIEW;
    }

    /**
     * Starts a look toward yaw and pitch and returns the ticks until it settles. {@code instant} sets the view now,
     * previous rotation included, so nothing interpolates toward it. {@code maxSpeed} is in deg per tick, 0 for the default.
     */
    static int look(Minecraft client, double yaw, double pitch, int ticks, ViewMotion.Style style, double aimError, double size,
                    double maxSpeed) {
        LocalPlayer player = client.player;
        if (player == null) {
            throw new IllegalStateException("Not connected to a server");
        }
        VIEW.observe(player.getYRot(), player.getXRot());
        int length = VIEW.look(UiBridge.now(), yaw, pitch, ticks, style, aimError, size, maxSpeed);
        if (style == ViewMotion.Style.INSTANT) {
            float aimYaw = (float) VIEW.aimYaw();
            float aimPitch = (float) VIEW.aimPitch();
            player.setYRot(aimYaw);
            player.setXRot(aimPitch);
            player.yRotO = aimYaw;
            player.xRotO = aimPitch;
        }
        return length;
    }

    /** Pursues an entity (uuid) or world point plus offset for {@code ticks}; 0 cancels. {@code maxSpeed} is in deg/s. */
    static void track(JsonObject input) {
        long ticks = Json.integer(input, "ticks", 0);
        if (ticks > 0) {
            if (input.has("entity")) {
                trackEntity = UUID.fromString(Json.string(input, "entity", ""));
                trackPoint = null;
            } else if (input.has("point")) {
                trackEntity = null;
                trackPoint = vector(input.getAsJsonArray("point"));
            } else {
                throw new IllegalArgumentException("track needs entity or point");
            }
            trackOffset = input.has("offset") ? vector(input.getAsJsonArray("offset")) : Vec3.ZERO;
            trackAim = null;
            filming = false;
        }
        double maxSpeed = input.has("maxSpeed") ? Json.number(input, "maxSpeed") / FrameSchedule.TICKS_PER_SECOND : 0.0D;
        VIEW.track(UiBridge.now(), (int) ticks, (int) Json.integer(input, "lag", 4), maxSpeed);
    }

    /**
     * Films for {@code ticks} the way a person holding the camera follows the action (0 stops): the anchors
     * ({@code actor}, {@code subject} or {@code point}, {@code melee}) when given, else the current ones; a
     * {@code focus} uuid frames that entity alone for {@code focusTicks}. {@code maxSpeed} is in deg/s.
     */
    static void film(JsonObject input) {
        long ticks = Json.integer(input, "ticks", 0);
        if (input.has("actor")) {
            FILM.anchors(input);
        }
        if (input.has("focus")) {
            FILM.focus(UUID.fromString(Json.string(input, "focus", "")), UiBridge.ticks() + Json.integer(input, "focusTicks", 0));
        }
        if (ticks > 0) {
            filming = true;
            trackAim = null;
        }
        double maxSpeed = input.has("maxSpeed") ? Json.number(input, "maxSpeed") / FrameSchedule.TICKS_PER_SECOND : 0.0D;
        VIEW.film(UiBridge.now(), (int) ticks, (int) Json.integer(input, "lag", 4), maxSpeed);
    }

    /** Idle on or off, with its amplitude (deg), the chance per idle beat of a glance ({@code gaze}) and a calm window in ticks. */
    static void drift(JsonObject input) {
        boolean on = input.get("on").getAsBoolean();
        double amplitude = input.has("amplitude") ? Json.number(input, "amplitude") : ViewMotion.DEFAULT_AMPLITUDE;
        double gaze = input.has("gaze") ? Json.number(input, "gaze") : ViewMotion.DEFAULT_GAZE;
        double calm = input.has("calm") ? Json.number(input, "calm") : 0.0D;
        boolean camera = input.has("camera") && input.get("camera").getAsBoolean();
        VIEW.drift(UiBridge.now(), on, amplitude, gaze, calm, camera);
    }

    /**
     * Replaces the points of interest a resting view may glance at: world {@code points}, {@code entities} by uuid and
     * {@code view} offsets {dyaw, dpitch} from the aim (the hand, the HUD). No fields clears them.
     */
    static void interest(JsonObject input) {
        INTEREST.clear();
        watched = null;
        if (input.has("focus")) {
            JsonObject focus = input.getAsJsonObject("focus");
            watched = focus.has("entity") ? new Interest(null, UUID.fromString(Json.string(focus, "entity", "")), null)
                    : new Interest(vector(focus.getAsJsonArray("point")), null, null);
        }
        if (input.has("points")) {
            for (JsonElement element : input.getAsJsonArray("points")) {
                INTEREST.add(new Interest(vector(element.getAsJsonArray()), null, null));
            }
        }
        if (input.has("entities")) {
            for (JsonElement element : input.getAsJsonArray("entities")) {
                INTEREST.add(new Interest(null, UUID.fromString(element.getAsString()), null));
            }
        }
        if (input.has("view")) {
            for (JsonElement element : input.getAsJsonArray("view")) {
                JsonArray view = element.getAsJsonArray();
                INTEREST.add(new Interest(null, null, new double[]{view.get(0).getAsDouble(), view.get(1).getAsDouble()}));
            }
        }
    }

    /** Called at the head of the local player's tick: applies the view at this tick's time. */
    public static void turn(LocalPlayer player) {
        apply(Minecraft.getInstance(), player, UiBridge.ticks(), 0.0F, !framesDriven);
    }

    /**
     * Called before every rendered frame, {@code partial} of a tick after the last client tick: applies the view and
     * the pointer at that time, and logs the frame while a take records.
     */
    public static void frame(Minecraft client, float partial) {
        framesDriven = true;
        UiBridge.frame(client, partial);
        LocalPlayer player = client.player;
        UiBridge.cursorFrame(client, partial);
        if (player == null || client.level == null) {
            return;
        }
        apply(client, player, UiBridge.ticks() + (double) partial, partial, true);
        // The final tick is already scheduled in full when its three frames start drawing.
        // Only the render pass carrying a captured partial tick belongs in the trail.
        if (frameTrail != null && !Float.isNaN(Footage.partialTick())) {
            JsonArray row = new JsonArray();
            row.add(UiBridge.ticks());
            row.add(partial);
            row.add(player.getYRot());
            row.add(player.getXRot());
            row.add(UiBridge.cursorX());
            row.add(UiBridge.cursorY());
            frameTrail.add(row);
            if (framing != null) {
                framing.frame(client, partial);
            }
        }
    }

    private static void apply(Minecraft client, LocalPlayer player, double now, float partial, boolean sample) {
        double[] target = null;
        if (VIEW.tracking()) {
            target = sample || trackAim == null
                    ? filming ? filmAngles(client, player, partial) : trackAngles(client, player, partial) : trackAim;
            trackAim = target;
        }
        boolean walking = false;
        for (Action action : MOVEMENT) {
            walking |= HELD.containsKey(action);
        }
        double[] focus = watched == null ? null : interestAngle(client, player.getEyePosition(partial), watched, partial);
        double[] next = VIEW.evaluate(now, player.getYRot(), player.getXRot(), target, interestAngles(client, player, partial), focus,
                walking, Platform.screen(client) != null);
        float yaw = (float) next[0];
        float pitch = (float) next[1];
        player.setYRot(yaw);
        player.setXRot(pitch);
        if (framesDriven) {
            player.yRotO = yaw;
            player.xRotO = pitch;
        }
    }

    private static double[] trackAngles(Minecraft client, LocalPlayer player, float partial) {
        Vec3 aim = trackPoint;
        if (trackEntity != null) {
            Entity entity = entity(client, trackEntity);
            aim = entity == null ? null : centre(entity, partial);
        }
        if (aim == null) {
            return null;
        }
        Vec3 offset = aim.add(trackOffset).subtract(player.getEyePosition(partial));
        return ViewMotion.angles(offset.x, offset.y, offset.z);
    }

    private static double[] filmAngles(Minecraft client, LocalPlayer player, float partial) {
        Vec3 aim = FILM.framed(client, partial);
        if (aim == null) {
            return null;
        }
        Vec3 offset = aim.subtract(player.getEyePosition(partial));
        return ViewMotion.angles(offset.x, offset.y, offset.z);
    }

    private static double[] interestAngle(Minecraft client, Vec3 eye, Interest interest, float partial) {
        Vec3 point = interest.point();
        if (interest.entity() != null) {
            Entity entity = entity(client, interest.entity());
            point = entity == null ? null : centre(entity, partial);
        }
        if (point == null) {
            return null;
        }
        Vec3 offset = point.subtract(eye);
        return ViewMotion.angles(offset.x, offset.y, offset.z);
    }

    private static double[][] interestAngles(Minecraft client, LocalPlayer player, float partial) {
        if (INTEREST.isEmpty()) {
            return null;
        }
        Vec3 eye = player.getEyePosition(partial);
        double[] home = VIEW.home();
        List<double[]> angles = new ArrayList<>();
        for (Interest interest : INTEREST) {
            if (interest.view() != null) {
                angles.add(new double[]{home[0] + interest.view()[0], home[1] + interest.view()[1]});
                continue;
            }
            double[] angle = interestAngle(client, eye, interest, partial);
            if (angle != null) {
                angles.add(angle);
            }
        }
        return angles.toArray(new double[0][]);
    }

    static Entity entity(Minecraft client, UUID id) {
        if (client.level == null) {
            return null;
        }
        for (Entity entity : client.level.entitiesForRendering()) {
            if (id.equals(entity.getUUID())) {
                return entity;
            }
        }
        return null;
    }

    /** The bounding-box centre where the entity is drawn {@code partial} of a tick after its last tick. */
    static Vec3 centre(Entity entity, float partial) {
        return entity.getPosition(partial).add(entity.getBoundingBox().getCenter().subtract(entity.position()));
    }

    static void poseTrail(boolean start, JsonObject spec) {
        framing = start && spec != null ? new FramingTrail(spec) : null;
        poseTrail = start ? new JsonArray() : null;
        frameTrail = start ? new JsonArray() : null;
    }

    /** One row per frame rendered for a take since the trail started: [tick, partial, yaw, pitch, cursorX, cursorY]. */
    static JsonArray frameTrailRows() {
        return frameTrail == null ? new JsonArray() : snapshot(frameTrail);
    }

    static void addFraming(JsonObject reply) {
        if (framing != null) {
            reply.add("projections", framing.samples());
        }
    }

    static JsonArray poseTrailRows() {
        return poseTrail == null ? new JsonArray() : snapshot(poseTrail);
    }

    /**
     * Projects world points through the player's eye, view rotation and rendered fov: per point [u, v, depth, visible],
     * u and v in 0..1 of the frame when on screen. Not visible when behind the camera or a block other than the one
     * holding the point sits in between.
     */
    static JsonArray project(Minecraft client, JsonArray points) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            throw new IllegalStateException("Not connected to a server");
        }
        return project(client, points, player.getEyePosition());
    }

    static JsonArray project(Minecraft client, JsonArray points, Vec3 eye) {
        LocalPlayer player = client.player;
        double aspect = (double) client.getWindow().getWidth() / Math.max(1, client.getWindow().getHeight());
        double fov = ViewFov.degrees(client);
        JsonArray screen = new JsonArray();
        for (JsonElement element : points) {
            Vec3 point = vector(element.getAsJsonArray());
            double[] projected = ViewMotion.project(eye.x, eye.y, eye.z, player.getYRot(), player.getXRot(),
                    fov, aspect, point.x, point.y, point.z);
            boolean visible = projected[2] > 0.0D;
            if (visible) {
                HitResult hit = client.level.clip(new ClipContext(eye, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
                visible = hit.getType() == HitResult.Type.MISS
                        || hit instanceof BlockHitResult block && block.getBlockPos().equals(BlockPos.containing(point))
                        || hit.getLocation().distanceTo(eye) >= point.distanceTo(eye) - 0.5D;
            }
            JsonArray row = new JsonArray();
            row.add(projected[0]);
            row.add(projected[1]);
            row.add(projected[2]);
            row.add(visible);
            screen.add(row);
        }
        return screen;
    }

    private static Vec3 vector(JsonArray values) {
        return new Vec3(values.get(0).getAsDouble(), values.get(1).getAsDouble(), values.get(2).getAsDouble());
    }

    /** The view fields of the bridge state: turning, tracking and the logical aim. */
    static void describeView(Minecraft client, JsonObject state) {
        state.addProperty("turning", VIEW.turning() || VIEW.tracking());
        state.addProperty("tracking", VIEW.tracking());
        JsonObject aim = new JsonObject();
        boolean known = VIEW.aimed() || client.player == null;
        aim.addProperty("yaw", known ? VIEW.aimYaw() : client.player.getYRot());
        aim.addProperty("pitch", known ? VIEW.aimPitch() : client.player.getXRot());
        state.add("aim", aim);
        if (trackEntity != null && client.player != null) {
            Entity entity = entity(client, trackEntity);
            if (entity != null) {
                JsonObject tracked = new JsonObject();
                tracked.addProperty("x", entity.getX());
                tracked.addProperty("y", entity.getY());
                tracked.addProperty("z", entity.getZ());
                tracked.addProperty("distance", Math.hypot(entity.getX() - client.player.getX(), entity.getZ() - client.player.getZ()));
                tracked.addProperty("alive", entity.isAlive());
                state.add("tracked", tracked);
            }
        }
        JsonObject walk = new JsonObject();
        walk.addProperty("active", walkPoint != null || walkEntity != null);
        walk.addProperty("arrived", walkArrived);
        state.add("walk", walk);
    }

    /** The Adapt layers the server sent for the local player (LayerClient, read reflectively; empty without Adapt). */
    private static JsonArray layers(Minecraft client) {
        JsonArray result = new JsonArray();
        if (client.player == null) {
            return result;
        }
        try {
            Class<?> owner = Class.forName("art.arcane.adapt.client.layer.LayerClient");
            Object found = owner.getMethod("layers", int.class).invoke(null, client.player.getId());
            if (found instanceof java.util.List<?> list) {
                for (Object layer : list) {
                    JsonObject entry = new JsonObject();
                    entry.addProperty("layer", String.valueOf(layer.getClass().getMethod("layer").invoke(layer)));
                    entry.addProperty("item", String.valueOf(layer.getClass().getMethod("item").invoke(layer)));
                    entry.addProperty("expiresAt", ((Number) layer.getClass().getMethod("expiresAt").invoke(layer)).longValue());
                    result.add(entry);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException absent) {
            return result;
        }
        return result;
    }

    static void describe(Minecraft client, JsonObject player) {
        if (client.player != null) {
            player.addProperty("yaw", client.player.getYRot());
            player.addProperty("pitch", client.player.getXRot());
            player.addProperty("onGround", client.player.onGround());
            player.addProperty("inWater", client.player.isInWater());
            player.addProperty("swimming", client.player.isSwimming());
            player.addProperty("health", client.player.getHealth());
            player.addProperty("hurtTime", client.player.hurtTime);
        }
        player.addProperty("bobView", client.options.bobView().get());
        player.addProperty("gamma", client.options.gamma().get());
        JsonArray held = new JsonArray();
        for (Action action : HELD.keySet()) {
            held.add(action.name().toLowerCase(Locale.ROOT));
        }
        player.add("held", held);
        player.add("jumpTrace", snapshot(jumpTrace));
        player.add("entityTrace", snapshot(entityTrace));
        player.add("effectTrace", snapshot(effectTrace));
        player.add("layers", layers(client));
        player.addProperty("entityTraceRunning", tick <= entityTraceEnd);
        player.addProperty("jumpSequenceRunning", jumps != null);
        HitResult hit = client.hitResult;
        JsonObject target = new JsonObject();
        target.addProperty("type", hit == null ? "NONE" : hit.getType().name());
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = block.getBlockPos();
            target.addProperty("x", pos.getX());
            target.addProperty("y", pos.getY());
            target.addProperty("z", pos.getZ());
            if (client.level != null) {
                target.addProperty("block", client.level.getBlockState(pos).getBlock().getDescriptionId());
            }
        } else if (hit instanceof EntityHitResult entity) {
            target.addProperty("entity", entity.getEntity().getType().getDescriptionId());
        }
        player.add("target", target);
    }

    // The mailbox serializes state off the client thread. Trace rows are complete when appended,
    // but the array can gain another row before serialization finishes.
    private static JsonArray snapshot(JsonArray rows) {
        JsonArray copy = new JsonArray(rows.size());
        copy.addAll(rows);
        return copy;
    }

    private static void sampleEntities(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            return;
        }
        double limit = entityTraceRadius * entityTraceRadius;
        for (Entity entity : client.level.entitiesForRendering()) {
            boolean arrow = "entity.minecraft.arrow".equals(entity.getType().getDescriptionId());
            if ((!arrow && !(entity instanceof LivingEntity)) || entity == player || entity.distanceToSqr(player) > limit) {
                continue;
            }
            Vec3 motion = entity.getDeltaMovement();
            JsonObject entry = new JsonObject();
            entry.addProperty("t", tick);
            entry.addProperty("id", entity.getId());
            entry.addProperty("arrow", arrow);
            entry.addProperty("type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            entry.addProperty("invisible", entity.isInvisible());
            entry.addProperty("x", entity.getX());
            entry.addProperty("y", entity.getY());
            entry.addProperty("z", entity.getZ());
            entry.addProperty("vx", motion.x);
            entry.addProperty("vy", motion.y);
            entry.addProperty("vz", motion.z);
            entry.addProperty("yaw", entity.getYRot());
            entry.addProperty("pitch", entity.getXRot());
            entry.addProperty("glowing", entity.isCurrentlyGlowing());
            if (entity instanceof LivingEntity living) {
                entry.addProperty("hurt", living.hurtTime);
                entry.addProperty("health", living.getHealth());
                entry.addProperty("main", BuiltInRegistries.ITEM.getKey(living.getMainHandItem().getItem()).toString());
                entry.addProperty("off", BuiltInRegistries.ITEM.getKey(living.getOffhandItem().getItem()).toString());
                entry.addProperty("usingItem", living.isUsingItem());
                entry.addProperty("blocking", living.isBlocking());
                entry.addProperty("useTicks", living.getTicksUsingItem());
                entry.addProperty("walk", living.walkAnimation.speed());
                entry.addProperty("swing", SwingState.active(living));
            }
            entityTrace.add(entry);
        }
    }

    /** A point of interest a resting view may glance at: a world point, an entity, or a view offset from the aim. */
    private record Interest(Vec3 point, UUID entity, double[] view) {
    }

    private static final class JumpSequence {
        private final KeyMapping mapping;
        private final long[] presses;
        private final long tap;
        private long index;
        private boolean wasAirborne;

        private JumpSequence(KeyMapping mapping, long[] presses, long tap) {
            this.mapping = mapping;
            this.presses = presses;
            this.tap = tap;
        }

        private void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) {
                jumps = null;
                return;
            }
            boolean down = false;
            long last = 0L;
            for (long press : presses) {
                down |= index >= press && index < press + tap;
                last = Math.max(last, press + tap);
            }
            mapping.setDown(down);
            physical(mapping, down);
            JsonObject entry = new JsonObject();
            entry.addProperty("i", index);
            entry.addProperty("jump", down);
            entry.addProperty("ground", player.onGround());
            entry.addProperty("x", player.getX());
            entry.addProperty("y", player.getY());
            entry.addProperty("z", player.getZ());
            entry.addProperty("mayfly", player.getAbilities().mayfly);
            entry.addProperty("flying", player.getAbilities().flying);
            jumpTrace.add(entry);
            wasAirborne |= !player.onGround();
            index++;
            if (index > 80 || index > last && wasAirborne && player.onGround()) {
                mapping.setDown(false);
                physical(mapping, false);
                jumps = null;
            }
        }
    }
}
