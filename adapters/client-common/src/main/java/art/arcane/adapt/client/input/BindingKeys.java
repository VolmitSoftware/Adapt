package art.arcane.adapt.client.input;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.KeyModifier;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.AdaptKey;
import art.arcane.adapt.client.ShiftChord;
import art.arcane.adapt.client.config.ClientConfig;
import art.arcane.adapt.client.screen.ScreenRouter;
import art.arcane.adapt.platform.value.Id;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Key mappings of declared bindings: follow-vanilla defaults, direct key reads, book and Controls sync. The mapping in
 * {@code options.txt} is the only copy of a key; {@code adapt-client.json} keeps whether a binding follows its vanilla
 * action and, on loaders without native modifiers, its modifier. Everything here runs on the client thread.
 */
public final class BindingKeys {
    public static final String SECTION = "bindings";
    private static final VanillaAction[] ACTIONS = VanillaAction.values();
    private static final InputConstants.Key[] ACTION_KEYS = new InputConstants.Key[ACTIONS.length];
    private static final List<Slot> SLOTS = new ArrayList<>();
    private static final Map<Id, Slot> BY_ID = new LinkedHashMap<>();
    private static final Set<Integer> MODIFIER_KEYS = Set.of(InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT,
            InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL, InputConstants.KEY_LALT, InputConstants.KEY_RALT);

    private static KeyEdges edges = new KeyEdges(ACTIONS.length);
    private static boolean[] active = new boolean[ACTIONS.length];
    private static boolean[] onShift = new boolean[ACTIONS.length];
    private static boolean[] needsShift = new boolean[ACTIONS.length];
    private static ClientConfig config;
    private static BindingSettings settings;
    private static boolean paused = true;
    private static InputConstants.Key pendingModifier;

    /** Default keys a binding used to have, by binding id: players still on one are moved to the new default once. */
    private static final Map<String, String> RETIRED_DEFAULTS = Map.of(
            "adapt:architect/gravity_flip", "key.keyboard.up",
            "adapt:architect/gravity_home", "key.keyboard.down",
            "adapt:architect/gravity_step_back", "key.keyboard.left",
            "adapt:architect/gravity_face_pick", "key.keyboard.right");

    private BindingKeys() {
    }

    /** Called once at client construction, on every loader, after the client has started. */
    public static void init() {
        AdaptClient client = AdaptClient.instance();
        if (client == null) {
            throw new IllegalStateException("BindingKeys.init() runs after ClientPlatform.start()");
        }
        config = client.net().config();
        settings = config.section(SECTION, BindingSettings.class);
        for (Slot slot : SLOTS) {
            load(slot);
        }
        retire();
        client.onTickStart(BindingKeys::tick);
        ScreenRouter.keys(new BindingBook());
    }

    /**
     * The client's own keys, then declared bindings in declaration order; each loader makes one mapping per entry before
     * options load.
     */
    public static List<Binding> declared() {
        List<Binding> bindings = new ArrayList<>();
        for (AdaptKey key : AdaptKey.values()) {
            bindings.add(key.binding());
        }
        bindings.addAll(DeclarationLog.snapshot().bindings().values());
        return bindings;
    }

    /** Whether a binding is one of the client's own keys, which never reach the server. */
    public static boolean local(Id binding) {
        for (AdaptKey key : AdaptKey.values()) {
            if (key.id().equals(binding)) {
                return true;
            }
        }
        return false;
    }

    /** The key a binding starts on: its vanilla action's default key, or its own default. */
    public static InputConstants.Key defaultKey(Binding binding) {
        return InputConstants.getKey(defaultKeyName(binding));
    }

    static String defaultKeyName(Binding binding) {
        VanillaAction follows = binding.follows();
        return follows == null ? Objects.requireNonNull(binding.key(), "key").key() : VanillaKeys.defaultName(follows);
    }

    public static KeyModifier defaultModifier(Binding binding) {
        return binding.key() == null ? KeyModifier.NONE : binding.key().modifier();
    }

    /** Registers the loader's mapping of a declared binding. */
    public static synchronized void add(Binding binding, BoundKey key) {
        Objects.requireNonNull(binding, "binding");
        Objects.requireNonNull(key, "key");
        if (BY_ID.containsKey(binding.id())) {
            throw new IllegalStateException("The binding " + binding.id() + " already has a key mapping");
        }
        Slot slot = new Slot(binding, key);
        SLOTS.add(slot);
        BY_ID.put(binding.id(), slot);
        int size = ACTIONS.length + SLOTS.size();
        edges = new KeyEdges(size);
        active = new boolean[size];
        onShift = new boolean[size];
        needsShift = new boolean[size];
        paused = true;
        if (settings != null) {
            load(slot);
        }
    }

    public static boolean down(Id binding) {
        Slot slot = BY_ID.get(binding);
        return slot != null && edges.down(slot.index());
    }

    /** Whether the binding still shares its vanilla action's key. */
    public static boolean following(Id binding) {
        Slot slot = BY_ID.get(binding);
        return slot != null && slot.follow;
    }

    public static boolean pressed(Id binding) {
        Slot slot = BY_ID.get(binding);
        return slot != null && edges.pressed(slot.index());
    }

    public static boolean released(Id binding) {
        Slot slot = BY_ID.get(binding);
        return slot != null && edges.released(slot.index());
    }

    public static boolean down(VanillaAction action) {
        return edges.down(action.ordinal());
    }

    public static boolean pressed(VanillaAction action) {
        return edges.pressed(action.ordinal());
    }

    public static boolean released(VanillaAction action) {
        return edges.released(action.ordinal());
    }

    /** True while the current Shift hold has served as the modifier of a binding. */
    public static boolean modifierHold() {
        return edges.modifierHold();
    }

    /** Every press ({@code true}) and release ({@code false}) of a declared binding this tick; the client's own keys are left out. */
    public static void edges(BiConsumer<Id, Boolean> edge) {
        for (Slot slot : SLOTS) {
            if (slot.local) {
                continue;
            }
            if (edges.pressed(slot.index())) {
                edge.accept(slot.binding.id(), Boolean.TRUE);
            } else if (edges.released(slot.index())) {
                edge.accept(slot.binding.id(), Boolean.FALSE);
            }
        }
    }

    /** Each server binding that declares a vanilla action, with whether it still shares its vanilla action's key. */
    public static void follows(BiConsumer<Id, Boolean> state) {
        for (Slot slot : SLOTS) {
            if (!slot.local && slot.binding.follows() != null) {
                state.accept(slot.binding.id(), slot.follow);
            }
        }
    }

    /**
     * One binding as the book shows it, read from its mapping; {@code standard} while it sits on its default,
     * {@code conflict} while another binding of its skill sits on the same key of its own.
     */
    public record Row(Binding binding, KeyMapping mapping, boolean following, KeyModifier modifier, boolean standard,
                      boolean conflict) {
    }

    /** Every binding with a mapping, in declaration order, read fresh from the mappings. */
    public static List<Row> rows() {
        sync();
        List<Row> rows = new ArrayList<>();
        for (Slot slot : SLOTS) {
            rows.add(row(slot));
        }
        return rows;
    }

    /**
     * The bindings that activate the adaptation {@code page}: those it owns and, on a mutated adaptation page, those of
     * the signature filling its slot. Read fresh from their mappings each time the book asks.
     */
    public static List<Row> rows(Id page) {
        sync();
        Id signature = signature(page);
        List<Row> rows = new ArrayList<>();
        for (Slot slot : SLOTS) {
            if (slot.binding.ownedBy(page) || signature != null && slot.binding.ownedBy(signature)) {
                rows.add(row(slot));
            }
        }
        return rows;
    }

    /** The signature id of a mutated adaptation, {@code <pair>/signature/<slot>} beside {@code <pair>/<slot>}; else null. */
    static Id signature(Id page) {
        String path = page.path();
        int slash = path.lastIndexOf('/');
        if (!path.startsWith("mutated/") || slash < 0) {
            return null;
        }
        return Id.tryParse(page.namespace() + ":" + path.substring(0, slash) + "/signature" + path.substring(slash));
    }

    private static Row row(Slot slot) {
        boolean standard = slot.follow || (slot.binding.follows() == null && slot.key.key().equals(slot.defaultKey)
                && slot.key.modifier() == slot.defaultModifier);
        return new Row(slot.binding, slot.key.mapping(), slot.follow, slot.key.modifier(), standard, conflicted(slot));
    }

    /**
     * Whether two bindings of one skill both sit on keys of their own, so the same key would fire both: Controls and the
     * book then draw the pair as a conflict. Bindings that follow a vanilla action share its key by design.
     */
    public static boolean contested(Id first, Id second) {
        Slot one = BY_ID.get(first);
        Slot two = BY_ID.get(second);
        return one != null && two != null && one != two && contested(one, two);
    }

    private static boolean contested(Slot one, Slot two) {
        return !one.follow && !two.follow && one.binding.category().equals(two.binding.category());
    }

    private static boolean conflicted(Slot slot) {
        InputConstants.Key key = slot.key.key();
        if (key.equals(InputConstants.UNKNOWN)) {
            return false;
        }
        for (Slot other : SLOTS) {
            if (other != slot && contested(slot, other) && key.equals(other.key.key())
                    && slot.key.modifier() == other.key.modifier()) {
                return true;
            }
        }
        return false;
    }

    /** Whether {@code modifier} is held now; always false for none. */
    public static boolean held(KeyModifier modifier) {
        return ShiftChord.held(modifier, PhysicalKeys.shift(), PhysicalKeys.control(), PhysicalKeys.alt());
    }

    /**
     * Binds {@code key}, a keyboard key just pressed, with the modifier held beside it. A modifier key waits: released
     * with no other key, {@link #bindReleased} binds it on its own. Shift wins over Control and Control over Alt.
     */
    public static boolean bindPressed(Id binding, InputConstants.Key key) {
        if (key == null || key.equals(InputConstants.UNKNOWN)) {
            return false;
        }
        if (MODIFIER_KEYS.contains(key.getValue())) {
            pendingModifier = key;
            return false;
        }
        pendingModifier = null;
        bind(binding, key, heldModifier());
        return true;
    }

    /** Binds the modifier key pressed last when it is {@code released} with no other key pressed since. */
    public static boolean bindReleased(Id binding, InputConstants.Key released) {
        InputConstants.Key pending = pendingModifier;
        pendingModifier = null;
        if (pending == null || !pending.equals(released)) {
            return false;
        }
        bind(binding, pending, KeyModifier.NONE);
        return true;
    }

    /** Binds mouse button {@code button} with the modifier held beside it. */
    public static boolean bindMouse(Id binding, int button) {
        pendingModifier = null;
        bind(binding, InputConstants.Type.MOUSE.getOrCreate(button), heldModifier());
        return true;
    }

    private static KeyModifier heldModifier() {
        return PhysicalKeys.shift() ? KeyModifier.SHIFT : PhysicalKeys.control() ? KeyModifier.CONTROL
                : PhysicalKeys.alt() ? KeyModifier.ALT : KeyModifier.NONE;
    }

    /** The modifier a declared binding's mapping holds now; none for an id without a mapping. */
    public static KeyModifier modifier(Id binding) {
        Slot slot = BY_ID.get(binding);
        return slot == null ? KeyModifier.NONE : slot.key.modifier();
    }

    /** Sets an explicit key and modifier, as rebinding in Controls does; the binding stops following. */
    public static void bind(Id binding, InputConstants.Key key, KeyModifier modifier) {
        Slot slot = require(binding);
        slot.follow = false;
        slot.key.bind(Objects.requireNonNull(key, "key"), Objects.requireNonNull(modifier, "modifier"));
        written();
    }

    /** Back to the default: following its vanilla action again, or its own default key and modifier. */
    public static void reset(Id binding) {
        Slot slot = require(binding);
        slot.follow = slot.binding.follows() != null;
        slot.key.bind(slot.defaultKey, slot.defaultModifier);
        written();
    }

    private static void tick() {
        if (PhysicalKeys.away()) {
            edges.hold(onShift);
            paused = true;
            return;
        }
        if (paused) {
            sync();
            read();
            edges.rebase(active);
            paused = false;
            return;
        }
        read();
        edges.update(active, onShift, needsShift, PhysicalKeys.shift());
    }

    private static void read() {
        boolean shift = PhysicalKeys.shift();
        boolean control = PhysicalKeys.control();
        boolean alt = PhysicalKeys.alt();
        for (int index = 0; index < ACTIONS.length; index++) {
            InputConstants.Key key = ACTION_KEYS[index];
            active[index] = key != null && PhysicalKeys.down(key);
        }
        for (Slot slot : SLOTS) {
            boolean keyDown = !slot.effective.equals(InputConstants.UNKNOWN) && PhysicalKeys.down(slot.effective);
            boolean twinHeld = false;
            for (Slot twin : slot.twins) {
                twinHeld |= ShiftChord.held(twin.modifier, shift, control, alt);
            }
            active[slot.index()] = keyDown && ShiftChord.selects(slot.modifier, shift, control, alt, twinHeld);
        }
    }

    /** Picks up keys changed in Controls and moves followed bindings onto their vanilla action's current key. */
    private static void sync() {
        Minecraft minecraft = Minecraft.getInstance();
        Options options = minecraft.options;
        if (options == null) {
            return;
        }
        for (int index = 0; index < ACTIONS.length; index++) {
            ACTION_KEYS[index] = InputConstants.getKey(VanillaKeys.mapping(options, ACTIONS[index]).saveString());
            onShift[index] = VanillaKeys.shift(ACTION_KEYS[index]);
        }
        boolean moved = false;
        boolean dirty = false;
        for (Slot slot : SLOTS) {
            InputConstants.Key current = slot.key.key();
            if (slot.seen != null && !current.equals(slot.seen)) {
                boolean reset = current.equals(slot.defaultKey);
                slot.follow = reset && slot.binding.follows() != null;
                if (slot.key.keepsModifier()) {
                    slot.key.bind(current, reset ? slot.defaultModifier : KeyModifier.NONE);
                }
                dirty = true;
            }
            VanillaAction follows = slot.binding.follows();
            if (slot.follow && follows != null) {
                InputConstants.Key target = ACTION_KEYS[follows.ordinal()];
                if (!slot.key.key().equals(target) || slot.key.modifier() != KeyModifier.NONE) {
                    slot.key.bind(target, KeyModifier.NONE);
                    moved = true;
                }
            }
            dirty |= store(slot);
        }
        refresh();
        if (moved) {
            KeyMapping.resetMapping();
            options.save();
        }
        if (dirty && config != null) {
            config.save();
        }
    }

    private static void written() {
        Minecraft minecraft = Minecraft.getInstance();
        KeyMapping.resetMapping();
        if (minecraft.options != null) {
            minecraft.options.save();
        }
        for (Slot slot : SLOTS) {
            store(slot);
        }
        refresh();
        if (config != null) {
            config.save();
        }
    }

    private static void refresh() {
        for (Slot slot : SLOTS) {
            slot.seen = slot.key.key();
            slot.effective = slot.seen;
            slot.modifier = slot.key.modifier();
            onShift[slot.index()] = VanillaKeys.shift(slot.effective);
            needsShift[slot.index()] = slot.modifier == KeyModifier.SHIFT;
            edges.doubleTap(slot.index(), slot.follow && slot.binding.gesture() == Gesture.DOUBLE_TAP);
        }
        for (Slot slot : SLOTS) {
            slot.twins.clear();
            if (slot.modifier != KeyModifier.NONE) {
                continue;
            }
            for (Slot other : SLOTS) {
                if (other != slot && other.modifier != KeyModifier.NONE && other.effective.equals(slot.effective)) {
                    slot.twins.add(other);
                }
            }
        }
    }

    /**
     * Moves each binding still on a default key it no longer has to its current default, once; a key the player chose
     * themselves stays.
     */
    private static void retire() {
        boolean moved = false;
        boolean dirty = false;
        for (Map.Entry<String, String> retired : RETIRED_DEFAULTS.entrySet()) {
            Slot slot = BY_ID.get(Id.parse(retired.getKey()));
            if (slot == null || !settings.retired.add(retired.getKey())) {
                continue;
            }
            dirty = true;
            if (slot.key.key().getName().equals(retired.getValue()) && slot.key.modifier() == KeyModifier.NONE) {
                slot.key.bind(slot.defaultKey, slot.defaultModifier);
                moved = true;
            }
        }
        if (moved) {
            KeyMapping.resetMapping();
            Options options = Minecraft.getInstance().options;
            if (options != null) {
                options.save();
            }
            refresh();
        }
        if (dirty && config != null) {
            config.save();
        }
    }

    private static void load(Slot slot) {
        BindingSettings.Entry entry = settings.bindings.get(slot.binding.id().toString());
        if (entry == null) {
            return;
        }
        slot.follow = entry.follow && slot.binding.follows() != null;
        if (slot.key.keepsModifier()) {
            slot.key.bind(slot.key.key(), modifier(entry.modifier, slot.defaultModifier));
        }
    }

    /** Writes the slot's follow flag and modifier into the settings; true when they changed. */
    private static boolean store(Slot slot) {
        if (settings == null) {
            return false;
        }
        String id = slot.binding.id().toString();
        BindingSettings.Entry entry = settings.bindings.get(id);
        String modifier = slot.key.keepsModifier() ? slot.key.modifier().name() : KeyModifier.NONE.name();
        if (entry != null && entry.follow == slot.follow && entry.modifier.equals(modifier)) {
            return false;
        }
        if (entry == null) {
            entry = new BindingSettings.Entry();
            settings.bindings.put(id, entry);
        }
        entry.follow = slot.follow;
        entry.modifier = modifier;
        return true;
    }

    private static KeyModifier modifier(String name, KeyModifier fallback) {
        for (KeyModifier modifier : KeyModifier.values()) {
            if (modifier.name().equals(name)) {
                return modifier;
            }
        }
        return fallback;
    }

    private static Slot require(Id binding) {
        Slot slot = BY_ID.get(Objects.requireNonNull(binding, "binding"));
        if (slot == null) {
            throw new IllegalArgumentException("No key mapping for the binding " + binding);
        }
        return slot;
    }

    private static final class Slot {
        private final Binding binding;
        private final BoundKey key;
        private final InputConstants.Key defaultKey;
        private final KeyModifier defaultModifier;
        private final int index;
        private final boolean local;
        private final List<Slot> twins = new ArrayList<>();
        private boolean follow;
        private InputConstants.Key seen;
        private InputConstants.Key effective = InputConstants.UNKNOWN;
        private KeyModifier modifier = KeyModifier.NONE;

        private Slot(Binding binding, BoundKey key) {
            this.binding = binding;
            this.key = key;
            this.defaultKey = defaultKey(binding);
            this.defaultModifier = defaultModifier(binding);
            this.index = ACTIONS.length + SLOTS.size();
            this.local = local(binding.id());
            this.follow = binding.follows() != null;
        }

        private int index() {
            return index;
        }
    }
}
