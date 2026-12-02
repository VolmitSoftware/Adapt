package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Axes leading Blocking, first ability: with a shield in the off hand every axe hit adds a Counter Guard stack, and a
 * Ground Smash spends them all for extra damage on every creature it launches.
 */
public final class AxeAndBoard extends PairAbility<AxeAndBoard.Config> {
  private final SmashLanding landing = new SmashLanding(this);

  public AxeAndBoard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
  }

  @Override
  public void unregister() {
    landing.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerStackByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null && BlockingShields.isShield(hit.attacker().inventory().offHand())) {
      GuardStacks.add(hit.attacker(), byLevel(getConfig().capByLevel, hit.level()));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    SmashLanding.Smash smash = landing.lands(e, getActiveLevel(player));
    if (smash != null && (GuardStacks.held(player) <= 0 || !fire(player, null, player.location(), false, smash))) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SmashLanding.Smash smash = context(SmashLanding.Smash.class);
    int stacks = GuardStacks.spend(use.player());
    if (smash == null || stacks <= 0) {
      return Outcome.MISSED;
    }
    landing.smash(use.player(), use.center(), smash.harder(stacks * byLevel(getConfig().damagePerStackByLevel, use.level())),
        (ShockSpec ring) -> new ShockSpec(ring.radius(), ring.strength() * (1D + 0.35D * stacks), ring.travelTicks(),
            ring.cause(), ring.direction(), ring.coneDegrees()));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Axe hits with a shield in the off hand build Counter Guard stacks that a Ground Smash spends as damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Counter Guard stacks at levels 1, 2 and 3.", impact = "Higher values store more for the smash.")
    int[] capByLevel = {3, 4, 5};
    @ConfigDoc(value = "Damage each spent stack adds to every launched creature at levels 1, 2 and 3.", impact = "Higher values make the smash hit harder.")
    double[] damagePerStackByLevel = {1D, 1.5D, 2D};
  }
}
