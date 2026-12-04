package art.arcane.adapt.engine.mutation.upgrade;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.engine.mutation.MutatedText;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.MutationMessages;
import art.arcane.adapt.localization.catalog.UpgradeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.common.format.C;
import art.arcane.volmlib.util.localization.LanguageAudience;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/** The lines that show a skill's Fuel and what an upgrade's overcharge spends, and the cue when it cannot be paid. */
public final class FuelLines {
  /** Shortest gap between two "Overcharge needs" cues for one player. */
  static final long UNPAID_GAP_MILLIS = 10_000L;
  private static final Map<UUID, Long> UNPAID_AT = new ConcurrentHashMap<>();

  private FuelLines() {
  }

  /** The skill's Fuel, or null when it registered none. */
  public static @Nullable FuelBlock<?> fuel(@Nullable Skill<?> skill) {
    return skill == null ? null : SkillHost.of(skill).getFuel();
  }

  /** What the skill's Fuel costs, such as "5 durability from your sword", in the viewer's language. */
  public static String cost(Skill<?> skill) {
    FuelBlock<?> fuel = fuel(skill);
    return AdaptLanguage.render(MutatedText.fuelPhrase(MutatedText.VIEWER, skill), fuel == null ? Map.of() : fuel.phraseValues());
  }

  /** "Swords Fuel: 5 durability from your sword"; empty for a skill without a Fuel. */
  public static String line(@Nullable Skill<?> skill) {
    if (fuel(skill) == null) {
      return "";
    }
    return AdaptLanguage.text(MutationMessages.FUEL,
        trusted("fuel", AdaptLanguage.render(MutatedText.fuelName(MutatedText.VIEWER, skill))),
        trusted("cost", cost(skill)));
  }

  /** "Overcharge spends ..." for an upgrade that declares an overcharge, paid from {@code partner}'s Fuel; else empty. */
  public static String overcharge(SkillUpgrade<?> upgrade, @Nullable Skill<?> partner) {
    if (!upgrade.hasOvercharge() || fuel(partner) == null) {
      return "";
    }
    return AdaptLanguage.text(UpgradeMessages.OVERCHARGE_COST, trusted("cost", cost(partner)));
  }

  /** Tells the player above the hotbar what the overcharge needs, at most once per {@link #UNPAID_GAP_MILLIS}. */
  public static boolean unpaid(PlayerRef player, Skill<?> partner) {
    long now = System.currentTimeMillis();
    Long last = UNPAID_AT.get(player.uuid());
    if (last != null && now - last < UNPAID_GAP_MILLIS) {
      return false;
    }
    UNPAID_AT.put(player.uuid(), now);
    String text = LanguageAudience.call(player.uuid(),
        () -> AdaptLanguage.text(UpgradeMessages.OVERCHARGE_UNPAID, trusted("cost", cost(partner))));
    AdaptHud.actionBar(player, C.GRAY + text);
    return true;
  }

  /** Forgets the player's last cue, when they leave. */
  public static void forget(UUID player) {
    UNPAID_AT.remove(player);
  }
}
