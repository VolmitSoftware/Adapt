package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/** Swords leading Blocking, second ability: the riposte hit throws back the other mobs around you, as Bulwark Bash does. */
public final class RiposteBash extends PairAbility<RiposteBash.Config> {
  public RiposteBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = Ripostes.riposteHit(this, e);
    if (combat != null) {
      fire(combat.attacker(), combat.target(), combat.attacker().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef struck = use.target();
    int shoved = 0;
    for (LivingRef other : SwordsKit.around(player, player.location(), byLevel(getConfig().radiusByLevel, use.level()))) {
      if (shoved >= getConfig().maxTargets) {
        break;
      }
      if ((struck != null && other.uuid().equals(struck.uuid())) || other instanceof PlayerRef
          || player.uuid().equals(other.tameOwner()) || !canDamageTarget(player, other)) {
        continue;
      }
      BlockingBash.impact(other, player.location(), player.location().direction(), getConfig().knockback,
          getConfig().upwardKnockback, getConfig().stunTicks, 0);
      shoved++;
    }
    if (shoved <= 0) {
      return Outcome.MISSED;
    }
    if (!FidelityKit.shock(player.location(), byLevel(getConfig().radiusByLevel, use.level()), 0.8D, 6, player)) {
      GearRigs.shock(this, player.location(), 0.4D, byLevel(getConfig().radiusByLevel, use.level()), GearRigs.ground(player.location(), GearRigs.DUST),
          9, FxKind.AESTHETIC, player, GearRigs.EVERYONE);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("The riposte hit throws back the other mobs around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you the shove reaches at levels 1, 2 and 3.", impact = "Higher values throw back mobs farther away.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Horizontal push of the shove.", impact = "Higher values throw mobs farther.")
    double knockback = 0.9D;
    @ConfigDoc(value = "Upward push of the shove.", impact = "Higher values lift mobs more.")
    double upwardKnockback = 0.3D;
    @ConfigDoc(value = "Ticks of Slowness I on each shoved mob.", impact = "Higher values stun them longer.")
    int stunTicks = 20;
    @ConfigDoc(value = "Most mobs one shove throws back.", impact = "Higher values handle bigger crowds at more cost.")
    int maxTargets = 8;
  }
}
