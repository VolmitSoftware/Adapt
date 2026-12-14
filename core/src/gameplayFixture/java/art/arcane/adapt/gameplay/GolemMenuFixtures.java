package art.arcane.adapt.gameplay;

import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.golem.ChannelMask;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemEquipmentSlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemPulse;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.ServantFrame;
import art.arcane.adapt.content.golem.gui.CrookGestures;
import art.arcane.adapt.content.golem.gui.GolemGui;
import art.arcane.adapt.content.golem.gui.NodeAreaSelector;
import art.arcane.adapt.content.golem.gui.NodeGui;
import art.arcane.adapt.content.golem.gui.NodeInteractions;
import art.arcane.adapt.content.golem.gui.NodeTagPrompt;
import art.arcane.adapt.content.golem.gui.RosterGui;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodePlacementVerdict;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.tick.TickedObject;
import art.arcane.adapt.content.adaptation.golemancy.GolemSorterCore;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import com.google.gson.JsonObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Opens each golemancy menu for a real client without world interaction. The first call builds, around the player, the
 * state those menus show in play: a channelled harvest node, a guard node, an input node on a stocked chest beside a second
 * stocked chest, breaker, pasture and fishing nodes, and every golemancy adaptation at its top level. Golems are bound on
 * demand, one per body: {@code golem-menu <player> <menu> [iron|copper|frost|bone] [dormant,pack,full]}. The {@code recolor}
 * and {@code remove} menus swap the harvest node's channel and take the guard node back, for the motion that follows. {@code pack}
 * learns Stasis so the Pack action shows, {@code full} fills runes, cores and channels, {@code dormant} puts the golem to sleep.
 */
public final class GolemMenuFixtures {
    private static final List<String> ADAPTATIONS = List.of("adapt:golem/animus_binding", "adapt:golem/node_weaving", "adapt:golem/iron_frame",
        "adapt:golem/copper_frame", "adapt:golem/frost_frame", "adapt:golem/bone_frame", "adapt:golem/gatherer_core", "adapt:golem/guardian_core",
        "adapt:golem/harvester_core", "adapt:golem/lumber_core", "adapt:golem/breaker_core", "adapt:golem/rancher_core", "adapt:golem/sorter_core",
        "adapt:golem/angler_core", "adapt:golem/runic_augments", "adapt:golem/masterwork", "adapt:golem/mending");
    private static final String STASIS = "adapt:golem/stasis";
    private static final String GOLEM_TAG = "adapt-qa-golem-menu";
    private static final Map<UUID, Setup> setups = new HashMap<>();

    private GolemMenuFixtures() {
    }

    public static JsonObject execute(PlayerRef player, String[] args) {
        Setup setup = setups.get(player.uuid());
        if (setup == null) {
            setup = prepare(player);
            setups.put(player.uuid(), setup);
        }
        GolemBody body = args.length > 3 ? GolemBody.valueOf(args[3].toUpperCase(Locale.ROOT)) : GolemBody.IRON;
        Set<String> states = args.length > 4 ? Set.of(args[4].split(",")) : Set.of();
        GolemControlsFixtures.learn(player, STASIS, states.contains("pack") ? Fixtures.adaptation(STASIS).getMaxLevel() : 0);
        GolemHandle golem = golem(player, setup, body);
        dress(golem, states.contains("full"));
        if (body == GolemBody.BONE) {
            // The helmet also keeps the skeleton from burning in daylight while the client looks at it.
            equip(golem, GolemEquipmentSlot.HELMET, "iron_helmet");
            equip(golem, GolemEquipmentSlot.CHESTPLATE, "iron_chestplate");
            equip(golem, GolemEquipmentSlot.MAIN_HAND, "iron_sword");
        }
        setDormant(golem, states.contains("dormant"));
        work(player, setup, golem, states);
        switch (args[2]) {
            case "prepare" -> {
            }
            case "golem" -> GolemGui.open(player, golem, new CrookGestures<>());
            case "node" -> NodeGui.open(player, setup.harvest(), prompt(), companion(NodeAreaSelector.class));
            case "guard" -> NodeGui.open(player, setup.guard(), prompt(), companion(NodeAreaSelector.class));
            case "sorter" -> NodeGui.open(player, setup.input(), prompt(), companion(NodeAreaSelector.class));
            case "breaker" -> NodeGui.open(player, setup.breaker(), prompt(), companion(NodeAreaSelector.class));
            case "rancher" -> NodeGui.open(player, setup.pasture(), prompt(), companion(NodeAreaSelector.class));
            case "angler" -> NodeGui.open(player, setup.fishing(), prompt(), companion(NodeAreaSelector.class));
            case "sorter-fetch" -> openFetch(player, setup.input());
            case "roster" -> RosterGui.open(player);
            case "lattice" -> ServantFrame.frame().orElseThrow().openLattice(player, 0);
            case "recolor" -> {
                GolemancyRuntime.nodes().orElseThrow().update(player.uuid(), setup.harvest(),
                    current -> current.toBuilder().channel(current.channel() == DyeColor.RED ? DyeColor.BLUE : DyeColor.RED).build()).orElseThrow();
                GolemPulse.node(setup.harvest(), player);
            }
            case "remove" -> GolemancyRuntime.nodes().orElseThrow().remove(player, setup.guard());
            default -> throw new IllegalArgumentException("Unknown golem menu: " + args[2]);
        }
        JsonObject result = new JsonObject();
        result.addProperty("menu", args[2]);
        result.addProperty("body", body.id());
        result.addProperty("golemEntityId", golem.entity().entityId());
        result.addProperty("dormant", golem.isDormant());
        result.addProperty("valid", golem.entity().isValid());
        result.addProperty("golems", GolemancyRuntime.registry().orElseThrow().loadedOf(player.uuid()).size());
        result.addProperty("nodes", Fixtures.adaptPlayer(player).getData().section(GolemRoster.section()).nodeCount());
        result.addProperty("origin", setup.x() + " " + setup.y() + " " + setup.z());
        return result;
    }

    public static void cleanup() {
        setups.clear();
    }

    private static Setup prepare(PlayerRef player) {
        // Adaptations are inactive in creative unless the server allows it, which leaves a node cap of 0 and locked menus.
        if (player.gameMode() != GameMode.SURVIVAL) {
            player.setGameMode(GameMode.SURVIVAL);
        }
        for (String name : ADAPTATIONS) {
            Adaptation<?> adaptation;
            try {
                adaptation = Fixtures.adaptation(name);
            } catch (IllegalArgumentException absent) {
                // Versions without a body's mob (copper before 1.21.9) never register its frame.
                continue;
            }
            GolemControlsFixtures.learn(player, name, adaptation.getMaxLevel());
        }
        WorldRef world = player.world();
        Loc at = player.location();
        int x = at.blockX();
        int y = at.blockY();
        int z = at.blockZ();
        if (player.inventory().mainHand().isEmpty()) {
            player.inventory().setItem(player.inventory().heldSlot(), GolemItems.crook());
        }
        // Nodes are revealed (hitbox included) only to armed viewers; a crook set straight into the hand fires no event.
        GolemancyRuntime.reveal().orElseThrow().requestUpdate(player);
        List<NodeKey> placed = new ArrayList<>();
        try {
            Fixtures.set(world, x - 2, y, z + 3, "stone");
            Fixtures.set(world, x, y, z + 3, "stone");
            Fixtures.set(world, x + 2, y, z + 3, "chest");
            Fixtures.set(world, x + 4, y, z + 3, "chest");
            Fixtures.set(world, x - 4, y, z + 3, "stone");
            Fixtures.set(world, x - 6, y, z + 3, "grass_block");
            Fixtures.set(world, x - 8, y, z + 3, "stone");
            stock(world.blockAt(x + 2, y, z + 3).blockInventory(), "cobblestone", "oak_log", "wheat");
            stock(world.blockAt(x + 4, y, z + 3).blockInventory(), "iron_ingot", "bread", "torch");
            NodeKey harvest = place(player, world, x - 2, y, z + 3, NodeType.HARVEST, BlockFace.UP, placed);
            NodeKey guard = place(player, world, x, y, z + 3, NodeType.GUARD, BlockFace.UP, placed);
            NodeKey input = place(player, world, x + 2, y, z + 3, NodeType.INPUT, BlockFace.UP, placed);
            NodeKey breaker = place(player, world, x - 4, y, z + 3, NodeType.BREAKER, BlockFace.UP, placed);
            NodeKey pasture = place(player, world, x - 6, y, z + 3, NodeType.PASTURE, BlockFace.UP, placed);
            NodeKey fishing = place(player, world, x - 8, y, z + 3, NodeType.FISHING, BlockFace.NORTH, placed);
            GolemancyRuntime.nodes().orElseThrow()
                .update(player.uuid(), harvest, current -> current.toBuilder().channel(DyeColor.RED).build()).orElseThrow();
            return new Setup(new EnumMap<>(GolemBody.class), harvest, guard, input, breaker, pasture, fishing, x, y, z);
        } catch (RuntimeException failure) {
            NodeService service = GolemancyRuntime.nodes().orElseThrow();
            for (NodeKey key : placed) {
                service.remove(player, key);
            }
            throw failure;
        }
    }

    /** One bound golem per body, spawned in a row behind the player the first time that body is asked for. */
    private static GolemHandle golem(PlayerRef player, Setup setup, GolemBody body) {
        GolemHandle known = setup.golems().get(body);
        if (known != null) {
            return GolemancyRuntime.registry().orElseThrow().handle(known.entity()).orElse(known);
        }
        double offset = switch (body) {
            case IRON -> 0.5D;
            case COPPER -> 3.5D;
            case FROST -> -2.5D;
            case BONE -> 6.5D;
        };
        GolemCoreType core = switch (body) {
            case IRON -> GolemCoreType.GATHERER;
            case COPPER -> GolemCoreType.SORTER;
            case FROST -> GolemCoreType.HARVESTER;
            case BONE -> GolemCoreType.GUARDIAN;
        };
        if (body == GolemBody.BONE) {
            // Without Skeletal Servant the registry revokes the owner's bone golems on the next check.
            GolemControlsFixtures.learn(player, "adapt:tragoul/skeletal_servant", 1);
        }
        MobRef entity = (MobRef) Fixtures.spawn(player.world(), body.entityType().path(), setup.x() + offset, setup.y(), setup.z() - 2.5D);
        Fixtures.tag(entity, GOLEM_TAG);
        GolemHandle golem = GolemancyRuntime.registry().orElseThrow().bind(player, entity, body, core);
        golem.setMode(GolemMode.STAY);
        golem.setEssence(60);
        setup.golems().put(body, golem);
        return golem;
    }

    private static void dress(GolemHandle golem, boolean full) {
        golem.setMasterwork(full);
        if (full) {
            golem.setCores(List.of(golem.core(), golem.core() == GolemCoreType.GATHERER ? GolemCoreType.GUARDIAN : GolemCoreType.GATHERER));
            // Order leads so its extra channels count even where the body's layout leaves later runes inactive.
            golem.setRunes(List.of(new GolemRune(GolemRuneType.ORDER, 3), new GolemRune(GolemRuneType.MIGHT, 3), new GolemRune(GolemRuneType.SWIFTNESS, 3),
                new GolemRune(GolemRuneType.EMBER, 2), new GolemRune(GolemRuneType.TIDE, 2), new GolemRune(GolemRuneType.ENTROPY, 1),
                new GolemRune(GolemRuneType.BULWARK, 3), new GolemRune(GolemRuneType.MIGHT, 2), new GolemRune(GolemRuneType.SWIFTNESS, 1)));
            golem.setChannels(ChannelMask.of(DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, DyeColor.YELLOW, DyeColor.PURPLE, DyeColor.ORANGE,
                DyeColor.WHITE, DyeColor.BLACK, DyeColor.CYAN, DyeColor.LIME));
        } else {
            golem.setCores(List.of(golem.core()));
            golem.setRunes(List.of(new GolemRune(GolemRuneType.MIGHT, 1), new GolemRune(GolemRuneType.SWIFTNESS, 2)));
            golem.setChannels(ChannelMask.NONE);
        }
    }

    private static void equip(GolemHandle golem, GolemEquipmentSlot slot, String type) {
        if (golem.state().equipment().containsKey(slot)) {
            return;
        }
        if (!golem.equip(slot, Fixtures.item(type))) {
            throw new IllegalStateException("The bone golem refused " + type + " in " + slot + " (valid " + golem.entity().isValid()
                + ", retired " + golem.isRetired() + ")");
        }
    }

    /** Dormancy follows owner presence in play; the fixture flips the handle so the menu shows the golem asleep or awake. */
    private static void setDormant(GolemHandle golem, boolean dormant) {
        try {
            Method method = GolemHandle.class.getDeclaredMethod("setDormant", boolean.class);
            method.setAccessible(true);
            method.invoke(golem, dormant);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot put the golem to sleep", failure);
        }
    }

    private static NodeKey place(PlayerRef owner, WorldRef world, int x, int y, int z, NodeType type, BlockFace face, List<NodeKey> placed) {
        NodeService service = GolemancyRuntime.nodes().orElseThrow();
        NodePlacementVerdict verdict = service.place(owner, world.blockAt(x, y, z), face, type,
            GolemancyRuntime.nodeWeaving().orElseThrow());
        if (verdict != NodePlacementVerdict.READY) {
            throw new IllegalStateException("Could not place " + type + " node at " + x + " " + y + " " + z + ": " + verdict);
        }
        NodeKey key = new NodeKey(world.uid(), x, y, z, face);
        placed.add(key);
        return key;
    }

    /**
     * Sets the golem to work as the states ask: "work" or "follow" picks the mode, a core name such as "harvester" makes it
     * the only core, "red" selects the harvest node's channel, "deposit" links the second chest as a deposit node,
     * "crops" plants ripe wheat by the harvest node, and "rubble" sets cobblestone for the breaker node to clear.
     */
    private static void work(PlayerRef player, Setup setup, GolemHandle golem, Set<String> states) {
        for (GolemCoreType type : GolemCoreType.values()) {
            if (states.contains(type.name().toLowerCase(Locale.ROOT))) {
                golem.setCores(List.of(type));
            }
        }
        if (states.contains("work")) {
            golem.setMode(GolemMode.WORK);
        }
        if (states.contains("follow")) {
            golem.setMode(GolemMode.FOLLOW);
        }
        if (states.contains("red")) {
            golem.setChannels(ChannelMask.of(DyeColor.RED));
        }
        WorldRef world = player.world();
        if (states.contains("deposit")) {
            // A second call finds the node already there and leaves it.
            GolemancyRuntime.nodes().orElseThrow().place(player, world.blockAt(setup.x() + 4, setup.y(), setup.z() + 3), BlockFace.UP,
                NodeType.DEPOSIT, GolemancyRuntime.nodeWeaving().orElseThrow());
        }
        if (states.contains("crops")) {
            // Far enough apart that each is its own act.
            for (int dx : new int[]{-4, 0}) {
                Fixtures.set(world, setup.x() + dx, setup.y() - 1, setup.z() + 5, "farmland");
                Fixtures.set(world, setup.x() + dx, setup.y(), setup.z() + 5, "wheat[age=7]");
            }
        }
        if (states.contains("rubble")) {
            GolemancyRuntime.nodes().orElseThrow().update(player.uuid(), setup.breaker(), current -> current.toBuilder().whitelist(true)
                .filterItems(List.of(Fixtures.item("cobblestone"))).build());
            Fixtures.set(world, setup.x() - 6, setup.y(), setup.z() + 1, "cobblestone");
            Fixtures.set(world, setup.x() - 3, setup.y(), setup.z() + 1, "cobblestone");
        }
    }

    private static void stock(InventoryRef chest, String... types) {
        for (int slot = 0; slot < chest.size(); slot++) {
            chest.clear(slot);
        }
        for (int index = 0; index < types.length; index++) {
            chest.setItem(index, Fixtures.item(types[index], 16 + index * 8));
        }
    }

    /**
     * The node menus take the prompt and area selector the golemancy skill registered, so typed tags and area edits work.
     * The engine registers a skill's companions on its runtime host, not on the public skill instance.
     */
    private static <T> T companion(Class<T> type) {
        ComponentHost host = ComponentHost.of(Fixtures.skill("golemancy"));
        try {
            Field field = TickedObject.class.getDeclaredField("companionListeners");
            field.setAccessible(true);
            for (Object listener : (List<?>) field.get(host)) {
                if (type.isInstance(listener)) {
                    return type.cast(listener);
                }
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot read golemancy listeners", failure);
        }
        throw new IllegalStateException("Golemancy has no active " + type.getSimpleName());
    }

    /** The skill registers the tag prompt only inside its node interactions listener, so it is read from there. */
    private static NodeTagPrompt prompt() {
        NodeInteractions interactions = companion(NodeInteractions.class);
        try {
            Field field = NodeInteractions.class.getDeclaredField("prompt");
            field.setAccessible(true);
            return (NodeTagPrompt) field.get(interactions);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot read the golemancy node tag prompt", failure);
        }
    }

    /** The fetch menu is reached in play from the input node panel's fetch control; this calls the same open. */
    private static void openFetch(PlayerRef player, NodeKey input) {
        GolemSorterCore core = Fixtures.adaptation(GolemSorterCore.class);
        try {
            Field field = GolemSorterCore.class.getDeclaredField("fetchGui");
            field.setAccessible(true);
            Object gui = Objects.requireNonNull(field.get(core));
            Method open = gui.getClass().getDeclaredMethod("open", PlayerRef.class, NodeKey.class);
            open.setAccessible(true);
            open.invoke(gui, player, input);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot open the sorter fetch menu", failure);
        }
    }

    private record Setup(Map<GolemBody, GolemHandle> golems, NodeKey harvest, NodeKey guard, NodeKey input, NodeKey breaker, NodeKey pasture,
                         NodeKey fishing, int x, int y, int z) {
    }
}
