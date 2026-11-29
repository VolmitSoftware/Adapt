package art.arcane.adapt.gameplay;

import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;

/** Names the burner server's studio actor after the first player without the {@code AQA} prefix who joins. */
public final class StudioActorFixture {
    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onJoin(PlayerJoinEvent event) {
        Fixtures.claimStudioActor(event.player().name());
    }
}
