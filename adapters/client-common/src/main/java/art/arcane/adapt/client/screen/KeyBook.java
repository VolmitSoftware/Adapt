package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.UiMouseButton;

import java.util.List;

/** The key bindings as the book's key page shows them, read from the game's key mappings each time. */
public interface KeyBook {
    /**
     * One binding: its category's name, its own name, its key as Controls writes it, whether it is at its default, and
     * whether another binding of its skill holds the same key of its own.
     */
    record Entry(String id, String category, String name, String key, boolean standard, boolean conflict) {
    }

    List<Entry> entries();

    /** The bindings that activate the adaptation {@code owner}, including those of a signature its slot holds. */
    List<Entry> entries(String owner);

    /** Binds the key of the key event the page just took; false for a modifier key, which waits for its release. */
    boolean bindPressed(String id);

    /** Binds a modifier key released with no other key pressed beside it; false when none is waiting. */
    boolean bindReleased(String id);

    /** Binds a mouse button with the modifier held beside it; false for a button no mapping can hold. */
    boolean bindMouse(String id, UiMouseButton button);

    void reset(String id);
}
