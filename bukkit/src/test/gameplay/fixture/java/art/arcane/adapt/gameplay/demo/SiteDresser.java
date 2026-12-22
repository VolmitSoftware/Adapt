package art.arcane.adapt.gameplay.demo;

import java.util.Locale;
import java.util.Optional;

/**
 * Shapes one site's foreground at template build time (CONTRACT-STAGE 10.4 step 3). One class per site,
 * {@code art.arcane.adapt.gameplay.demo.sites.<Pascal>Dresser} with a public no-argument constructor, each in its own
 * file so the site lanes never share one. A site without a dresser builds with {@code "dressed":false}.
 */
public interface SiteDresser {
    String PACKAGE = "art.arcane.adapt.gameplay.demo.sites.";

    /** Runs on the main thread with the site's chunks loaded; all randomness comes from {@code shape.random()}. */
    void dress(SiteShaping shape);

    /** True when the dresser fences the site's pens itself; otherwise site-build puts a plain fence on each pen border. */
    default boolean buildsPens() {
        return false;
    }

    /** {@code meadow-plains} to {@code MeadowPlainsDresser}. */
    static String className(String siteId) {
        StringBuilder name = new StringBuilder(PACKAGE);
        for (String part : siteId.split("-")) {
            name.append(part.substring(0, 1).toUpperCase(Locale.ROOT)).append(part.substring(1));
        }
        return name.append("Dresser").toString();
    }

    /** The site's dresser, or empty when its class is not in this jar. */
    static Optional<SiteDresser> forSite(String siteId) {
        Class<?> type;
        try {
            type = Class.forName(className(siteId), true, SiteDresser.class.getClassLoader());
        } catch (ClassNotFoundException absent) {
            return Optional.empty();
        }
        if (!SiteDresser.class.isAssignableFrom(type)) {
            throw new IllegalStateException(type.getName() + " does not implement SiteDresser");
        }
        try {
            return Optional.of((SiteDresser) type.getDeclaredConstructor().newInstance());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(type.getName() + " has no public no-argument constructor", failure);
        }
    }
}
