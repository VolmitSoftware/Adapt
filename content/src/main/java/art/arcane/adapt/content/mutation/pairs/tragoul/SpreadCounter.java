package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulGlobe;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Blocking, second ability: a melee hit Mirror Guard's counter sends back also lashes other mobs near
 * the attacker, as Globe of Pain splits a hit.
 */
public final class SpreadCounter extends PairAbility<SpreadCounter.Config> {
  private final Map<UUID, Boolean> open = playerState();

  public SpreadCounter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_roots"));
    requires(MirrorGuard.ID, TragoulGlobe.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraMobsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void seen(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      open.put(player.uuid(), Boolean.TRUE);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || open.remove(player.uuid()) == null || !e.isCancelled()
        || !(e.damager() instanceof LivingRef attacker) || attacker.uuid().equals(player.uuid())) {
      return;
    }
    MirrorGuard guard = PairAbility.owned(MirrorGuard.ID, MirrorGuard.class);
    TragoulGlobe globe = PairAbility.owned(TragoulGlobe.ID, TragoulGlobe.class);
    if (guard == null || globe == null || !guard.isEnabled() || !globe.isEnabled() || globe.getActiveLevel(player) <= 0
        || guard.getActiveLevel(player) <= 0 || !BlockingShields.held(guard, player)) {
      return;
    }
    fire(player, attacker, null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    MirrorGuard guard = PairAbility.owned(MirrorGuard.ID, MirrorGuard.class);
    LivingRef attacker = use.target();
    PlayerRef player = use.player();
    if (e == null || guard == null || attacker == null) {
      return Outcome.MISSED;
    }
    double counter = e.damage() * guard.getReflectShare(guard.getActiveLevel(player));
    double damage = counter * byLevel(getConfig().shareByLevel, use.level());
    int left = byLevel(getConfig().extraMobsByLevel, use.level());
    double radius = getConfig().radius;
    Loc from = attacker.location().add(0, attacker.height() * 0.5D, 0);
    int lashed = 0;
    for (EntityRef entity : attacker.nearbyEntities(radius, radius, radius)) {
      if (lashed >= left) {
        break;
      }
      if (!(entity instanceof LivingRef living) || entity instanceof PlayerRef || living.isDead()
          || living.uuid().equals(attacker.uuid()) || !canDamageTarget(player, living)) {
        continue;
      }
      ThornsHits.strike(this, player, living, damage);
      Loc at = living.location();
      TragoulCues.play(this, from, TragOulDeclarations.CUE_COUNTER_LASH,
          TragoulCues.toward(from, at.add(0, living.height() * 0.5D, 0)).build(), FxPriority.COMBAT, player,
          (FxEmitter tether) -> Looks.tetherRig(this, from, at.add(0D, 1D, 0D), 8, new Rgb(94, 200, 208), FxKind.AESTHETIC, player));

      lashed++;
    }
    return lashed > 0 && damage > 0D ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A hit Mirror Guard sends back also lashes other mobs near the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most other mobs the counter lashes, at levels 1, 2 and 3.", impact = "Higher values spread the counter through bigger crowds.")
    int[] extraMobsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the counter's damage each other mob takes, at levels 1, 2 and 3.", impact = "Higher values make the spread hit as hard as the counter.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks around the attacker in which other mobs are lashed.", impact = "Higher values reach mobs further from the attacker.")
    double radius = 4D;
  }
}
