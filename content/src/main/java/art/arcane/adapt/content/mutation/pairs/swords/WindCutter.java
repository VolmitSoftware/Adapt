package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMoonJump;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/**
 * Swords leading Kinetics, third ability: a sword swing at the top of a Moon Jump throws a gust, a small Windburst that
 * pushes the creatures around you away.
 */
public final class WindCutter extends PairAbility<WindCutter.Config> {
  public WindCutter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
    requires(KineticsMoonJump.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pushBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if ((e.action() == InteractAction.LEFT_CLICK_AIR || e.action() == InteractAction.LEFT_CLICK_BLOCK)
        && e.hand() == Hand.MAIN_HAND && SwordsKit.isSword(e.item())) {
      swing(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof PlayerRef attacker && getActiveLevel(attacker) > 0
        && resolveMeleeContext(e, ItemKinds::isSword) != null) {
      swing(attacker);
    }
  }

  private void swing(PlayerRef player) {
    if (getActiveLevel(player) > 0 && !player.isOnGround() && !player.isFlying()
        && Math.abs(player.velocity().y()) <= getConfig().apexSpeed && SwordsKit.level(player, KineticsMoonJump.ID) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double speed = byLevel(getConfig().pushBlocksByLevel, use.level()) * getConfig().speedPerBlock;
    Vec3 from = player.location().position();
    int pushed = 0;
    for (LivingRef mob : SwordsKit.around(player, player.location(), getConfig().radius)) {
      if (pushed >= getConfig().maxPushed || !canDamageTarget(player, mob)) {
        continue;
      }
      Vec3 away = mob.location().position().subtract(from).withY(0D);
      Vec3 direction = away.lengthSquared() < 1.0E-6D ? LungeHelpers.facing(player) : away.normalize();
      mob.setVelocity(direction.multiply(speed).withY(getConfig().lift));
      pushed++;
    }
    if (pushed == 0) {
      return Outcome.MISSED;
    }
    if (!FidelityKit.shock(player.location(), getConfig().radius, 0.5D, 6, player)) {
      GearRigs.slash(this, player.location().add(0D, 0.8D, 0D), Vec3.UP, player.location().direction(), getConfig().radius, 300D, 200D, GearRigs.CLOUD,
          8, FxKind.AESTHETIC, player, GearRigs.EVERYONE);
      fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .sound(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.8F, 1.2F);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A sword swing at the top of a Moon Jump throws a gust that pushes creatures away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the gust pushes creatures at levels 1, 2 and 3.", impact = "Higher values throw creatures farther.")
    double[] pushBlocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Push speed per block of push.", impact = "Higher values throw harder for the same distance.")
    double speedPerBlock = 0.3D;
    @ConfigDoc(value = "Upward speed of the push.", impact = "Higher values lift creatures off their feet.")
    double lift = 0.3D;
    @ConfigDoc(value = "Blocks around you the gust reaches.", impact = "Higher values push a wider ring.")
    double radius = 4D;
    @ConfigDoc(value = "Most vertical speed that still counts as the top of the jump.", impact = "Higher values widen the moment the gust can be thrown.")
    double apexSpeed = 0.12D;
    @ConfigDoc(value = "Most creatures one gust pushes.", impact = "Higher values push bigger crowds.")
    int maxPushed = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 8_000L, 8_000L};
    }
  }
}
