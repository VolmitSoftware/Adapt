package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Unarmed leading Taming, third ability: Second Wind from a bare-hand kill also heals your pets nearby. */
public final class PackSecondWind extends PairAbility<PackSecondWind.Config> {
  public PackSecondWind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
    requires(UnarmedSecondWind.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef player = victim instanceof PlayerRef ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (player != null && UnarmedKit.bareHanded(player) && getActiveLevel(player) > 0
        && UnarmedKit.learned(UnarmedSecondWind.ID, player) > 0) {
      fire(player, null, victim.location(), Mutations.farmed(player, victim));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double heal = byLevel(getConfig().healByLevel, use.level());
    int healed = 0;
    for (LivingRef pet : UnarmedKit.pets(player, player.location(), getConfig().petRadius, UnarmedKit.MAX_CREATURES)) {
      if (pet.health() < pet.maxHealth()) {
        pet.heal(heal);
        Loc at = pet.location().add(0D, 1D, 0D);
        Loc from = player.location().add(0D, 1D, 0D);
        cue(at, new FxCue(UnarmedDeclarations.cue("pack_second_wind"), FxArgs.builder().number("dx", from.x() - at.x())
                .number("dy", from.y() - at.y()).number("dz", from.z() - at.z()).build()),
            FxPriority.TRANSITION, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx.particle(Particles.HEART, 3, 0.2D, 0.2D, 0.2D, 0D, 0D));
        healed++;
      }
    }
    return healed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Second Wind from a bare-hand kill also heals your pets nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health each pet gets back at levels 1, 2 and 3.", impact = "Higher values keep the pack fighting.")
    double[] healByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Blocks around you pets must be to be healed.", impact = "Higher values heal pets farther away.")
    double petRadius = 8D;
  }
}
