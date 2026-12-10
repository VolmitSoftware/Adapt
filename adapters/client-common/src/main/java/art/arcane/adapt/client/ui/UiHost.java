package art.arcane.adapt.client.ui;

/** Opens and closes Adapt screens and reaches the client services screens need. */
public interface UiHost {
    void open(UiScreen screen);

    /** Closes the open Adapt screen, if any. */
    void close();

    /** The open Adapt screen, or null. */
    UiScreen current();

    /** Plays the button click through the client's sound settings. */
    void playClick();

    /** Plays the quiet chime of an ability coming off cooldown. */
    default void playReady() {
    }

    String clipboard();

    void setClipboard(String text);

    /** The text for a translation key in the client's language, or the key when there is none. */
    String translate(String key);

    /** Resolves a native notice component to styled drawing text, or null when it cannot be read. */
    default String resolveNoticeComponent(String componentJson) {
        return null;
    }
}
