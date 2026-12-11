package art.arcane.adapt.client.ui;

import art.arcane.adapt.mod.platform.ModText;
import art.arcane.adapt.mod.platform.text.ComponentJson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;

import java.util.Optional;

public final class MinecraftUiHost implements UiHost {
    private final MinecraftUiInput input = new MinecraftUiInput();
    private MinecraftUiScreen shown;

    @Override
    public void open(UiScreen screen) {
        MinecraftScreens.show(new MinecraftUiScreen(this, input, screen));
    }

    @Override
    public void close() {
        if (shown != null) {
            shown.onClose();
        }
    }

    @Override
    public UiScreen current() {
        return shown == null ? null : shown.content();
    }

    @Override
    public void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
    }

    @Override
    public void playReady() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.AMETHYST_BLOCK_CHIME), 1.6F, 0.45F));
    }

    @Override
    public String clipboard() {
        return Minecraft.getInstance().keyboardHandler.getClipboard();
    }

    @Override
    public void setClipboard(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
    }

    @Override
    public String translate(String key) {
        return Language.getInstance().getOrDefault(key);
    }

    @Override
    public String resolveNoticeComponent(String componentJson) {
        Component component = ComponentJson.component(componentJson);
        if (component == null) {
            return null;
        }
        MutableComponent resolved = Component.empty();
        component.visitUnbounded((Style style, String text) -> {
            resolved.append(Component.literal(text).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return ModText.legacy(resolved);
    }

    void shown(MinecraftUiScreen screen) {
        shown = screen;
    }

    void hidden(MinecraftUiScreen screen) {
        if (shown == screen) {
            shown = null;
        }
    }
}
