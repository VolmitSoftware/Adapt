package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.golem.GolemTaskBoards;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeArea;
import art.arcane.adapt.content.golem.node.NodeCuboid;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodePlacementVerdict;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.golem.node.NodeRules;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.content.golem.node.NodeWeavingPolicy;
import art.arcane.adapt.gameplay.Fixtures;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code /adaptqa proof golem <player> <action> ...}: stages golems and nodes for the actor through the Golemancy
 * runtime production uses (the registry's bind and the bind listener, the node service's placement rules with the
 * Node Weaving policy, the golem state's cargo, mode and home) and reads them back.
 */
final class ProofGolems {
    static final String TAG = "mwproof";
    private static final double NODE_RANGE = 128D;

    private ProofGolems() {
    }

    static JsonObject run(Player player, String[] args) {
        try {
            return dispatch(BukkitRefs.player(player), args[3], args);
        } catch (LinkageError missing) {
            // A Golemancy method the packed jar shrank away: report it instead of leaving the request unanswered.
            throw new IllegalStateException("Golemancy API missing from the packed jar: " + missing.getMessage(), missing);
        }
    }

    private static JsonObject dispatch(PlayerRef actor, String action, String[] args) {
        return switch (action) {
            case "bind" -> bind(actor, args[4], args[5], decimal(args[6]), decimal(args[7]));
            case "mode" -> mode(actor, args[4]);
            case "health" -> health(actor, decimal(args[4]));
            case "cargo" -> cargo(actor, args[4], integer(args[5]));
            case "node" -> node(actor, args[4], integer(args[5]), integer(args[6]), integer(args[7]));
            case "snapshot" -> snapshot(actor);
            case "clear" -> clear(actor);
            case "events" -> ProofEventTrace.run((Player) actor.unwrap(), args[4]);
            case "unblock" -> ProofUnblock.run((Player) actor.unwrap(), args[4]);
            default -> throw new IllegalArgumentException("Unknown golem action " + action);
        };
    }

    static int arity(String action) {
        return switch (action) {
            case "snapshot", "clear" -> 5;
            case "mode", "health", "events", "unblock" -> 6;
            case "cargo" -> 7;
            case "bind", "node" -> 9;
            default -> throw new IllegalArgumentException("Unknown golem action " + action);
        };
    }

    private static GolemRegistry registry() {
        return GolemancyRuntime.registry().orElseThrow(() -> new IllegalStateException("Golemancy is not running"));
    }

    /** Spawns a {@code type} golem {@code dx, dz} from the actor and binds it with {@code core}, as the binding ritual does. */
    private static JsonObject bind(PlayerRef actor, String type, String coreId, double dx, double dz) {
        GolemCoreType core = GolemCoreType.fromId(coreId).orElseThrow(() -> new IllegalArgumentException("Unknown golem core " + coreId));
        Loc at = actor.location();
        EntityRef spawned = Fixtures.spawn(actor.world(), type, Math.floor(at.x() + dx) + 0.5D, at.y(), Math.floor(at.z() + dz) + 0.5D);
        if (!(spawned instanceof MobRef golem)) {
            spawned.remove();
            throw new IllegalArgumentException(type + " is not a mob");
        }
        GolemBody body = GolemBody.of(golem).orElseThrow(() -> {
            golem.remove();
            return new IllegalArgumentException(type + " has no golem body");
        });
        if (type.endsWith("iron_golem")) {
            golem.setPlayerCreated(true);
        }
        Fixtures.tag(golem, TAG);
        GolemHandle handle = registry().bind(actor, golem, body, core);
        GolemancyRuntime.bindListener().bound(actor, handle);
        Loc placed = golem.location();
        handle.setHome(GolemAnchor.of(placed.world().uid(), placed.blockX(), placed.blockY(), placed.blockZ()));
        JsonObject result = golem(handle);
        result.addProperty("ok", true);
        return result;
    }

    private static JsonObject mode(PlayerRef actor, String modeId) {
        GolemMode mode = GolemMode.fromId(modeId).orElseThrow(() -> new IllegalArgumentException("Unknown golem mode " + modeId));
        int changed = 0;
        for (GolemHandle handle : golems(actor)) {
            handle.setMode(mode);
            changed++;
        }
        return changed(changed);
    }

    /** Sets every golem of the actor to {@code fraction} of its maximum health. */
    private static JsonObject health(PlayerRef actor, double fraction) {
        int changed = 0;
        for (GolemHandle handle : golems(actor)) {
            MobRef golem = handle.entity();
            if (golem != null && golem.isValid()) {
                golem.setHealth(Math.max(0.5D, GolemVitals.maxHealth(golem) * fraction));
                changed++;
            }
        }
        return changed(changed);
    }

    /** Puts {@code count} of {@code item} in the cargo of every golem of the actor, replacing what it carried. */
    private static JsonObject cargo(PlayerRef actor, String item, int count) {
        ItemRef stack = Fixtures.item(item.replace("minecraft:", ""), count);
        int changed = 0;
        for (GolemHandle handle : golems(actor)) {
            handle.setCarriedEncoded(List.of(GolemState.encodeItem(stack)));
            changed++;
        }
        return changed(changed);
    }

    /**
     * Places a {@code type} node on the top face of the block {@code dx, dy, dz} from the actor through the node service
     * with the Node Weaving policy; a node that needs a container gets a chest there first.
     */
    private static JsonObject node(PlayerRef actor, String typeId, int dx, int dy, int dz) {
        NodeType type = NodeType.fromId(typeId).orElseThrow(() -> new IllegalArgumentException("Unknown node type " + typeId));
        NodeService service = GolemancyRuntime.nodes().orElseThrow(() -> new IllegalStateException("Golemancy nodes are not running"));
        NodeWeavingPolicy policy = GolemancyRuntime.nodeWeaving().orElseThrow(() -> new IllegalStateException("Node Weaving is not registered"));
        Loc at = actor.location();
        WorldRef world = actor.world();
        int x = at.blockX() + dx;
        int y = at.blockY() + dy;
        int z = at.blockZ() + dz;
        if (NodeRules.needsContainer(type)) {
            Fixtures.set(world, x, y, z, "chest");
        }
        BlockRef anchor = Fixtures.block(world, x, y, z);
        NodePlacementVerdict verdict = service.place(actor, anchor, BlockFace.UP, type, policy);
        JsonObject result = new JsonObject();
        result.addProperty("ok", verdict == NodePlacementVerdict.READY);
        result.addProperty("verdict", verdict.name());
        service.node(NodeKey.of(anchor, BlockFace.UP)).ifPresent(record -> result.add("node", node(NodeKey.of(anchor, BlockFace.UP), record)));
        return result;
    }

    static JsonObject snapshot(PlayerRef actor) {
        JsonObject result = new JsonObject();
        JsonArray golems = new JsonArray();
        for (GolemHandle handle : golems(actor)) {
            golems.add(golem(handle));
        }
        result.add("golems", golems);
        JsonArray nodes = new JsonArray();
        Loc at = actor.location();
        GolemancyRuntime.nodes().ifPresent(service -> {
            for (NodeIndex.Entry entry : service.index().near(actor.world().uid(), at.x(), at.y(), at.z(), NODE_RANGE)) {
                if (entry.record().owner().equals(actor.uuid())) {
                    nodes.add(node(entry.key(), entry.record()));
                }
            }
        });
        result.add("nodes", nodes);
        result.addProperty("ok", true);
        return result;
    }

    /** Releases every golem of the actor and removes its nodes within range, so the next sample starts with none. */
    private static JsonObject clear(PlayerRef actor) {
        int golems = 0;
        for (GolemHandle handle : golems(actor)) {
            MobRef entity = handle.entity();
            registry().release(handle);
            if (entity != null && entity.isValid()) {
                entity.remove();
            }
            golems++;
        }
        int nodes = 0;
        Optional<NodeService> service = GolemancyRuntime.nodes();
        if (service.isPresent()) {
            Loc at = actor.location();
            for (NodeIndex.Entry entry : service.get().index().near(actor.world().uid(), at.x(), at.y(), at.z(), NODE_RANGE)) {
                if (entry.record().owner().equals(actor.uuid()) && service.get().remove(actor, entry.key())) {
                    nodes++;
                }
            }
        }
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        result.addProperty("golems", golems);
        result.addProperty("nodes", nodes);
        return result;
    }

    private static List<GolemHandle> golems(PlayerRef actor) {
        return GolemancyRuntime.registry().map(registry -> List.copyOf(registry.loadedOf(actor.uuid()))).orElse(List.of());
    }

    private static JsonObject golem(GolemHandle handle) {
        JsonObject result = new JsonObject();
        MobRef golem = handle.entity();
        result.addProperty("id", handle.id().toString());
        result.addProperty("body", handle.body().name().toLowerCase(java.util.Locale.ROOT));
        result.addProperty("core", handle.state().primaryCore().id());
        JsonArray cores = new JsonArray();
        for (GolemCoreType core : handle.state().cores()) {
            cores.add(core.id());
        }
        result.add("cores", cores);
        result.addProperty("mode", handle.state().mode().id());
        result.addProperty("dormant", handle.isDormant());
        result.addProperty("workStatus", String.valueOf(handle.workStatus()));
        int carried = 0;
        JsonObject cargo = new JsonObject();
        for (ItemRef item : handle.state().carriedItems()) {
            carried += item.amount();
            String key = item.type().toString();
            cargo.addProperty(key, (cargo.has(key) ? cargo.get(key).getAsInt() : 0) + item.amount());
        }
        result.addProperty("carried", carried);
        result.add("cargo", cargo);
        JsonArray runes = new JsonArray();
        for (art.arcane.adapt.content.golem.GolemRune rune : handle.state().runes()) {
            runes.add(rune.aspect().id() + "/" + rune.tier());
        }
        result.add("runes", runes);
        result.addProperty("masterwork", handle.state().masterwork());
        art.arcane.adapt.content.golem.GolemAnchor chest = handle.state().homeChest();
        result.addProperty("homeChest", chest == null ? null : chest.x() + " " + chest.y() + " " + chest.z());
        if (golem != null && golem.isValid()) {
            result.addProperty("type", golem.type().toString());
            result.addProperty("health", golem.health());
            result.addProperty("maxHealth", GolemVitals.maxHealth(golem));
            result.add("location", location(golem.location()));
            LivingRef target = golem.target();
            result.addProperty("target", target == null ? null : target.type().toString());
            result.add("effects", ProofTargets.effects(golem));
        }
        return result;
    }

    private static JsonObject node(NodeKey key, NodeRecord record) {
        JsonObject result = new JsonObject();
        result.addProperty("type", record.type().id());
        result.addProperty("x", key.x());
        result.addProperty("y", key.y());
        result.addProperty("z", key.z());
        result.addProperty("face", key.face().name());
        NodeCuboid worked = NodeArea.area(record);
        result.addProperty("storedVolume", volume(record.area()));
        result.addProperty("volume", volume(worked));
        result.addProperty("reach", Math.max(Math.max(Math.abs(worked.minX()), Math.abs(worked.maxX())),
            Math.max(Math.abs(worked.minZ()), Math.abs(worked.maxZ()))));
        Optional<GolemTaskBoards> boards = GolemancyRuntime.boards();
        int tasks = 0;
        int held = 0;
        if (boards.isPresent()) {
            long now = System.currentTimeMillis();
            List<GolemTask> listed = new ArrayList<>(boards.get().board(key.world()).tasks(key));
            tasks = listed.size();
            for (GolemTask task : listed) {
                Optional<UUID> holder = task.holder(now);
                if (holder.isPresent()) {
                    held++;
                }
            }
        }
        result.addProperty("tasks", tasks);
        result.addProperty("held", held);
        return result;
    }

    /** Blocks in {@code area}, counted from its bounds: the cuboid's own helpers are shrunk out of the packed jar. */
    private static int volume(NodeCuboid area) {
        return (area.maxX() - area.minX() + 1) * (area.maxY() - area.minY() + 1) * (area.maxZ() - area.minZ() + 1);
    }

    private static JsonObject changed(int changed) {
        JsonObject result = new JsonObject();
        result.addProperty("ok", changed > 0);
        result.addProperty("changed", changed);
        return result;
    }

    static JsonObject location(Loc at) {
        JsonObject result = new JsonObject();
        result.addProperty("x", at.x());
        result.addProperty("y", at.y());
        result.addProperty("z", at.z());
        return result;
    }

    private static double decimal(String value) {
        return Double.parseDouble(value);
    }

    private static int integer(String value) {
        return Integer.parseInt(value);
    }
}
