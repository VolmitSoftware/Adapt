package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityCostContext;
import art.arcane.adapt.api.ability.AbilityCostKind;
import art.arcane.adapt.api.ability.AbilityCostProvider;
import art.arcane.adapt.api.ability.AbilityQuote;
import art.arcane.adapt.api.ability.AbilityReceipt;
import art.arcane.adapt.api.ability.AbilityReservation;
import art.arcane.adapt.api.ability.AbilityScope;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pays the levels Experimental Resistance charges for a save some other way. When {@link Payer#covers} says the
 * player can pay, the payer takes the whole price, usually through its ability's {@code fire}, in place of the levels.
 */
public final class ResistCost implements AbilityCostProvider {
  private final String id;
  private final Payer payer;
  private final AtomicBoolean registered = new AtomicBoolean();

  public ResistCost(String id, Payer payer) {
    this.id = id;
    this.payer = payer;
  }

  public void register() {
    if (registered.compareAndSet(false, true)) {
      AdaptApi.abilities().registerCostProvider(this);
    }
  }

  public void unregister() {
    if (registered.compareAndSet(true, false)) {
      AdaptApi.abilities().unregisterCostProvider(this);
    }
  }

  @Override
  public AbilityQuote quote(AbilityCostContext context) {
    if (!applies(context) || !payer.covers(context.ability().player(), context.defaultAmount())) {
      return AbilityQuote.pass();
    }
    return AbilityQuote.payable(id).withPrice(context.defaultAmount(), "levels");
  }

  @Override
  public AbilityReservation reserve(AbilityCostContext context, AbilityQuote quote) {
    return payer.pay(context.ability().player(), context.defaultAmount())
        ? AbilityReservation.reserved(AbilityReceipt.of(id))
        : AbilityReservation.failed("could not pay the save");
  }

  @Override
  public String providerId() {
    return id;
  }

  @Override
  public AbilityScope scope() {
    return AbilityScope.abilities(DiscoveryXpResist.ID);
  }

  private static boolean applies(AbilityCostContext context) {
    return DiscoveryXpResist.ID.equals(context.ability().ability()) && context.kind() == AbilityCostKind.VANILLA_EXPERIENCE;
  }

  /** Spends {@code levels} vanilla levels the way Experimental Resistance does; false when the player has too few. */
  public static boolean spendLevels(PlayerRef player, int levels) {
    if (levels <= 0) {
      return true;
    }
    int current = player.level();
    if (current < levels) {
      return false;
    }
    float progress = Math.max(0F, Math.min(1F, player.expProgress()));
    player.giveExpLevels(-levels);
    player.sendExperienceChange(progress, current - levels);
    return true;
  }

  /** The levels a save is priced at, carried into the paying ability's run. */
  public record Price(int levels) {
  }

  /** What a save costs instead of the levels. */
  public interface Payer {
    /** Whether the player can pay a save priced at {@code levels} levels this way; cheap, no side effects. */
    boolean covers(PlayerRef player, int levels);

    /** Pays a save priced at {@code levels} levels; false when nothing was taken. */
    boolean pay(PlayerRef player, int levels);
  }
}
