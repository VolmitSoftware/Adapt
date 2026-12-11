package art.arcane.adapt.mod.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;

import java.util.concurrent.CompletableFuture;

/** Argument types and suggestions for Adapt's command trees: plain Brigadier ones, which these versions send as they are. */
public final class ModCommandArguments {
    private ModCommandArguments() {
    }

    /** Completes the argument being typed for a command source. */
    @FunctionalInterface
    public interface Completer {
        CompletableFuture<Suggestions> complete(CommandSourceStack source, SuggestionsBuilder builder);
    }

    public static ArgumentType<String> greedyString() {
        return StringArgumentType.greedyString();
    }

    public static String string(CommandContext<?> context, String name) {
        return StringArgumentType.getString(context, name);
    }

    public static SuggestionProvider<CommandSourceStack> suggestions(Completer completer) {
        return (CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) -> completer.complete(context.getSource(), builder);
    }
}
