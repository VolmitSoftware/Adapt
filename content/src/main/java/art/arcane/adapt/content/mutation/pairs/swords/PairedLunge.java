package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Swords leading Golemancy, third ability: a Lunge Strike at a creature one of your golems is fighting has the golem
 * strike it in the same moment with its full attack.
 */
public final class PairedLunge extends PairAbility<PairedLunge.Config> {
  public PairedLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
    requires(SwordsLungeStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemRadiusByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null && SwordsKit.lunging(attacker)) {
      fire(attacker, combat.target(), combat.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int struck = 0;
    for (LivingRef golem : LungeHelpers.golems(player, target.location(), byLevel(getConfig().golemRadiusByLevel, use.level()))) {
      LivingRef fighting = LungeHelpers.fighting(golem);
      if (fighting == null || !fighting.uuid().equals(target.uuid()) || struck >= getConfig().maxGolems) {
        continue;
      }
      double attack = golem.hasAttribute(Attributes.ATTACK_DAMAGE) ? golem.attributeValue(Attributes.ATTACK_DAMAGE)
          : getConfig().fallbackAttack;
      golem.swingHand(Hand.MAIN_HAND);
      target.damage(attack, golem);
      struck++;
    }
    if (struck == 0) {
      return Outcome.MISSED;
    }
    cue(target.location().add(0D, 1D, 0D), new FxCue(SwordsPairCues.PAIRED_LUNGE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.CRIT, 12, 0.4D)
        .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Lunge Strike at a creature your golem fights has the golem strike it too.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the target your golems can be at levels 1, 2 and 3.", impact = "Higher values reach golems farther off.")
    double[] golemRadiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Most golems that strike with one lunge.", impact = "Higher values let a group of golems pile in.")
    int maxGolems = 3;
    @ConfigDoc(value = "Attack damage for a golem with no attack attribute.", impact = "Higher values make such golems hit harder.")
    double fallbackAttack = 7D;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6000L, 4000L};
    }
  }
}
