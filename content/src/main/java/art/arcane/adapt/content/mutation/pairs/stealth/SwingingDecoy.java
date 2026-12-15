package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Stealth leading Unarmed, second ability: while your hands are free, a hunter striking your Shadow Decoy takes a
 * share of your fist damage, Unarmed Power included.
 */
public final class SwingingDecoy extends PairAbility<SwingingDecoy.Config> {
  public SwingingDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fistShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    StealthKit.DecoyHit hit = StealthKit.decoyHit(e);
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || ItemKinds.isTool(hit.owner().inventory().mainHand())) {
      return;
    }
    if (fire(hit.owner(), hit.attacker(), hit.decoy().location(), false)) {
      StealthKit.swingBack(hit, Hand.MAIN_HAND);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    if (use.target() == null || !canDamageTarget(owner, use.target())) {
      return Outcome.MISSED;
    }
    double fist = owner.attributeValue(Attributes.ATTACK_DAMAGE);
    use.target().damage(fist * byLevel(getConfig().fistShareByLevel, use.level()), owner);
    cue(use.target().location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("decoy_counter")), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.4F, 1.15F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A hunter striking your decoy takes a share of your fist damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your fist damage dealt back at levels 1, 2 and 3.", impact = "Higher values punish hunters harder.")
    double[] fistShareByLevel = {0.25D, 0.4D, 0.5D};

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
