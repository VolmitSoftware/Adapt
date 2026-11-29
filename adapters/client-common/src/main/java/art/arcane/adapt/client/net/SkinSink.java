package art.arcane.adapt.client.net;

import art.arcane.adapt.client.protocol.SkinView;

/** Draws server skins over the vanilla chests they belong to. Called on the client thread. */
public interface SkinSink {
    SkinSink NONE = new SkinSink() {
        @Override
        public void open(SkinView skin) {
        }

        @Override
        public void update(SkinView skin) {
        }

        @Override
        public void reset() {
        }
    };

    /** {@code skin} belongs to the next chest container the server opens. */
    void open(SkinView skin);

    /** New content for the open skinned chest of the same skin id. */
    void update(SkinView skin);

    /** The session ended: forget the pending skin. */
    void reset();
}
