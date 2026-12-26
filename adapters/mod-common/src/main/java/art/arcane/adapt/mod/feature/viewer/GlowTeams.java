package art.arcane.adapt.mod.feature.viewer;

import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.function.Consumer;

/**
 * Moves glow targets in and out of the colour teams only their viewer knows. The client disconnects when the server
 * removes a member from a team the client no longer has them in, so a target on a real team never enters one.
 */
final class GlowTeams {
    private GlowTeams() {
    }

    static boolean onRealTeam(Scoreboard board, String member) {
        return board.getPlayersTeam(member) != null;
    }

    static void enter(PlayerTeam glowTeam, String member, boolean unknown, Consumer<ClientboundSetPlayerTeamPacket> viewer) {
        if (unknown) {
            viewer.accept(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(glowTeam, true));
        }
        viewer.accept(ClientboundSetPlayerTeamPacket.createPlayerPacket(glowTeam, member, ClientboundSetPlayerTeamPacket.Action.ADD));
    }

    static void leave(Scoreboard board, PlayerTeam glowTeam, String member, Consumer<ClientboundSetPlayerTeamPacket> viewer) {
        PlayerTeam realTeam = board.getPlayersTeam(member);
        if (realTeam != null) {
            viewer.accept(ClientboundSetPlayerTeamPacket.createPlayerPacket(realTeam, member, ClientboundSetPlayerTeamPacket.Action.ADD));
            return;
        }
        // The server may have moved the target since, and the client only accepts a removal from the current team.
        viewer.accept(ClientboundSetPlayerTeamPacket.createPlayerPacket(glowTeam, member, ClientboundSetPlayerTeamPacket.Action.ADD));
        viewer.accept(ClientboundSetPlayerTeamPacket.createPlayerPacket(glowTeam, member, ClientboundSetPlayerTeamPacket.Action.REMOVE));
    }
}
