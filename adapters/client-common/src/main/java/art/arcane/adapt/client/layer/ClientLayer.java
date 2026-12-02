package art.arcane.adapt.client.layer;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;

/**
 * One static layer on an entity: its id, number, packed RGB tint ({@code -1} none), carried item id (null none), the
 * wall-clock millisecond it ends and how it draws.
 */
public record ClientLayer(Id layer, int value, int color, Id item, long expiresAt, LayerLook look) {
}
