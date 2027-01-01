package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Stealth leading Unarmed, first ability: an unseen bare hand hit is a chokehold. It strikes with Assassinate's
 * multiplier on a share of your Unarmed fist damage, and makes no sound, so a Shadowmeld veil you wore is put back.
 */
public final class SilentChokehold extends PairAbility<SilentChokehold.Config> {
  private static final double CHOKE_MASS = 60D;
  private static final int CHOKE_TICKS = 12;

  public SilentChokehold(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fistShareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || (combat.mainHand() != null && !combat.mainHand().isEmpty())
        || !StealthKit.unseenBy(combat.attacker(), combat.target())) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    double fist = player.attributeValue(Attributes.ATTACK_DAMAGE);
    double choke = fist * byLevel(getConfig().fistShareByLevel, use.level()) * getConfig().assassinateMultiplier;
    if (choke <= e.damage()) {
      return Outcome.MISSED;
    }
    e.setDamage(choke);
    if (use.target() != null && HoldPort.current().available()) {
      HoldPort.current().begin(player, use.target(), HoldSpec.builder(CHOKE_MASS).breakFree(HoldSpec.BreakFree.BY_MASS)
          .maxTicks(CHOKE_TICKS).build()).ifPresent((Hold hold) ->
          AdaptApi.scheduler().runEntity(player, () -> {
            if (hold.active()) {
              hold.drop();
            }
          }, CHOKE_TICKS));
    }
    boolean veiled = StealthFx.veiled(player);
    if (veiled && player.isSneaking()) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline() && player.isSneaking()) {
          StealthVeil.veil(player);
        }
      }, 1);
    }
    cue(use.target() == null ? player.location() : use.target().location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("veil_enter")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .burst(Particles.SMOKE, 1, 0.08D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An unseen bare hand hit strikes with Assassinate's multiplier on your fist damage, silently.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your fist damage the chokehold multiplies at levels 1, 2 and 3.", impact = "Higher values choke harder.")
    double[] fistShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Assassinate's damage multiplier the chokehold borrows.", impact = "Higher values make every chokehold hit harder.")
    double assassinateMultiplier = 2D;
  }
}
