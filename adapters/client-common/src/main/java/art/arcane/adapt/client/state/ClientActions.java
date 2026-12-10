package art.arcane.adapt.client.state;

import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.platform.menu.ClickKind;

import java.util.Objects;

/**
 * Typed client requests. Each returns false without sending when no session is negotiated or the frame could not be
 * sent; the server validates every request and answers with fresh state or {@code Feedback}.
 */
public final class ClientActions {
    private final ClientState state;
    private final ClientFrameSender sender;

    public ClientActions(ClientState state, ClientFrameSender sender) {
        this.state = Objects.requireNonNull(state, "state");
        this.sender = Objects.requireNonNull(sender, "sender");
    }

    /** Learns {@code adaptationId} up to {@code level}, as shown in the current catalog. */
    public boolean learn(String adaptationId, int level) {
        CatalogView catalog = state.catalog();
        return catalog != null && send(new ClientFrame.Learn(adaptationId, level, catalog.revision()));
    }

    /** Unlearns {@code adaptationId} down to {@code level}, as shown in the current catalog. */
    public boolean unlearn(String adaptationId, int level) {
        CatalogView catalog = state.catalog();
        return catalog != null && send(new ClientFrame.Unlearn(adaptationId, level, catalog.revision()));
    }

    public boolean setPreference(PreferenceOwner owner, String ownerId, String preferenceId, String value) {
        return send(new ClientFrame.SetPreference(owner, ownerId, preferenceId, value));
    }

    /** Resets every preference of one skill or adaptation. */
    public boolean resetPreference(PreferenceOwner owner, String ownerId) {
        return send(new ClientFrame.ResetPreference(owner, ownerId));
    }

    public boolean open(Route route) {
        return send(new ClientFrame.Open(route));
    }

    /** Asks the server to start a mutation led by {@code skillId}; it answers with its partner picker. */
    public boolean mutate(String skillId) {
        return send(new ClientFrame.Mutate(skillId));
    }

    /** Asks for the spread of {@code lead} with {@code partner}, empty for none; the server answers with its preview. */
    public boolean previewMutation(String lead, String partner) {
        return send(new ClientFrame.MutationRequest(lead, partner, false));
    }

    /** Asks the server to merge {@code lead} with {@code partner}; it checks every rule again. */
    public boolean confirmMutation(String lead, String partner) {
        return send(new ClientFrame.MutationRequest(lead, partner, true));
    }

    /** Asks the server to undo the mutation {@code skillId}; it answers only for a player in debug mode or an admin. */
    public boolean unmutate(String skillId) {
        return send(new ClientFrame.Unmutate(skillId));
    }

    /**
     * Asks the server to masterwork {@code skillId}; it checks the permission and every rule again. Sends nothing to a
     * server older than {@link ClientProtocol#MASTERWORK_VERSION}.
     */
    public boolean masterwork(String skillId) {
        return state.version() >= ClientProtocol.MASTERWORK_VERSION && send(new ClientFrame.Masterwork(skillId));
    }

    /**
     * Asks the server to undo the masterwork of {@code skillId}; it answers only for a player in debug mode. Sends
     * nothing to a server older than {@link ClientProtocol#MASTERWORK_PAGE_VERSION}.
     */
    public boolean unmasterwork(String skillId) {
        return state.version() >= ClientProtocol.MASTERWORK_PAGE_VERSION && send(new ClientFrame.Unmasterwork(skillId));
    }

    /**
     * Asks the server to buy the Mastery {@code masteryId} of {@code skillId}, or its capstone for an empty id. Sends
     * nothing to a server older than {@link ClientProtocol#MASTERIES_VERSION}.
     */
    public boolean buyMastery(String skillId, String masteryId) {
        return state.version() >= ClientProtocol.MASTERIES_VERSION && send(new ClientFrame.BuyMastery(skillId, masteryId));
    }

    /**
     * Asks the server to open the own menu of the bought Mastery {@code masteryId} of {@code skillId}. Sends nothing to
     * a server older than {@link ClientProtocol#MASTERY_MENU_VERSION}.
     */
    public boolean openMastery(String skillId, String masteryId) {
        return state.version() >= ClientProtocol.MASTERY_MENU_VERSION && send(new ClientFrame.OpenMastery(skillId, masteryId));
    }

    public boolean panelClick(int sessionId, int revision, int slot, ClickKind click) {
        return send(new ClientFrame.PanelClick(sessionId, revision, slot, click));
    }

    public boolean panelInput(int sessionId, int revision, int slot, String text) {
        return send(new ClientFrame.PanelInput(sessionId, revision, slot, text));
    }

    /** Sends the text typed into the field of skinned chest {@code skinId} whose button is {@code slot}. */
    public boolean skinInput(int skinId, int slot, String text) {
        return send(new ClientFrame.SkinInput(skinId, slot, text));
    }

    public boolean panelClosed(int sessionId) {
        return send(new ClientFrame.PanelClosed(sessionId));
    }

    private boolean send(ClientFrame frame) {
        return state.negotiated() && sender.send(frame);
    }
}
