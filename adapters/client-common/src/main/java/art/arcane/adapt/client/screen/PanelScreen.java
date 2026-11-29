package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.PanelView;

/** An open screen showing one server menu session, as {@link PanelScreens} opens, updates and closes it. */
public interface PanelScreen {
    int sessionId();

    PanelView view();

    /** Shows a newer revision of the same session in place; another session or an older revision is ignored. */
    void apply(PanelView next);

    /** Leaves the close that comes next unreported, for a panel another screen replaces. */
    void markSilent();

    /** Closes without telling the server, for closes the server asked for. */
    void closeSilently();
}
