package art.arcane.adapt.mod.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.concurrent.CompletableFuture;

/**
 * Argument types and suggestions for Adapt's command trees. The server converts each registered tree and refuses raw
 * Brigadier argument types and suggestion providers, so these hand out the serializable kinds it accepts.
 */
public final class ModCommandArguments {
    private ModCommandArguments() {
    }

    /** Completes the argument being typed for a command source. */
    @FunctionalInterface
    public interface Completer {
        CompletableFuture<Suggestions> complete(CommandSourceStack source, SuggestionsBuilder builder);
    }

    public static ArgumentType<String> greedyString() {
        return StringArgument.greedyString();
    }

    public static String string(CommandContext<?> context, String name) {
        return StringArgument.getString(context, name);
    }

    /** Suggestions computed on the server for the player typing, or the console when no player is. */
    public static SuggestionProvider<CommandSourceStack> suggestions(Completer completer) {
        ServerOnlyCustomSuggestion suggestion = (MinecraftServer server, CommandContext<? extends SuggestionContext> context, SuggestionsBuilder builder) ->
                completer.complete(source(server, context.getSource()), builder);
        return suggestion.toBrigadier();
    }

    private static CommandSourceStack source(MinecraftServer server, SuggestionContext context) {
        return context.entity() instanceof ServerPlayer player ? player.createCommandSourceStack() : server.createCommandSourceStack();
    }
}
