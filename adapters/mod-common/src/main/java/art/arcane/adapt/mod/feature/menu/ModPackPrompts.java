package art.arcane.adapt.mod.feature.menu;

import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.ModText;
import art.arcane.adapt.pack.surface.PackPrompts;
import art.arcane.adapt.pack.surface.PromptValues;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.input.InputControl;
import net.minecraft.server.dialog.input.NumberRangeInput;
import net.minecraft.server.dialog.input.SingleOptionInput;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/**
 * Pack prompts as vanilla Dialogs over the open window, which stays open on both sides. Escape is off, so exactly one
 * of Confirm and Cancel answers, through a custom click action that {@code PackPromptClickHooks} hands to
 * {@link #clicked} on the server thread.
 */
public final class ModPackPrompts implements PackPrompts {
    static final Identifier ANSWER = Identifier.fromNamespaceAndPath("adapt", "pack_prompt");
    private static final String VALUE = "value";
    private static final String TOKEN = "token";
    private static final String CANCEL = "cancel";
    private static final int INPUT_WIDTH = 200;
    private static final int BUTTON_WIDTH = 100;
    private static final int NUMBER_LENGTH = 32;
    private static volatile ModPackPrompts active;

    private final PromptLedger<CompoundTag> ledger = new PromptLedger<>();

    public ModPackPrompts() {
        ModPlatform.bus().register(this, PlayerQuitEvent.class, (PlayerQuitEvent event) -> ledger.forget(event.player().uuid()));
        active = this;
    }

    /** Handles a custom click action on the server thread; true when it answered a pack prompt. */
    public static boolean clicked(ServerPlayer player, Identifier id, Optional<Tag> payload) {
        ModPackPrompts prompts = active;
        if (prompts == null || player == null || !ANSWER.equals(id)) {
            return false;
        }
        Optional<CompoundTag> values = payload.flatMap(Tag::asCompound);
        values.ifPresent((CompoundTag tag) -> prompts.ledger.answer(player.getUUID(), tag.getIntOr(TOKEN, -1), tag.getBooleanOr(CANCEL, false), tag));
        return true;
    }

    @Override
    public boolean available(PlayerRef viewer) {
        return viewer != null && viewer.isOnline();
    }

    @Override
    public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answer, Runnable cancelled) {
        int limit = Math.max(1, maxLength);
        String initial = PromptValues.clip(current == null ? "" : current, limit);
        TextInput input = new TextInput(INPUT_WIDTH, label(title), false, initial, limit, Optional.empty());
        show(viewer, title, input, (CompoundTag values) -> answer.accept(PromptValues.clip(values.getStringOr(VALUE, ""), maxLength)), cancelled);
    }

    @Override
    public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step, DoubleConsumer answer,
                       Runnable cancelled) {
        if (min == null || max == null || min >= max) {
            TextInput input = new TextInput(INPUT_WIDTH, label(title), false, PromptNumbers.format(current), NUMBER_LENGTH, Optional.empty());
            show(viewer, title, input, (CompoundTag values) -> {
                Double value = PromptValues.number(values.getStringOr(VALUE, ""), min, max);
                if (value == null) {
                    number(viewer, title, current, min, max, step, answer, cancelled);
                } else {
                    answer.accept(value);
                }
            }, cancelled);
            return;
        }
        float initial = (float) Math.max(min, Math.min(max, current));
        Optional<Float> stepping = step == null || step <= 0.0D ? Optional.empty() : Optional.of(step.floatValue());
        NumberRangeInput.RangeInfo range = new NumberRangeInput.RangeInfo(min.floatValue(), max.floatValue(), Optional.of(initial), stepping);
        NumberRangeInput input = new NumberRangeInput(INPUT_WIDTH, label(title), "options.generic_value", range);
        show(viewer, title, input, (CompoundTag values) -> answer.accept(values.getFloatOr(VALUE, initial)), cancelled);
    }

    @Override
    public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answer, Runnable cancelled) {
        List<SingleOptionInput.Entry> entries = new ArrayList<>(options.size());
        for (int index = 0; index < options.size(); index++) {
            entries.add(new SingleOptionInput.Entry(Integer.toString(index), Optional.of(label(options.get(index))), index == current));
        }
        SingleOptionInput input = new SingleOptionInput(INPUT_WIDTH, entries, label(title), false);
        show(viewer, title, input, (CompoundTag values) -> {
            int picked = PromptNumbers.index(values.getStringOr(VALUE, ""), options.size());
            answer.accept(picked < 0 ? current : picked);
        }, cancelled);
    }

    private void show(PlayerRef viewer, String title, InputControl control, Consumer<CompoundTag> answer, Runnable cancelled) {
        ServerPlayer player = ModRefs.player(viewer);
        if (player == null) {
            return;
        }
        int token = ledger.open(viewer.uuid(), answer, cancelled);
        CommonDialogData common = new CommonDialogData(label(title), Optional.empty(), false, false, DialogAction.CLOSE, List.of(),
                List.of(new Input(VALUE, control)));
        ConfirmationDialog dialog = new ConfirmationDialog(common, button(AdaptLanguage.text(GuiMessages.CONFIRM), token, false),
                button(AdaptLanguage.text(GuiMessages.CANCEL), token, true));
        player.connection.send(new ClientboundShowDialogPacket(Holder.<Dialog>direct(dialog)));
    }

    private static ActionButton button(String label, int token, boolean cancel) {
        CompoundTag additions = new CompoundTag();
        additions.putInt(TOKEN, token);
        additions.putBoolean(CANCEL, cancel);
        return new ActionButton(new CommonButtonData(label(label), BUTTON_WIDTH), Optional.of(new CustomAll(ANSWER, Optional.of(additions))));
    }

    private static Component label(String markup) {
        return ModText.component(markup);
    }
}
