package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.entity.PlayerRef;

/** How Crafting says no: the missing thing on the action bar and the dispenser click its stations and Backpack use. */
public final class CraftingRefusals {
  public static final String ONE_AT_A_TIME = "adapt.crafting.refusal.one_at_a_time";
  public static final String NOTHING_TO_COMPACT = "adapt.crafting.refusal.nothing_to_compact";
  public static final String NOT_READY = "adapt.crafting.refusal.not_ready";
  public static final String LEVELS = "adapt.crafting.refusal.levels";
  public static final String TOO_HUNGRY = "adapt.crafting.refusal.too_hungry";

  private CraftingRefusals() {
  }

  public static void refuse(SimpleAdaptation<?> owner, PlayerRef player, Text reason) {
    HudStatus.show(player, owner, reason);
    Fx.now(owner, player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
        .sound(Sounds.BLOCK_DISPENSER_FAIL, 0.4F, 0.9F);
  }

  public static void refuse(SimpleAdaptation<?> owner, PlayerRef player, String reasonKey) {
    refuse(owner, player, Text.key(reasonKey));
  }
}
