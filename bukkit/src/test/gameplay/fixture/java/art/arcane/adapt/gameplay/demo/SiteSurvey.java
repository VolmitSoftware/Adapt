package art.arcane.adapt.gameplay.demo;

import java.util.List;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

/**
 * Anchor search for an unpinned site (CONTRACT-STAGE 10.10). Owned by the survey lane, which pinned every anchor with its
 * own tools; until it lands this finds no candidates.
 */
public final class SiteSurvey {
    public static final String PENDING = "PENDING";
    public static final String DONE = "DONE";

    private SiteSurvey() {
    }

    public static SiteSurvey start(Plugin plugin, World world, DemoSite site, List<DemoSite> pinned) {
        return new SiteSurvey();
    }

    /** "PENDING <text>" or "DONE <json candidates>". */
    public String poll() {
        return DONE + " []";
    }

    public void cancel() {
    }
}
