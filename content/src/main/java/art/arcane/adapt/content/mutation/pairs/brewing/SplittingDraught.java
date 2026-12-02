package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleave;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Axes, first ability: while a Strength or Haste brew of yours runs, each axe hit adds an extra Sunder
 * stack and Cleave reaches a wider cone. The wider part of the cone is struck here, at Cleave's damage share; the
 * extra stack is its own layer of Sunder.
 */
public final class SplittingDraught extends PairAbility<SplittingDraught.Config> {
  private static final Set<Id> SPLITTERS = Set.of(Id.minecraft("strength"), Id.minecraft("haste"));
  private final AxeSunderMarks extraStacks = new AxeSunderMarks(this, Id.adapt("splitting-draught-sunder"),
      (LivingRef target) -> {
      }, (PlayerRef player) -> {
      });
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> true);
  private final Map<UUID, Long> until = new ConcurrentHashMap<>();

  public SplittingDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "1", 1);
    statLore(v, Format.pc(byLevel(getConfig().widerByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && getActiveLevel(player) > 0 && Brews.brewedBy(e.item(), player)
        && Brews.carries(Brews.effects(e.item()), SPLITTERS)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || until.isEmpty() || arc.isCleaving(e.entity().uuid(), System.currentTimeMillis())) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    Long end = combat == null ? null : until.get(combat.attacker().uuid());
    if (end == null || end < System.currentTimeMillis()) {
      return;
    }
    PlayerRef player = combat.attacker();
    AxeSunder sunder = PairAbility.owned(AxeSunder.ID, AxeSunder.class);
    if (sunder != null && sunder.isEnabled()) {
      int level = Math.max(1, Brews.parentLevel(sunder, player));
      extraStacks.apply(player, combat.target(), sunder.getMaxStacks(level), sunder.getShredPerStack(level),
          getConfig().toughnessRatio, getConfig().stackTicks);
    }
    AxeCleave cleave = PairAbility.owned(AxeCleave.ID, AxeCleave.class);
    if (cleave != null && cleave.isEnabled() && e.damage() > 0D) {
      widerCleave(player, combat.target(), cleave, Math.max(1, Brews.parentLevel(cleave, player)), combat.level(), e.damage());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    until.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long millis = 0L;
    for (EffectInstance effect : Brews.effects(e.item())) {
      if (SPLITTERS.contains(effect.type()) && !effect.isInfinite()) {
        millis = Math.max(millis, effect.durationTicks() * 50L);
      }
    }
    long now = System.currentTimeMillis();
    until.put(use.player().uuid(), now + millis);
    HudStatus.duration(use.player().uuid(), this, now, millis);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.CLEAVE_WEDGE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> {
    });
    return Outcome.INSTANT;
  }

  private void widerCleave(PlayerRef player, LivingRef primary, AxeCleave cleave, int cleaveLevel, int level, double damage) {
    double half = cleave.getHalfArcDegrees(cleaveLevel);
    double radius = cleave.getRadius(cleaveLevel);
    int cap = cleave.getTargetCap(cleaveLevel);
    Set<UUID> inner = new HashSet<>();
    for (LivingRef target : arc.targets(player, primary, radius, half, cap, false, true)) {
      inner.add(target.uuid());
    }
    double wider = Math.min(180D, half * (1D + byLevel(getConfig().widerByLevel, level)));
    List<LivingRef> outer = arc.targets(player, primary, radius, wider, cap, false, true);
    long now = System.currentTimeMillis();
    for (LivingRef target : outer) {
      if (!inner.contains(target.uuid())) {
        arc.strike(target, player, damage * cleave.getDamageShare(cleaveLevel), now, (LivingRef struck) -> {
        });
      }
    }
  }

  @ConfigDescription("Your Strength or Haste brew adds a Sunder stack per axe hit and widens Cleave.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much wider Cleave's cone gets at levels 1, 2 and 3.", impact = "Higher values cleave more of what surrounds you.")
    double[] widerByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Share of each extra stack's armor shred also taken from toughness.", impact = "Higher values bite harder through tough armor.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "How long each extra Sunder stack lasts, in ticks.", impact = "Higher values keep the extra shred longer.")
    int stackTicks = 120;
  }
}
