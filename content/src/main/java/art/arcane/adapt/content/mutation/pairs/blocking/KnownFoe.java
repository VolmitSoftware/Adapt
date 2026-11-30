package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Discovery, first ability: against a species your Field Notes have studied, blocked hits build two
 * counter stacks instead of one, and against a species at its Field Notes cap the parry window is longer.
 */
public final class KnownFoe extends ShieldAbility<KnownFoe.Config> {
  public KnownFoe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"), Hook.BLOCK, Hook.PARRY, Hook.COUNTER);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().killsForDoubleByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().longerWindowByLevel, level), 0), 2);
  }

  @Override
  protected long parryWindowMillis(PlayerRef defender, EntityDamageByEntityEvent hit) {
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (attacker == null || banked(defender, attacker) < getConfig().fieldNotesCap) {
      return PARRY_WINDOW_MILLIS;
    }
    return Math.round(PARRY_WINDOW_MILLIS * (1D + byLevel(getConfig().longerWindowByLevel, getActiveLevel(defender))));
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && banked(defender, attacker) / getConfig().bankPerKill >= byLevel(getConfig().killsForDoubleByLevel, getActiveLevel(defender))) {
      fire(defender, attacker, null, false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    int before = Guard.stacks(use.player());
    Guard.add(use.player(), 1, Guard.MAX_STACKS);
    return Guard.stacks(use.player()) > before ? Outcome.INSTANT : Outcome.MISSED;
  }

  private double banked(PlayerRef defender, LivingRef attacker) {
    PlayerProfile profile = getPlayer(defender);
    return profile == null ? 0D : SpeciesNotes.bankedBonus(profile, attacker.type(), Double.MAX_VALUE);
  }

  @ConfigDescription("Studied species give two counter stacks a block; at their Field Notes cap the parry window grows.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Field Notes kills of a species before its blocked hits give two stacks, at levels 1, 2 and 3; the bank holds about twelve kills at its middle level.", impact = "Lower values reward fewer kills.")
    int[] killsForDoubleByLevel = {10, 7, 4};
    @ConfigDoc(value = "How much longer the parry window is against a species at its Field Notes cap, at levels 1, 2 and 3.", impact = "Higher values make known foes easier to parry.")
    double[] longerWindowByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Field Notes bank per kill, Field Notes' own rate.", impact = "Must match Field Notes to read kills right.")
    double bankPerKill = 0.15D;
    @ConfigDoc(value = "Field Notes bank at which a species counts as capped, its cap at the middle level.", impact = "Lower values reach the longer window sooner.")
    double fieldNotesCap = 1.75D;
  }
}
