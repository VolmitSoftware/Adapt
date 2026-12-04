package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosDejaVu;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Discovery, first ability: Deja Vu remembers the species in your Field Notes. Their first hit on you
 * is already dulled as if you had felt it before, and harder than Deja Vu alone would.
 */
public final class RememberedFoe extends PairAbility<RememberedFoe.Config> {
  private static final Rgb FIELD_NOTES = new Rgb(196, 160, 98);
  private final Map<UUID, Map<Id, Long>> lastHit = new ConcurrentHashMap<>();

  public RememberedFoe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(ChronosDejaVu.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().killsNeededByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().strongerByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = GuardKit.attacker(e);
    if (attacker == null || attacker instanceof PlayerRef) {
      return;
    }
    long now = System.currentTimeMillis();
    Map<Id, Long> species = lastHit.computeIfAbsent(player.uuid(), (UUID unused) -> new ConcurrentHashMap<>());
    Long last = species.put(attacker.type(), now);
    if (last == null || now - last > getConfig().firstHitWindowMillis) {
      fire(player, attacker, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    LivingRef attacker = use.target();
    PlayerRef player = use.player();
    ChronosDejaVu dejaVu = PairAbility.owned(ChronosDejaVu.ID, ChronosDejaVu.class);
    PlayerProfile profile = AdaptApi.players().find(player).orElse(null);
    if (e == null || attacker == null || profile == null || dejaVu == null || !dejaVu.isEnabled()) {
      return Outcome.MISSED;
    }
    int dejaVuLevel = dejaVu.getActiveLevel(player);
    ExplorersLuck luck = PairAbility.owned(ExplorersLuck.ID, ExplorersLuck.class);
    double perKill = luck != null && luck.isEnabled() && luck.getActiveLevel(player) > 0
        ? getConfig().upgradeBonusPerKill : getConfig().bonusPerKill;
    double kills = SpeciesNotes.bankedBonus(profile, attacker.type(), Double.MAX_VALUE) / perKill;
    if (dejaVuLevel <= 0 || kills + 1.0E-6D < byLevel(getConfig().killsNeededByLevel, use.level())) {
      return Outcome.MISSED;
    }
    double cut = Math.min(getConfig().maxCut,
        dejaVu.getReductionFraction(dejaVuLevel) * (1D + byLevel(getConfig().strongerByLevel, use.level())));
    e.setDamage(e.damage() * (1D - cut));
    ChronosFidelity.layer(player, ChronosFidelity.DOUBLE_LAYER, 1, FIELD_NOTES, 6);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastHit.remove(e.player().uuid());
  }

  @ConfigDescription("Deja Vu dulls the first hit of species you have studied in Field Notes, and dulls it harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Field Notes kills of a species needed at levels 1, 2 and 3.", impact = "Lower values protect against more species sooner.")
    int[] killsNeededByLevel = {3, 2, 1};
    @ConfigDoc(value = "How much stronger than Deja Vu's own cut the reduction is at levels 1, 2 and 3.", impact = "Higher values dull the first hit more.")
    double[] strongerByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Field Notes bonus banked per kill, used to count kills.", impact = "Match Field Notes' bonus per kill.")
    double bonusPerKill = 0.15D;
    @ConfigDoc(value = "Explorer's Luck bonus banked per kill, used to count kills once Discovery is mutated.", impact = "Match Explorer's Luck's bonus per kill.")
    double upgradeBonusPerKill = 0.25D;
    @ConfigDoc(value = "Time without a hit from a species before its next hit counts as a first hit again, in milliseconds.", impact = "Higher values make first hits rarer.")
    long firstHitWindowMillis = 8_000L;
    @ConfigDoc(value = "Largest share of the hit taken away.", impact = "Higher values allow a stronger cut.")
    double maxCut = 0.85D;
  }
}
