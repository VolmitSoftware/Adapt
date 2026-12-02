package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Golemancy, third ability: a creature busy fighting your golem stops watching you, and after a moment
 * your hit on it counts as unseen for Death Mark, your Assassinate.
 */
public final class FlankingAssassin extends PairAbility<FlankingAssassin.Config> {
  private final Map<UUID, Engagement> engaged = new ConcurrentHashMap<>();

  public FlankingAssassin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().unawareMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof MobRef mob) || e.target() == null) {
      engaged.remove(e.entity().uuid());
      return;
    }
    Engagement current = engaged.get(mob.uuid());
    if (current == null || !current.golem().equals(e.target().uuid())) {
      if (engaged.size() > getConfig().maxTracked) {
        engaged.clear();
      }
      engaged.put(mob.uuid(), new Engagement(e.target().uuid(), System.currentTimeMillis()));
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !(combat.target() instanceof MobRef mob)) {
      return;
    }
    LivingRef fighting = mob.target();
    Engagement engagement = engaged.get(mob.uuid());
    PlayerRef player = combat.attacker();
    if (fighting == null || engagement == null || !engagement.golem().equals(fighting.uuid()) || !ownGolem(player, fighting)
        || !StealthExecution.isExecutable(player, mob)) {
      return;
    }
    fire(player, mob, mob.location(), false, engagement);
  }

  @Override
  public Outcome run(BlockUse use) {
    Engagement engagement = context(Engagement.class);
    LivingRef target = use.target();
    DeathMark mark = StealthKit.enabled(DeathMark.ID, DeathMark.class);
    if (engagement == null || target == null || mark == null
        || System.currentTimeMillis() - engagement.since() < byLevel(getConfig().unawareMillisByLevel, use.level())) {
      return Outcome.MISSED;
    }
    mark.open(use.player(), target, getConfig().openingMillis);
    cue(target.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("pilfer")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 6, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean ownGolem(PlayerRef player, LivingRef fighting) {
    GolemHandle golem = OwnedGolems.nearest(player, fighting.location(), 1D,
        (GolemHandle handle) -> handle.entity() != null && handle.entity().uuid().equals(fighting.uuid()));
    return golem != null;
  }

  @Override
  public void unregister() {
    engaged.clear();
    super.unregister();
  }

  private record Engagement(UUID golem, long since) {
  }

  @ConfigDescription("A creature fighting your golem counts as unaware for Death Mark after a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a creature must fight your golem before it counts as unaware, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let you strike sooner.")
    long[] unawareMillisByLevel = {1_500L, 1_000L, 500L};
    @ConfigDoc(value = "How long the opening stays for the hit that set it, in milliseconds.", impact = "Raise it if lag drops the opening.")
    long openingMillis = 500L;
    @ConfigDoc(value = "Creatures tracked at once before the record is cleared.", impact = "Bounds memory.")
    int maxTracked = 4096;
  }
}
