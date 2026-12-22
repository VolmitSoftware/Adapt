package art.arcane.adapt.neoforge;

import art.arcane.adapt.mod.platform.ModPermissionHost;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;

final class NeoForgePermissionDefaults {
    private NeoForgePermissionDefaults() {
    }

    static PermissionNode.PermissionResolver<Boolean> resolver(String name) {
        return (target, id, context) -> {
            var player = target == null ? null : target.player();
            return player != null && ModPermissionHost.fallback(player, name);
        };
    }
}
