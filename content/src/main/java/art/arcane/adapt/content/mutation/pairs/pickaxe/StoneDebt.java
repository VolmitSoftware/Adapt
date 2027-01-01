package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Pickaxes leading Chronos, second ability: while Stone Skin stacks are up, a further share of each hit is deferred
 * and paid back in small pulses that never take the last heart.
 */
public final class StoneDebt extends PairAbility<StoneDebt.Config> {
  private static final Id BORROWED_TIME = Id.adapt("chronos/borrowed_time");

  public StoneDebt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tuff"));
    requires(PickaxeSignals.STONE_SKIN, BORROWED_TIME);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().deferByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || e.damage() < getConfig().minimumDamage
        || getActiveLevel(player) <= 0 || PickaxeSignals.stoneSkinStacks(player) <= 0
        || PickaxeSignals.active(BORROWED_TIME, player) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double deferred = e.damage() * byLevel(getConfig().deferByLevel, use.level());
    if (deferred <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() - deferred);
    PlayerRef player = use.player();
    int pulses = Math.max(1, getConfig().pulses);
    double share = deferred / pulses;
    for (int pulse = 1; pulse <= pulses; pulse++) {
      AdaptApi.scheduler().runEntity(player, () -> pay(player, share), pulse * 20L);
    }
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_STONE_FLAKES, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, player,
        () -> fx(player.location().add(0, 1, 0), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
        .particle(Particles.SOUL, 3, 0, 0.2D, 0, 0.2D, 0.01D));
    return Outcome.lasting(player, pulses * 20);
  }

  private static void pay(PlayerRef player, double share) {
    if (!player.isOnline() || player.isDead()) {
      return;
    }
    double health = player.health();
    if (health > 1D) {
      player.setHealth(Math.max(1D, health - share));
      player.syncHealthMetadata();
    }
  }

  @ConfigDescription("Stone Skin stacks let Borrowed Time defer a bigger share of each hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra share of each hit deferred at levels 1, 2 and 3.", impact = "Higher values push more damage into the payback.")
    double[] deferByLevel = {0.15D, 0.22D, 0.3D};
    @ConfigDoc(value = "One second pulses the deferred share is paid back over.", impact = "Higher values spread the payback thinner.")
    int pulses = 5;
    @ConfigDoc(value = "Smallest hit that is deferred.", impact = "Higher values leave small hits alone.")
    double minimumDamage = 1D;
  }
}
