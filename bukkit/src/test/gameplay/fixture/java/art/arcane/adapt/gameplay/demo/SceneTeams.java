package art.arcane.adapt.gameplay.demo;

import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * The scoreboard teams that hide the filmed players' name tags. The second player shares the actor's team, which also
 * keeps the actor's wolves and sword sweeps off them.
 */
final class SceneTeams {
    private static final String TEAM = "adaptdemo";
    private static final String RIVAL_TEAM = "adaptdemorival";
    /** Scenes whose ability spares team mates and is shown on the second player. */
    private static final Set<String> RIVAL_SCENES = Set.of("scenarios/abilities/axes.json#blocking-3",
            "scenarios/abilities/blocking.json#brewing-3");

    private SceneTeams() {
    }

    static String of(boolean opponent, String sceneKey) {
        return opponent && sceneKey != null && RIVAL_SCENES.contains(sceneKey) ? RIVAL_TEAM : TEAM;
    }

    static void join(Player player, boolean opponent, String sceneKey) {
        String name = of(opponent, sceneKey);
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
        Team team = scoreboard.getTeam(name);
        if (team == null) {
            team = scoreboard.registerNewTeam(name);
        }
        team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        team.addEntry(player.getName());
    }
}
