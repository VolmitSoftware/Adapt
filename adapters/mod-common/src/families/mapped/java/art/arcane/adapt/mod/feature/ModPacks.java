package art.arcane.adapt.mod.feature;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.command.AdaptCommands;
import art.arcane.adapt.platform.permission.PermissionHost;

/**
 * No Adapt resource pack on 1.20.1 and 1.21.1: the pack is made for 26.1 to 26.3 clients (pack formats 84 to 97) and
 * their item components, so players without the Adapt client mod keep the chest menus and nothing is offered.
 */
public final class ModPacks {
    private ModPacks() {
    }

    /** The {@code /adapt} command tree without {@code /adapt pack}. */
    public static AdaptCommands commands() {
        return AdaptCommands.withoutPack();
    }

    public static HostMenus menus(HostMenus chests) {
        return chests;
    }

    public static void registerPermissionDefaults(PermissionHost permissions) {
    }

    public static void start(AdaptCore core) {
    }

    public static void stop(AdaptCore core) {
    }
}
