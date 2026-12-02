package art.arcane.adapt.client.layer;

/** A render state that carries the layers extracted for its entity this frame. */
public interface LayerCarrier {
    LayerRender.Draw adapt$layers();

    void adapt$layers(LayerRender.Draw draw);
}
