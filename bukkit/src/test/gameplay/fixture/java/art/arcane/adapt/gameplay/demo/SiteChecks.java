package art.arcane.adapt.gameplay.demo;

import java.util.List;
import org.bukkit.World;

/**
 * The common site checks S1 to S14 (CONTRACT-STAGE 10.10). Owned by the survey lane; until it lands this runs no checks,
 * so site-build reports an empty {@code checks} object.
 */
public final class SiteChecks {
    private SiteChecks() {
    }

    public enum Phase {
        PRE, POST
    }

    public record Check(String id, boolean ok, String detail) {
    }

    public static List<Check> run(World world, DemoSite site, Phase phase) {
        return List.of();
    }
}
