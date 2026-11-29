package art.arcane.adapt.mod.feature;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.command.AdaptCommands;
import art.arcane.adapt.command.CommandPack;
import art.arcane.adapt.mod.feature.menu.ModPackPrompts;
import art.arcane.adapt.mod.feature.menu.ModPackWindows;
import art.arcane.adapt.mod.network.ModPackLink;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.pack.DeliveredResources;
import art.arcane.adapt.pack.link.PackAudience;
import art.arcane.adapt.pack.link.PackDelivery;
import art.arcane.adapt.pack.link.PackLink;
import art.arcane.adapt.pack.menu.PackMenuHost;
import art.arcane.adapt.pack.runtime.PackBuilds;
import art.arcane.adapt.pack.runtime.PackReleases;
import art.arcane.adapt.pack.screen.PackClock;
import art.arcane.adapt.pack.screen.PackScreens;
import art.arcane.adapt.pack.screen.ServerPackBackend;
import art.arcane.adapt.platform.permission.PermissionDefault;
import art.arcane.adapt.platform.permission.PermissionHost;
import art.arcane.adapt.util.common.scheduling.Tasks;
import net.minecraft.server.MinecraftServer;

import java.util.List;

/**
 * The Adapt resource pack on a mod server, for players whose client has no Adapt mod: the pack is baked here, offered
 * through {@link ModPackLink} by the same {@link PackDelivery} Bukkit runs, and its viewers get book pages through
 * {@link ModPackWindows}. Players with the Adapt client mod never get it. Targets the pack cannot serve replace this
 * class with one that offers nothing.
 */
public final class ModPacks {
    private static volatile PackBuilds builds;

    private ModPacks() {
    }

    /** The {@code /adapt} command tree, {@code /adapt pack} included. */
    public static AdaptCommands commands() {
        return new AdaptCommands();
    }

    /** The menus pack viewers see, over {@code chests} for everyone else; installs the pack screens. Call once. */
    public static HostMenus menus(HostMenus chests) {
        ModPackWindows windows = new ModPackWindows();
        PackMenuHost menus = new PackMenuHost(chests, windows, PackAudience.DELIVERED, new DeliveredResources());
        ServerPackBackend backend = new ServerPackBackend();
        AdaptPorts.install(PackScreens.class, new PackScreens(menus, backend, backend, new ModPackPrompts(), PackClock.SERVER,
                PackScreens.Speaker.SERVER));
        ModHosts.onServerStopping((MinecraftServer server) -> windows.closeAll());
        return menus;
    }

    /** The pack permissions with the defaults plugin.yml gives them on Bukkit. */
    public static void registerPermissionDefaults(PermissionHost permissions) {
        permissions.register(CommandPack.PERMISSION, "Allows asking for the Adapt resource pack again", PermissionDefault.TRUE);
        permissions.register(PackDelivery.OPTIONAL_PERMISSION, "Gets the Adapt resource pack as optional while pack.required is on",
                PermissionDefault.FALSE);
    }

    /** Bakes the pack and starts offering it; call once {@code core} runs. */
    public static void start(AdaptCore core) {
        AdaptPorts.install(PackLink.class, ModPackLink.LINK);
        core.getRegistrar().register(ModPackLink.LINK);
        String adapt = core.getPlatform().host().adaptVersion();
        builds = PackBuilds.install(core.assets(), adapt, Tasks::a);
        PackDelivery.start(() -> List.of(ModPacks.class.getClassLoader()),
                PackReleases.of(AdaptConfig.get().getPack().getReleaseUrl(), adapt, PackReleases.stockSha1(ModPacks.class)));
    }

    /** Stops offering and baking; call before {@code core} stops. */
    public static void stop(AdaptCore core) {
        PackDelivery.stop();
        PackBuilds running = builds;
        builds = null;
        if (running != null) {
            running.uninstall();
        }
        core.getRegistrar().unregister(ModPackLink.LINK);
        AdaptPorts.uninstall(PackLink.class);
    }
}
