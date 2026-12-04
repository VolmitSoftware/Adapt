package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.golemancy.GolemIronFrame;
import art.arcane.adapt.content.adaptation.taming.TamingMountedTactics;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;

/**
 * Taming leading Golemancy, second ability: click one of your iron golems with a saddle to ride it. It walks where you
 * look, slower than a horse; Mounted Tactics' bonus applies from its back, and it fights what you hit.
 */
public final class IronSteed extends PairAbility<IronSteed.Config> {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final Id SADDLE = Id.minecraft("saddle");

  public IronSteed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
    requires(GolemIronFrame.ID);
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedShareByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !SADDLE.equals(player.inventory().mainHand().type()) || !(e.clicked() instanceof MobRef golem)
        || !owns(player, golem) || player.vehicle() != null || getActiveLevel(player) <= 0
        || PetEvents.level(GolemIronFrame.ID, player) <= 0) {
      return;
    }
    e.setCancelled(true);
    golem.addPassenger(player);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.vehicle() instanceof MobRef golem && IRON_GOLEM.equals(golem.type())) {
        AdaptApi.scheduler().runEntity(golem, () -> fire(player, null, golem.location(), false, golem));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef rider)
        || !(rider.vehicle() instanceof MobRef golem) || !IRON_GOLEM.equals(golem.type()) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(rider) <= 0 || !owns(rider, golem)) {
      return;
    }
    if (PetEvents.level(TamingMountedTactics.ID, rider) > 0) {
      e.setDamage(e.damage() * (1D + getConfig().mountedBonus));
    }
    if (target != golem) {
      long until = System.currentTimeMillis() + getConfig().fightMillis;
      GolemancyRuntime.brain(golem).ifPresent((GolemBrain brain) -> brain.command(target, until));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef golem = context(MobRef.class);
    PlayerRef rider = use.player();
    if (golem == null || !owns(rider, golem)) {
      return Outcome.MISSED;
    }
    GuardFx.layer(golem, LayerSpec.of(TamingDeclarations.LAYER_SADDLE));
    if (GuardFx.grant(rider, TamingDeclarations.KERNEL_STEED, use.level())) {
      return Outcome.MISSED;
    }
    Vec3 look = rider.location().direction().withY(0);
    if (look.lengthSquared() < 1.0E-4D || rider.isSneaking()) {
      golem.stopPathing();
      return Outcome.MISSED;
    }
    Vec3 ahead = look.normalize().multiply(getConfig().stride);
    Loc goal = golem.location().add(ahead.x(), 0D, ahead.z());
    golem.pathTo(goal, getConfig().horseSpeed * byLevel(getConfig().speedShareByLevel, use.level()));
    return Outcome.MISSED;
  }

  private static boolean owns(PlayerRef player, MobRef golem) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    return IRON_GOLEM.equals(golem.type()) && registry.isPresent()
        && registry.get().ownerOf(golem).map(player.uuid()::equals).orElse(false);
  }

  @ConfigDescription("Saddle your iron golem and ride it; it fights what you hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Walking speed as a share of a horse's at levels 1, 2 and 3.", impact = "Higher values ride faster.")
    double[] speedShareByLevel = {0.6D, 0.75D, 0.9D};
    @ConfigDoc(value = "A horse's walking speed in the golem's path speed units.", impact = "Higher values ride faster.")
    double horseSpeed = 1.6D;
    @ConfigDoc(value = "Blocks ahead of the golem it walks toward each step.", impact = "Higher values steer more smoothly.")
    double stride = 4D;
    @ConfigDoc(value = "Extra melee damage from the golem's back with Mounted Tactics. 0.15 is 15%.", impact = "Higher values hit harder mounted.")
    double mountedBonus = 0.15D;
    @ConfigDoc(value = "How long the golem fights what you hit, in milliseconds.", impact = "Higher values keep it on the target longer.")
    long fightMillis = 6_000L;
  }
}
