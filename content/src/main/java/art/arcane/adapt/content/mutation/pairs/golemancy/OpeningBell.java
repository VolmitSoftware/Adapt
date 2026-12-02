package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedStrike;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSuckerPunch;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * Golemancy leading Unarmed, third ability: when your iron golem takes a hit beside you, your next bare hand hit within
 * a moment lands as a Sucker Punch without the sprint.
 */
public final class OpeningBell extends PairAbility<OpeningBell.Config> {
  private final Map<UUID, Long> armedUntil = playerState();

  public OpeningBell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().armedMillis, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void bell(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.struck(e);
    if (hit == null || hit.golem().body() != GolemBody.IRON || getActiveLevel(hit.owner()) <= 0) {
      return;
    }
    Loc owner = hit.owner().location();
    Loc golem = hit.body().location();
    double reach = getConfig().besideRadius;
    if (owner.sameWorld(golem) && owner.distanceSquared(golem) <= reach * reach) {
      fire(hit.owner(), hit.other(), golem, false);
    }
  }

  @Handle(priority = EventPriority.NORMAL)
  public void punch(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Long until = armedUntil.get(player.uuid());
    ItemRef hand = player.inventory().mainHand();
    if (until == null || (hand != null && !hand.isEmpty())) {
      return;
    }
    armedUntil.remove(player.uuid());
    if (System.currentTimeMillis() > until || !canDamageTarget(player, target)) {
      return;
    }
    UnarmedSuckerPunch sucker = PairAbility.owned(UnarmedSuckerPunch.ID, UnarmedSuckerPunch.class);
    if (sucker == null || !sucker.isEnabled()) {
      return;
    }
    int level = Math.max(1, Golems.level(sucker, player));
    e.setDamage(e.damage() + (UnarmedStrike.fist(e, player) * sucker.getDamage(sucker.getLevelPercent(level))));
    cue(target.location().add(0, 1, 0), new FxCue(GolemancyDeclarations.CUE_OPENING_BELL, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 12, 0.3D));
  }

  @Override
  public Outcome run(BlockUse use) {
    armedUntil.put(use.player().uuid(), System.currentTimeMillis() + getConfig().armedMillis);
    cue(use.player().location().add(0, 1.8D, 0), new FxCue(GolemancyDeclarations.CUE_BELL, FxArgs.builder().entity("viewer", use.player().uuid()).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, use.player(), (FxEmitter emitter) -> emitter
        .burst(Particles.ELECTRIC_SPARK, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("When your iron golem is hit beside you, your next bare hand hit lands as a Sucker Punch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after the golem's hit your bare hand punch counts, in milliseconds.", impact = "Higher values give more time to swing.")
    long armedMillis = 3_000L;
    @ConfigDoc(value = "Blocks from you within which the golem counts as beside you.", impact = "Higher values work from farther golems.")
    double besideRadius = 4D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
