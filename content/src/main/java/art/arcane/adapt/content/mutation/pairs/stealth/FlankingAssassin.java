package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.discovery.PairGolems;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Golemancy, third ability: a creature that has been fighting one of your golems for half a second
 * counts as unseen when you strike it, so Death Mark executes it within its cap on a flank cooldown of its own that
 * leaves Death Mark's alone.
 */
public final class FlankingAssassin extends PairAbility<FlankingAssassin.Config> {
  static final Id CUE = StealthDeclarations.cue("flanking_assassin");

  private final Map<UUID, Engagement> engaged = new ConcurrentHashMap<>();

  public FlankingAssassin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    requires(DeathMark.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().targetMillis, 1), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityTargetEvent e) {
    UUID mob = e.entity().uuid();
    if (e.isCancelled() || !(e.entity() instanceof MobRef) || e.target() == null) {
      engaged.remove(mob);
      return;
    }
    GolemHandle golem = PairGolems.of(e.target());
    if (golem == null) {
      engaged.remove(mob);
      return;
    }
    Engagement current = engaged.get(mob);
    if (current != null && current.golem().equals(e.target().uuid())) {
      return;
    }
    if (engaged.size() >= getConfig().maxTracked) {
      engaged.clear();
    }
    engaged.put(mob, new Engagement(e.target().uuid(), golem.owner(), AdaptApi.clock().millis()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    engaged.remove(e.entity().uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !(combat.target() instanceof MobRef mob) || getActiveLevel(combat.attacker()) <= 0) {
      return;
    }
    PlayerRef player = combat.attacker();
    Engagement engagement = engaged.get(mob.uuid());
    LivingRef fighting = mob.target();
    if (engagement == null || fighting == null || !engagement.golem().equals(fighting.uuid())
        || !engagement.owner().equals(player.uuid()) || !engagement.settled(getConfig().targetMillis)) {
      return;
    }
    fire(player, mob, mob.location(), false, new Flank(e, fighting));
  }

  @Override
  public Outcome run(BlockUse use) {
    Flank flank = context(Flank.class);
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (flank == null || target == null || TargetRules.claimed(target) || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    double cap = StealthExecution.cap(player, target);
    if (cap <= 0D || StealthExecution.maxHealth(target) > cap) {
      return Outcome.MISSED;
    }
    boolean pays = MobOrigin.paysKillReward(getSkill(), player, target);
    if (!StealthExecution.execute(player, target, cap, true, pays, flank.hit())) {
      return Outcome.MISSED;
    }
    StealthExecution.exclude(target, player.uuid(), AdaptApi.clock().millis() + getConfig().excludeMillis);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Vec3 eyes = flank.golem().eyeLocation().position();
    cue(target.location(), new FxCue(CUE, FxArgs.builder().vector("from", eyes).number("height", target.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 3, 0.2D).sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.5F, 1.4F));
    addStat(player, "stealth.flanking-assassin.executions", 1);
    return Outcome.QUIET;
  }

  @Override
  public void unregister() {
    engaged.clear();
    super.unregister();
  }

  private record Flank(EntityDamageByEntityEvent hit, LivingRef golem) {
  }

  private record Engagement(UUID golem, UUID owner, long since) {
    boolean settled(long millis) {
      return AdaptApi.clock().millis() - since >= millis;
    }
  }

  @ConfigDescription("A creature fighting your golem counts as unseen, and Death Mark executes it on a short cooldown of its own.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a creature must have been fighting your golem before it counts as unseen, in milliseconds.", impact = "Lower values let you strike sooner.")
    long targetMillis = 500L;
    @ConfigDoc(value = "How long Death Mark ignores a creature this ability executed, in milliseconds.", impact = "Keeps Death Mark from striking the same hit twice.")
    long excludeMillis = 1_000L;
    @ConfigDoc(value = "Creatures tracked at once before the record is cleared.", impact = "Bounds memory.")
    int maxTracked = 4096;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
