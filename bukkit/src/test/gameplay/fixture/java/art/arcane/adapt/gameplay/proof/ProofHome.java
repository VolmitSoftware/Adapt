package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.gameplay.FixtureSender;
import art.arcane.adapt.gameplay.GameplayFixture;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.scheduling.Tasks;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/**
 * {@code /adaptqa home mark <player> <token>} and
 * {@code /adaptqa home return <player> <world> <x> <y> <z> <yaw> <pitch> <gamemode> <token>}: where the proof runner's
 * bots stand between cases. Unlike {@code /adaptqa proof}, it takes the operator too, and its reply is chunked JSON under
 * {@code HOME <token>}, so it reaches the operator in a world whose command feedback is off.
 */
public final class ProofHome {
    private static final Id MAX_HEALTH = Id.minecraft("max_health");

    private ProofHome() {
    }

    public static boolean handles(String[] args) {
        return args.length >= 4 && args[0].equals("home");
    }

    public static void execute(CommandSender admin, String[] args) {
        String token = args[args.length - 1];
        String action = args[1];
        boolean valid = switch (action) {
            case "mark" -> args.length == 4;
            case "return" -> args.length == 11;
            default -> throw new IllegalArgumentException("Unknown home action " + action);
        };
        if (!valid) {
            throw new IllegalArgumentException("Wrong argument count for home " + action);
        }
        Player player = Objects.requireNonNull(Bukkit.getPlayerExact(args[2]), "Player is not online: " + args[2]);
        PlayerRef adminRef = admin instanceof Player operator ? BukkitRefs.player(operator) : null;
        PlayerRef ref = BukkitRefs.player(player);
        FixtureSender sender = sender(admin, adminRef);
        Runnable task = () -> {
            CompletableFuture<JsonObject> reply;
            try {
                reply = action.equals("mark") ? CompletableFuture.completedFuture(mark(player)) : back(player, ref, args);
            } catch (RuntimeException failure) {
                reply = CompletableFuture.failedFuture(failure);
            }
            reply.whenComplete((JsonObject value, Throwable failure) -> replyOn(adminRef, () -> {
                if (failure != null) {
                    Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
                    AdaptLog.error("Adapt proof home " + action + " failed", cause);
                    sender.send("ADAPT_QA ERROR home " + action + " " + token + ": " + cause.getMessage());
                    return;
                }
                value.addProperty("command", "home " + action);
                value.addProperty("token", token);
                GameplayFixture.sendJson(sender, "HOME " + token, value);
            }));
        };
        if (!Tasks.runEntity(ref, task, () -> sender.send("ADAPT_QA ERROR home " + action + " " + token + ": player left"))) {
            sender.send("ADAPT_QA ERROR home " + action + " " + token + ": player thread refused the task");
        }
    }

    private static JsonObject mark(Player player) {
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        result.addProperty("player", player.getName());
        result.add("location", ProofProbe.location(player.getLocation()));
        result.addProperty("gamemode", player.getGameMode().name().toLowerCase(Locale.ROOT));
        result.addProperty("dead", player.isDead());
        return result;
    }

    /** Respawns, dismounts, closes the open window, clears transient vanilla state, then teleports and sets the gamemode. */
    private static CompletableFuture<JsonObject> back(Player player, PlayerRef ref, String[] args) {
        World world = Bukkit.getWorld(args[3]);
        if (world == null) {
            JsonObject refused = new JsonObject();
            refused.addProperty("ok", false);
            refused.addProperty("refused", "WORLD_GONE");
            refused.addProperty("world", args[3]);
            return CompletableFuture.completedFuture(refused);
        }
        Location target = new Location(world, decimal(args[4]), decimal(args[5]), decimal(args[6]), (float) decimal(args[7]), (float) decimal(args[8]));
        GameMode gameMode = GameMode.valueOf(args[9].toUpperCase(Locale.ROOT));
        JsonObject result = new JsonObject();
        result.add("from", ProofProbe.location(player.getLocation()));
        boolean dead = player.isDead();
        result.addProperty("respawned", dead);
        if (dead) {
            player.spigot().respawn();
        }
        return onEntity(ref, () -> {
            result.addProperty("dismounted", player.isInsideVehicle() && player.leaveVehicle());
            result.addProperty("passengersEjected", player.eject());
            player.closeInventory();
            player.setItemOnCursor(null);
            for (PotionEffect effect : List.copyOf(player.getActivePotionEffects())) {
                player.removePotionEffect(effect.getType());
            }
            player.setFireTicks(0);
            player.setFreezeTicks(0);
            player.setFallDistance(0F);
            player.setVelocity(new Vector());
            player.setRemainingAir(player.getMaximumAir());
            player.setHealth(ref.attributeValue(MAX_HEALTH));
            player.setFoodLevel(20);
            player.setSaturation(5F);
            player.setExhaustion(0F);
            return ProofTeleport.to(player, target, TeleportCause.PLUGIN);
        }).thenCompose((CompletableFuture<Boolean> teleport) -> teleport).thenCompose((Boolean moved) -> onEntity(ref, () -> {
            player.setGameMode(gameMode);
            player.setVelocity(new Vector());
            player.setFallDistance(0F);
            result.addProperty("ok", moved);
            if (!moved) {
                result.addProperty("refused", "TELEPORT_REFUSED");
            }
            result.add("location", ProofProbe.location(player.getLocation()));
            result.addProperty("gamemode", player.getGameMode().name().toLowerCase(Locale.ROOT));
            result.addProperty("openWindow", player.getOpenInventory().getTopInventory().getType().name());
            return result;
        }));
    }

    private static double decimal(String value) {
        double parsed;
        try {
            parsed = Double.parseDouble(value);
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException("Not a number: " + value);
        }
        if (!Double.isFinite(parsed)) {
            throw new IllegalArgumentException("Not a finite number: " + value);
        }
        return parsed;
    }

    private static <T> CompletableFuture<T> onEntity(PlayerRef player, Supplier<T> task) {
        CompletableFuture<T> result = new CompletableFuture<>();
        boolean accepted = Tasks.runEntity(player, () -> {
            try {
                result.complete(task.get());
            } catch (RuntimeException failure) {
                result.completeExceptionally(failure);
            }
        }, () -> result.completeExceptionally(new IllegalStateException("player left")));
        if (!accepted) {
            result.completeExceptionally(new IllegalStateException("player thread refused the task"));
        }
        return result;
    }

    private static void replyOn(PlayerRef adminRef, Runnable reply) {
        if (adminRef == null) {
            Tasks.s(reply);
        } else {
            Tasks.runEntity(adminRef, reply);
        }
    }

    private static FixtureSender sender(CommandSender admin, PlayerRef adminRef) {
        return new FixtureSender() {
            @Override
            public void send(String text) {
                admin.sendMessage(text);
                if (adminRef == null && !(admin instanceof ConsoleCommandSender)) {
                    Bukkit.getConsoleSender().sendMessage(text);
                }
            }

            @Override
            public PlayerRef player() {
                return adminRef;
            }

            @Override
            public boolean console() {
                return adminRef == null;
            }
        };
    }
}
