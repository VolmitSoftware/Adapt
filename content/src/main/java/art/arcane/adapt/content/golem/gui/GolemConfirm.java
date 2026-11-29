package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.value.Id;

public final class GolemConfirm {
  static final String SKIN = "golemancy:confirm";
  static final int YES_SLOT = -4;
  static final int NO_SLOT = 1;
  /** The answers' row; the free row above it lets a long question wrap. */
  static final int ANSWER_ROW = 2;
  private GolemConfirm() {
  }

  public static void open(
      PlayerRef player,
      String title,
      String message,
      Runnable onConfirm,
      Runnable onCancel
  ) {
    if (player == null) {
      return;
    }

    if (!AdaptApi.scheduler().isTickThread()) {
      AdaptApi.scheduler().runEntity(player, () -> open(player, title, message, onConfirm, onCancel));
      return;
    }

    GolemWindow w = new GolemWindow(player);
    GolemTheme.apply(w, "golemancy-confirm");
    w.setViewportHeight(3);
    w.setLayout(MenuLayout.LIST);
    w.setSkin(SKIN);
    String action = title == null ? Text.key("adapt.gui.common.confirm").resolve() : title;
    String question = message == null ? Text.key("adapt.gui.common.apply_change").resolve() : message;
    String cancel = Text.key("adapt.gui.common.cancel").resolve();

    w.setElement(0, 0, GolemTheme.element("confirm-msg", Id.minecraft("paper"), "gui", "confirmation", "message")
        .setName(TextFormat.WHITE + action)
        .addLore(TextFormat.GRAY + question)
        .setCell(MenuSkin.Cell.of(MenuSkin.Role.NONE))
        .setRole(MenuRole.HEADER));
    w.setLabel("message", -4, 4, 0, question, MenuSkin.Tone.PLAIN, MenuSkin.Align.CENTER);

    w.setElement(YES_SLOT, ANSWER_ROW, GolemTheme.element("confirm-yes", Id.minecraft("lime_stained_glass_pane"), "gui", "confirmation", "confirm")
        .setName(TextFormat.GREEN + Text.key("adapt.gui.common.confirm").resolve())
        .setHint(MenuHint.destructive(Text.key("adapt.gui.common.confirm").resolve()))
        .setCell(new MenuSkin.Cell(MenuSkin.Role.BUTTON, MenuSkin.Tone.BROKEN, ""))
        .setRole(MenuRole.ACTION)
        .onLeftClick((MenuClick e) -> {
          w.close();
          if (onConfirm != null) {
            onConfirm.run();
          }
        }));

    w.setLabel("yes", YES_SLOT + 1, YES_SLOT + 3, ANSWER_ROW, action, MenuSkin.Tone.BROKEN, MenuSkin.Align.LEFT);

    w.setElement(NO_SLOT, ANSWER_ROW, GolemTheme.element("confirm-no", Id.minecraft("red_stained_glass_pane"), "gui", "confirmation", "cancel")
        .setName(TextFormat.RED + cancel)
        .setRole(MenuRole.ACTION)
        .onLeftClick((MenuClick e) -> {
          w.close();
          if (onCancel != null) {
            onCancel.run();
          }
        }));

    w.setLabel("no", NO_SLOT + 1, NO_SLOT + 3, ANSWER_ROW, cancel, MenuSkin.Tone.PLAIN, MenuSkin.Align.LEFT);

    w.setTitle(TextFormat.GRAY + Text.key("adapt.gui.common.confirm").resolve());
    w.open();
  }
}
