package art.arcane.adapt.client.panel;

import art.arcane.adapt.client.protocol.PanelLayout;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.screen.PanelScreen;
import art.arcane.adapt.client.screen.ScreenRouter;
import art.arcane.adapt.client.screen.ThemedPanelScreen;
import art.arcane.adapt.client.ui.UiHost;
import art.arcane.adapt.client.ui.UiScreen;
import art.arcane.adapt.client.ui.kit.Popover;
import art.arcane.adapt.client.ui.kit.UiMotion;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.ui.kit.UiTheme;

import java.util.Objects;

/**
 * Opens, updates and closes native panels for the server's panel frames. Call from the client thread. Closes the
 * server asked for (and panels replaced by a new session) are not reported back through {@link PanelActions#closed}.
 * With the Adapt pages' router a dressed LIST or FORM view opens as a {@link ThemedPanelScreen}, every other view on
 * the generic {@link NativePanelScreen}; a revision that changes which one a session needs swaps the screen.
 */
public final class PanelScreens {
    private final UiHost host;
    private final PanelActions actions;
    private final UiMotion motion;
    private final ScreenRouter router;

    /** Panels that are always generic, as for the preview. */
    public PanelScreens(UiHost host, PanelActions actions) {
        this(host, actions, UiMotion.system(), null);
    }

    /** {@code router} opens dressed views as Adapt pages; null keeps every panel generic. */
    public PanelScreens(UiHost host, PanelActions actions, UiMotion motion, ScreenRouter router) {
        this.host = Objects.requireNonNull(host, "host");
        this.actions = Objects.requireNonNull(actions, "actions");
        this.motion = Objects.requireNonNull(motion, "motion");
        this.router = router;
    }

    /** Whether {@code view} opens as a themed page: it carries a dress, lists or forms, and there are pages to open it on. */
    public boolean dresses(PanelView view) {
        return router != null && view.dress() != null && view.layout() != PanelLayout.GRID;
    }

    /** Shows {@code view}; a panel of the same session already open is updated in place instead. */
    public void open(PanelView view) {
        PanelScreen current = current();
        if (current != null && current.sessionId() == view.sessionId()) {
            update(view);
            return;
        }
        if (current != null) {
            current.markSilent();
        }
        host.open(create(view));
    }

    /** Updates the open panel of {@code view}'s session; ignored when that panel is no longer open. */
    public void update(PanelView view) {
        PanelScreen current = current();
        if (current == null || current.sessionId() != view.sessionId() || view.revision() < current.view().revision()) {
            return;
        }
        if (dresses(view) == (current instanceof NativePanelScreen)) {
            current.markSilent();
            host.open(create(view));
            return;
        }
        current.apply(view);
    }

    /** Closes the panel of {@code sessionId} if it is open, without reporting the close to the server. */
    public void close(int sessionId) {
        PanelScreen current = current();
        if (current != null && current.sessionId() == sessionId) {
            current.closeSilently();
        }
    }

    /** Closes any open panel without reporting it, for a disconnect or a withdrawn capability. */
    public void reset() {
        PanelScreen current = current();
        if (current != null) {
            current.closeSilently();
        }
    }

    /** The open panel, generic or themed, or null. */
    public PanelScreen current() {
        UiScreen screen = host.current();
        return screen instanceof PanelScreen panel ? panel : null;
    }

    private UiScreen create(PanelView view) {
        if (!dresses(view)) {
            return new NativePanelScreen(view, actions, UiTheme.current(), motion);
        }
        return new ThemedPanelScreen(router, view, (ThemedPanelScreen page) -> new PanelInputs(new PageOwner(page), actions));
    }

    /** What a themed page's inputs read from it. */
    private final class PageOwner implements PanelInputs.Owner {
        private final ThemedPanelScreen page;

        private PageOwner(ThemedPanelScreen page) {
            this.page = page;
        }

        @Override
        public PanelView view() {
            return page.view();
        }

        @Override
        public UiHost host() {
            return host;
        }

        @Override
        public long now() {
            return page.motion().now();
        }

        @Override
        public void openOverlay(Popover popover) {
            page.openOverlay(popover);
        }

        @Override
        public void closeOverlay(Popover popover) {
            page.closeOverlay(popover);
        }

        @Override
        public UiRect anchor(int slot) {
            return page.anchorOf(slot);
        }
    }
}
