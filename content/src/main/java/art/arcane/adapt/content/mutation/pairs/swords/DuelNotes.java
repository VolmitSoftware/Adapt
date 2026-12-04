package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Discovery, third ability: in a duel each sword hit shows the foe's health, and once enough hits
 * land on the same foe your sword ignores part of its armor.
 */
public final class DuelNotes extends PairAbility<DuelNotes.Config> {
  private final Map<UUID, Notes> notes = new ConcurrentHashMap<>();

  public DuelNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
    requires(SwordsDuelistsFocus.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().pierceByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    LivingRef foe = DuelHelpers.duelFoe(player);
    if (foe == null || !foe.uuid().equals(target.uuid())) {
      notes.remove(player.uuid());
      return;
    }
    long now = System.currentTimeMillis();
    Notes previous = notes.get(player.uuid());
    int hits = previous != null && previous.target().equals(target.uuid()) && now - previous.at() <= getConfig().resetMillis
        ? previous.hits() + 1 : 1;
    notes.put(player.uuid(), new Notes(target.uuid(), hits, now));
    showHealth(player, target, e.damage());
    if (hits > byLevel(getConfig().hitsByLevel, combat.level())) {
      fire(player, target, target.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    notes.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    double multiplier = DuelHelpers.pierceMultiplier(target, e.damage(), byLevel(getConfig().pierceByLevel, use.level()));
    if (multiplier <= 1D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * multiplier);
    cue(target.location().add(0, 1, 0), FxCue.of(SwordsPairCues.DUEL_NOTES), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter
        .particle(Particles.ENCHANT, 6, 0.2D, 0.4D, 0.2D, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  private static void showHealth(PlayerRef player, LivingRef target, double incoming) {
    double left = Math.max(0D, target.health() - incoming);
    double max = Math.max(1D, SwordDuels.maxHealth(target));
    if (FidelityKit.privateLayer(target, SwordsDeclarations.LAYER_DUEL_HEALTH, player, null,
        (int) Math.round(100D * left / max), HEALTH_BAR_TICKS)) {
      return;
    }
    HudStatus.show(player, TextFormat.RED + Format.f(left, 1) + TextFormat.GRAY + " / "
        + TextFormat.RED + Format.f(SwordDuels.maxHealth(target), 1));
  }

  private static final int HEALTH_BAR_TICKS = 100;

  private record Notes(UUID target, int hits, long at) {
  }

  @ConfigDescription("In a duel you see the foe's health, and after a few hits your sword ignores part of its armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sword hits on the duel foe before its armor is pierced, at levels 1, 2 and 3.", impact = "Lower values pierce sooner.")
    int[] hitsByLevel = {4, 3, 2};
    @ConfigDoc(value = "Share of the foe's armor ignored once pierced, at levels 1, 2 and 3.", impact = "Higher values make pierced hits land harder.")
    double[] pierceByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "Milliseconds without a hit after which the hit count starts over.", impact = "Higher values keep the count through slower fights.")
    long resetMillis = 5_000L;
  }
}
