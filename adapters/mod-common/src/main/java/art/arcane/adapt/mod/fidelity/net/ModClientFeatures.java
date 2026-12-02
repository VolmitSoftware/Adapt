package art.arcane.adapt.mod.fidelity.net;

import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.platform.entity.PlayerRef;

/** The client features each player negotiated, from the session's capability mask. */
public final class ModClientFeatures implements ClientFeatures {
    @Override
    public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return viewer != null && feature != null && FidelityChannels.has(viewer.uuid(), FidelityProtocol.bit(feature));
    }
}
