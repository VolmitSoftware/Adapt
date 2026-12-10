package art.arcane.adapt.engine.gui;

import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasterworkPage;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.ConfigMessages;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.localization.catalog.MutationMessages;
import art.arcane.volmlib.util.format.Form;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/** The masterwork page's words in the current viewer's language, for the chest and pack menus. */
public final class MasterworkWords implements MasterworkPage.Words {
  public static final MasterworkWords INSTANCE = new MasterworkWords();

  private MasterworkWords() {
  }

  @Override
  public String heading(MasterworkPage.Kind kind, MasterworkGains gains) {
    return switch (kind) {
      case PERK -> AdaptLanguage.text(MasterworkMessages.PERK);
      case LEVELS -> gains.bonusLevels() > 0
          ? AdaptLanguage.text(MasterworkMessages.BONUS, trusted("levels", gains.bonusLevels()))
          : AdaptLanguage.text(ConfigMessages.ADAPTATIONS);
      case MASTERY -> AdaptLanguage.text(MasterworkMessages.MASTERIES);
      case CAPSTONE -> AdaptLanguage.text(MasterworkMessages.CAPSTONE);
      case WHEN_LEARNED -> AdaptLanguage.text(MasterworkMessages.WHEN_LEARNED);
      case COST -> AdaptLanguage.text(MasterworkMessages.COST);
      case CLOSES -> AdaptLanguage.text(MasterworkMessages.CLOSES);
    };
  }

  @Override
  public String closes(String id) {
    return MasterworkPage.NO_MUTATION.equals(id) ? AdaptLanguage.text(MasterworkMessages.NO_MUTATION)
        : AdaptLanguage.text(MutationMessages.PERMANENT);
  }

  @Override
  public String cost(String id) {
    return AdaptLanguage.text(MasterworkPage.COST_LEVEL.equals(id) ? MasterworkMessages.COST_LEVEL : MasterworkMessages.COST_KNOWLEDGE);
  }

  @Override
  public String state(MasterworkGains.State state, int cost) {
    return switch (state) {
      case BOUGHT -> AdaptLanguage.text(MasterworkMessages.OWNED);
      case AVAILABLE -> AdaptLanguage.text(MasterworkMessages.PRICE, trusted("cost", cost));
      case KNOWLEDGE -> AdaptLanguage.text(MasterworkMessages.NEED_KNOWLEDGE, trusted("cost", cost));
      case MASTERIES -> AdaptLanguage.text(MasterworkMessages.NEED_MASTERIES);
      case LOCKED -> AdaptLanguage.text(MasterworkMessages.LOCKED, trusted("cost", cost));
    };
  }

  @Override
  public String noChange() {
    return AdaptLanguage.text(MasterworkMessages.NO_GAIN);
  }

  @Override
  public String cap(String level) {
    return AdaptLanguage.text(MasterworkMessages.CAP, trusted("level", level));
  }

  @Override
  public String pastMax() {
    return AdaptLanguage.text(MasterworkMessages.PAST_MAX);
  }

  @Override
  public String numeral(int level) {
    return level <= 0 ? "0" : Form.toRoman(level);
  }
}
