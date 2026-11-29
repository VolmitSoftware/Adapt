package art.arcane.adapt.mod.feature.menu;

import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.pack.surface.PackSession;
import art.arcane.adapt.pack.surface.PackSupport;
import art.arcane.adapt.pack.surface.PackSurface;
import art.arcane.adapt.pack.surface.PackWindows;
import art.arcane.adapt.pack.surface.SlotFrame;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.surface.SurfaceSession;
import art.arcane.adapt.pack.surface.SurfaceWindow;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.menu.ChestMenu;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pack windows on Fabric, Forge and NeoForge 26.x servers. Every viewer gets canvases that take the 36 player slots and
 * change title in place; pages without player slots, or with a free player inventory, are plain chests over the live
 * inventory that reopen for a new title. Any other open container window can be retitled in place.
 */
public final class ModPackWindows implements PackWindows {
    private final Map<UUID, SurfaceSession> sessions = new ConcurrentHashMap<>();

    public ModPackWindows() {
        ModPlatform.bus().register(this, PlayerQuitEvent.class, (PlayerQuitEvent event) -> sessions.remove(event.player().uuid()));
    }

    @Override
    public PackSession open(PlayerRef viewer, ChestMenu menu, PackSurface surface) {
        SlotFrame.check(menu, surface);
        ServerPlayer player = Objects.requireNonNull(ModRefs.player(viewer), "viewer is offline");
        SurfaceSession session = new SurfaceSession(new Host(viewer, player), viewer, menu, surface);
        SurfaceSession previous = sessions.get(viewer.uuid());
        if (previous != null && previous.isOpen()) {
            session.adopt(previous);
        }
        sessions.put(viewer.uuid(), session);
        session.render(menu, surface);
        return session;
    }

    @Override
    public boolean retitle(PlayerRef viewer, List<TitleRun> title) {
        ServerPlayer player = ModRefs.player(viewer);
        if (player == null || player.containerMenu == player.inventoryMenu) {
            return false;
        }
        AbstractContainerMenu menu = player.containerMenu;
        player.connection.send(new ClientboundOpenScreenPacket(menu.containerId, menu.getType(), PackStacks.title(title)));
        menu.sendAllDataToRemote();
        return true;
    }

    @Override
    public PackSupport support(PlayerRef viewer) {
        return PackSupport.FULL;
    }

    /** Closes every open pack window, running close callbacks. */
    public void closeAll() {
        for (SurfaceSession session : new ArrayList<>(sessions.values())) {
            session.close();
        }
        sessions.clear();
    }

    /** One viewer's side of their sessions. */
    private final class Host implements SurfaceSession.Host {
        private final PlayerRef viewer;
        private final ServerPlayer player;

        private Host(PlayerRef viewer, ServerPlayer player) {
            this.viewer = viewer;
            this.player = player;
        }

        @Override
        public boolean canvasFor(ChestMenu menu, PackSurface surface) {
            return SlotFrame.wantsCanvas(menu, surface);
        }

        @Override
        public SurfaceWindow openCanvas(int rows, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame, SurfaceSession owner) {
            return PackCanvasWindow.open(player, rows, title, frame, owner);
        }

        @Override
        public SurfaceWindow openChest(ChestMenu menu, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame, SurfaceSession owner) {
            return PackChestWindow.open(player, menu, title, frame, owner);
        }

        @Override
        public void later(Runnable task, int delayTicks) {
            AdaptScheduler scheduler = ModPlatform.scheduler();
            if (scheduler != null) {
                scheduler.runEntity(viewer, task, delayTicks, null);
            }
        }

        @Override
        public long tick() {
            MinecraftServer server = ModPlatform.server();
            return server == null ? 0L : server.getTickCount();
        }

        @Override
        public void forget(SurfaceSession session) {
            sessions.remove(viewer.uuid(), session);
        }

        @Override
        public void cooldown(SlotFrame.Shown shown, SlotLook look, int ticks) {
            player.getCooldowns().addCooldown(PackStacks.dressed(shown.icon(), look), ticks);
        }

        @Override
        public void warn(String message, Throwable failure) {
            ModPlatform.log().error(message, failure);
        }
    }
}
