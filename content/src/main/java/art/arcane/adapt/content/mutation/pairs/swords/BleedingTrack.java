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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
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
 * Swords leading Hunter, first ability: a target Witherblade keeps bleeding leaves you a Blood Trail at any health,
 * and sword hits from behind on a trailed target deal more.
 */
public final class BleedingTrack extends PairAbility<BleedingTrack.Config> {
  private final HunterWounds wounds = new HunterWounds(this, (PlayerRef hunter) -> {
  });
  private final Map<UUID, Trail> trails = new ConcurrentHashMap<>();

  public BleedingTrack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(SwordsBloodyBlade.ID);
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || getActiveLevel(combat.attacker()) <= 0 || combat.target() instanceof PlayerRef) {
      return;
    }
    Trail trail = trails.get(combat.target().uuid());
    if (trail != null && trail.player().equals(combat.attacker().uuid()) && trail.until() >= System.currentTimeMillis()
        && Sightlines.behind(combat.attacker(), combat.target())) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void mark(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || getActiveLevel(combat.attacker()) <= 0 || combat.target() instanceof PlayerRef
        || SwordsKit.bleedLevel(combat.attacker()) <= 0 || !SwordsKit.bleeding(combat.target())) {
      return;
    }
    Trail trail = trails.get(combat.target().uuid());
    if (trail != null && trail.player().equals(combat.attacker().uuid())
        && trail.until() - System.currentTimeMillis() > getConfig().trailMillis / 2L) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false);
  }

  @Override
  public boolean hasTickDemand() {
    return !wounds.isEmpty();
  }

  @Override
  public void onTick() {
    wounds.tick(getConfig().maxTrails, new HunterWounds.Style(getConfig().trailThickness, getConfig().trailSegmentTicks));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    wounds.forget(id);
    trails.values().removeIf((Trail trail) -> trail.player().equals(id));
  }

  @Override
  public void unregister() {
    wounds.clear();
    trails.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit != null) {
      hit.setDamage(hit.damage() * (1D + byLevel(getConfig().bonusByLevel, use.level())));
      cue(target.location().add(0, 1, 0), new FxCue(SwordsPairCues.BLEEDING_TRACK, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
          .particle(Particles.CRIT, 6, 0.2D, 0.3D, 0.2D, 0.1D, 0D));
      return Outcome.INSTANT;
    }
    long now = System.currentTimeMillis();
    trails.values().removeIf((Trail trail) -> trail.until() < now);
    if (trails.size() >= getConfig().maxTrails) {
      return Outcome.MISSED;
    }
    long ticks = Math.max(1L, getConfig().trailMillis / 50L);
    if (!FidelityKit.privateLayer(target, SwordsDeclarations.LAYER_BLOOD_TRACK, player, null, 0, (int) ticks)) {
      wounds.mark(player, target, ticks, getConfig().trailRange, getConfig().maxTrails);
    }
    trails.put(target.uuid(), new Trail(player.uuid(), now + getConfig().trailMillis));
    return Outcome.lasting(target, (int) ticks);
  }

  private record Trail(UUID player, long until) {
  }

  @ConfigDescription("A bleeding target leaves you a blood trail at any health; hits from behind on it deal more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra sword damage from behind on a trailed target at levels 1, 2 and 3.", impact = "Higher values reward getting behind a bleeding target.")
    double[] bonusByLevel = {0.15D, 0.25D, 0.40D};
    @ConfigDoc(value = "How long a bleed's blood trail lasts, in milliseconds.", impact = "Higher values keep the trail and the bonus up longer.")
    long trailMillis = 10_000L;
    @ConfigDoc(value = "Blocks within which you see a trail.", impact = "Higher values show trails from farther away.")
    double trailRange = 32D;
    @ConfigDoc(value = "Most trails kept at once across all players.", impact = "Lower values reduce particle work.")
    int maxTrails = 32;
    @ConfigDoc(value = "Thickness of each trail segment.", impact = "Higher values make the trail easier to follow.")
    double trailThickness = 0.06D;
    @ConfigDoc(value = "How long each trail segment stays, in ticks.", impact = "Higher values leave a longer trail behind the target.")
    int trailSegmentTicks = 30;
  }
}
