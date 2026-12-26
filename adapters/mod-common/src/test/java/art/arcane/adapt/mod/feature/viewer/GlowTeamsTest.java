package art.arcane.adapt.mod.feature.viewer;

import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GlowTeamsTest {
    private static final String TARGET = "Target";
    private final Scoreboard client = new Scoreboard();
    private final Scoreboard server = new Scoreboard();
    private final PlayerTeam glow = new PlayerTeam(new Scoreboard(), "adapt_glow_gold");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void targetWithoutTeamGetsTheColourAndLosesItAgain() {
        assertFalse(GlowTeams.onRealTeam(server, TARGET));
        GlowTeams.enter(glow, TARGET, true, this::receive);
        assertEquals("adapt_glow_gold", clientTeam());

        GlowTeams.leave(server, glow, TARGET, this::receive);

        assertNull(clientTeam());
    }

    @Test
    void targetThatJoinsATeamKeepsItWhenTheGlowEnds() {
        GlowTeams.enter(glow, TARGET, true, this::receive);
        PlayerTeam red = join("red");
        assertTrue(GlowTeams.onRealTeam(server, TARGET));

        GlowTeams.leave(server, glow, TARGET, this::receive);

        assertEquals("red", clientTeam());
        leaveTeam(red);
        assertNull(clientTeam());
    }

    @Test
    void targetThatJoinedAndLeftATeamEndsWithoutOne() {
        GlowTeams.enter(glow, TARGET, true, this::receive);
        leaveTeam(join("red"));

        GlowTeams.leave(server, glow, TARGET, this::receive);

        assertNull(clientTeam());
    }

    private PlayerTeam join(String name) {
        PlayerTeam team = server.addPlayerTeam(name);
        server.addPlayerToTeam(TARGET, team);
        receive(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true));
        return team;
    }

    private void leaveTeam(PlayerTeam team) {
        server.removePlayerFromTeam(TARGET, team);
        receive(ClientboundSetPlayerTeamPacket.createPlayerPacket(team, TARGET, ClientboundSetPlayerTeamPacket.Action.REMOVE));
    }

    private String clientTeam() {
        PlayerTeam team = client.getPlayersTeam(TARGET);
        return team == null ? null : team.getName();
    }

    /** Applies a team packet the way the game client does, which throws on a removal from the wrong team. */
    private void receive(ClientboundSetPlayerTeamPacket change) {
        PlayerTeam team = change.getTeamAction() == ClientboundSetPlayerTeamPacket.Action.ADD
                ? client.addPlayerTeam(change.getName()) : client.getPlayerTeam(change.getName());
        for (String member : change.getPlayers()) {
            if (change.getPlayerAction() == ClientboundSetPlayerTeamPacket.Action.ADD) {
                client.addPlayerToTeam(member, team);
            } else {
                client.removePlayerFromTeam(member, team);
            }
        }
    }
}
