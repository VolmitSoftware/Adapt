package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.theme.ToneRule;
import art.arcane.adapt.client.ui.kit.Snackbar;
import art.arcane.adapt.client.ui.kit.UiRamp;
import art.arcane.adapt.client.ui.kit.UiTheme;

/** Colours the Adapt screens share on top of the kit theme, all ink that reads on the current tone's paper. */
final class Palette {
    private Palette() {
    }

    /** A gain, a kept level, learned: moss ink. */
    static int good() {
        return Snackbar.successColor();
    }

    /** A loss or a refusal: wine ink. */
    static int bad() {
        return Snackbar.failureColor();
    }

    /** A lock or a cost not yet met: gold ink. */
    static int lock() {
        return UiRamp.gold(0);
    }

    static int muted() {
        return UiTheme.current().textMuted();
    }

    /** The darkest paper a skill's colour is written on; skill inks keep text contrast against it. */
    static int paper() {
        return UiTheme.current().surface();
    }

    /** An opaque ink for a skill's 0xRRGGBB colour in the current tone; see {@link SkillInk}. */
    static int accent(int rgb) {
        return ToneRule.toned(0xFF000000 | SkillInk.of(rgb));
    }
}
