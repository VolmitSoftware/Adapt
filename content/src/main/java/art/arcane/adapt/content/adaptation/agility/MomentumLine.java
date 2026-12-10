package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Slipstream Slide and Air Dash: Air Dash holds more dashes, and a slide gives one back. Landing already
 * refills every dash, so the slide's dash is held for the next take-off on top of the full count.
 */
public final class MomentumLine {
  public static final Id ID = Id.adapt("agility/momentum_line");
  public static final List<Id> MEMBERS = List.of(AgilitySlipstreamSlide.ID, AgilityAirDash.ID);

  private MomentumLine() {
  }

  /** The dashes {@code player} holds at {@code level}: at least the Mastery's count when it is bought. */
  static int charges(AgilityAirDash dash, PlayerRef player, int level) {
    int held = dash.getMaxCharges(level);
    return dash.mastery(player, ID) ? Math.max(held, dash.getMomentumLineCharges()) : held;
  }

  /** Gives {@code player} the slide's dash for the next take-off. */
  static void slid(AgilitySlipstreamSlide slide, PlayerRef player) {
    if (slide.mastery(player, ID)
        && AdaptApi.content().adaptation(AgilityAirDash.ID).orElse(null) instanceof AgilityAirDash dash) {
      dash.bank(player, dash.getMomentumLineRefund());
    }
  }
}
