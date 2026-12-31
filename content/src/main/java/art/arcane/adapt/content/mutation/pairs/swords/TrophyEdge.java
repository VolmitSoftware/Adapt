package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPredatorFocus;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Swords leading Hunter, second ability: a sword kill on a creature your Predator Focus has built enough stacks on
 * counts as a clean kill for Trophy Skinner, sneaking or not.
 */
public final class TrophyEdge extends PairAbility<TrophyEdge.Config> {
  private final Map<UUID, Focus> focus = new ConcurrentHashMap<>();

  public TrophyEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(HunterPredatorFocus.ID, StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksNeededByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || SwordsKit.level(combat.attacker(), HunterPredatorFocus.ID) <= 0) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    long now = System.currentTimeMillis();
    Focus previous = focus.get(player.uuid());
    int step = HunterBigGameHunter.isLargeQuarry(target) ? getConfig().bigGameStep : 1;
    int stacks = previous != null && previous.target().equals(target.uuid()) && now - previous.at() <= getConfig().decayMillis
        ? previous.stacks() + step : step;
    focus.put(player.uuid(), new Focus(target.uuid(), stacks, now));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    LivingRef victim = e.entity();
    if (killer == null || killer.isSneaking() || victim instanceof PlayerRef || getActiveLevel(killer) <= 0
        || GolemKillCredit.isGolemKill(victim) || stalkersTrail(killer) == null) {
      return;
    }
    Focus held = focus.get(killer.uuid());
    if (held == null || !held.target().equals(victim.uuid())
        || System.currentTimeMillis() - held.at() > getConfig().decayMillis
        || held.stacks() < byLevel(getConfig().stacksNeededByLevel, getActiveLevel(killer))) {
      return;
    }
    focus.remove(killer.uuid());
    fire(killer, null, victim.location(), Mutations.farmed(killer, victim), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    focus.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    LivingRef victim = e == null ? null : e.entity();
    PlayerRef player = use.player();
    StalkersTrail trail = stalkersTrail(player);
    if (e == null || victim == null || trail == null) {
      return Outcome.MISSED;
    }
    int level = trail.getActiveLevel(player);
    HunterTrophies.DropOutcome outcome = HunterTrophies.decideDrops(ThreadLocalRandom.current().nextDouble(),
        ThreadLocalRandom.current().nextDouble(), trail.getTrophyChance(level), trail.getHeadChance(level));
    boolean dropped = false;
    if (outcome.trophy()) {
      e.drops().add(HunterTrophies.trophyDrop(victim.type(), trail.getTrophyAmount(level)));
      dropped = true;
    }
    if (outcome.head()) {
      ItemRef head = HunterTrophies.headDrop(victim.type(), !Mutations.farmed(player, victim));
      if (head != null) {
        e.drops().add(head);
        dropped = true;
      }
    }
    if (!dropped) {
      return Outcome.MISSED;
    }
    cue(victim.location().add(0, victim.height() * 0.5D, 0), new FxCue(SwordsPairCues.TROPHY_EDGE, FxArgs.builder().vector("to", player.location().add(0, 1, 0).position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.VILLAGER_HAPPY, 8, 0, 0.2D, 0, 0.3D, 0));
    return Outcome.INSTANT;
  }

  private static @Nullable StalkersTrail stalkersTrail(PlayerRef player) {
    StalkersTrail trail = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    return trail == null || !trail.isEnabled() || trail.getActiveLevel(player) <= 0 ? null : trail;
  }

  private record Focus(UUID target, int stacks, long at) {
  }

  @ConfigDescription("A sword kill after enough Predator Focus stacks counts as clean for Trophy Skinner.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Predator Focus stacks on the creature needed for the kill to count as clean, at levels 1, 2 and 3.", impact = "Lower values make clean kills easier.")
    int[] stacksNeededByLevel = {4, 3, 2};
    @ConfigDoc(value = "Milliseconds after a hit before the focus on that creature lapses; match Apex Predator's decay.", impact = "Higher values give more time between hits.")
    long decayMillis = 3_500L;
    @ConfigDoc(value = "Focus stacks a hit on a large or boss creature adds; match Apex Predator.", impact = "Higher values reach the needed stacks sooner on big game.")
    int bigGameStep = 2;
  }
}
