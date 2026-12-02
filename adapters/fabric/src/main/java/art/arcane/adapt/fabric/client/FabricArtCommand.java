package art.arcane.adapt.fabric.client;

import art.arcane.adapt.client.art.ArtPreview;
import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;

/** Registers the {@code /adaptart} preview command as a client command when previews are enabled. */
final class FabricArtCommand {
    private FabricArtCommand() {
    }

    static void register() {
        if (!ArtPreview.enabled()) {
            return;
        }
        ClientCommandRegistrationCallback.EVENT.register((CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext context) ->
                dispatcher.register(ArtPreview.command((FabricClientCommandSource source, String line) -> source.sendFeedback(Component.literal(line)))));
    }
}
