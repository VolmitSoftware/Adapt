package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Swords, second ability: a wither skull you throw that hits a mob stops it healing, as Witherblade
 * does, and your next sword hit on it within a few seconds cuts deeper.
 */
public final class SkullOpener extends PairAbility<SkullOpener.Config> {
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public SkullOpener(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    NetherSkullToss.onImpact(getClass().getName(), (NetherSkullToss.Impact impact) -> {
      if (impact.entity() instanceof LivingRef target) {
        struck(impact.thrower(), target);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, "x" + Format.f(getConfig().openedHitMultiplier, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (!e.isCancelled() && player != null && e.hitEntity() instanceof LivingRef target) {
      struck(player, target);
    }
  }

  private void struck(PlayerRef player, LivingRef target) {
    if (target instanceof PlayerRef || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityRegainHealthEvent e) {
    if (!marks.isEmpty() && open(e.entity().uuid()) != null) {
      e.setCancelled(true);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (marks.isEmpty()) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isSword);
    if (hit == null) {
      return;
    }
    Mark mark = open(hit.target().uuid());
    if (mark != null && mark.opener().equals(hit.attacker().uuid())) {
      marks.remove(hit.target().uuid());
      e.setDamage(e.damage() * getConfig().openedHitMultiplier);
      cue(hit.target().location().add(0D, 1D, 0D),
          new FxCue(NetherDeclarations.Cues.SOUL_CRACK,
          FxArgs.builder().flag("shatter", true).number("height", 1D).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
          hit.attacker(), (FxEmitter fallback) -> fallback
          .burst(Particles.DAMAGE_INDICATOR, 6, 0.3D));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    long millis = byLevel(getConfig().windowMillisByLevel, use.level());
    marks.put(target.uuid(), new Mark(use.player().uuid(), System.currentTimeMillis() + millis));
    cue(target.location().add(0D, 1D, 0D),
        new FxCue(NetherDeclarations.Cues.SOUL_CRACK, FxArgs.builder().number("height", 1D).build()), FxPriority.COMBAT,
        FxKind.FUNCTIONAL, use.player(), (FxEmitter fallback) -> fallback.burst(Particles.SOUL, 6, 0.4D));
    return Outcome.lasting(target, (int) (millis / 50L));
  }

  private Mark open(UUID target) {
    Mark mark = marks.get(target);
    if (mark != null && System.currentTimeMillis() > mark.until()) {
      marks.remove(target);
      return null;
    }
    return mark;
  }

  private record Mark(UUID opener, long until) {
  }

  @ConfigDescription("Skull hits stop a mob healing, and your next sword hit on it cuts deeper.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a struck mob stays open, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values give more time for the follow-up.")
    long[] windowMillisByLevel = {5000L, 7500L, 10_000L};
    @ConfigDoc(value = "Damage multiplier of the follow-up sword hit.", impact = "Higher values make the follow-up hit harder.")
    double openedHitMultiplier = 1.5D;
  }
}
