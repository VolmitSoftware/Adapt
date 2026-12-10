package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.taming.TamingWildEmpathy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Nether, first ability: Wild Empathy works on hoglins with crimson fungus. A bonded hoglin follows you
 * and fights what hurts you or what you hit. Hoglins cannot be vanilla pets, so the bond lives in the hoglin's data.
 */
public final class HoglinTamer extends PairAbility<HoglinTamer.Config> {
  private static final Id HOGLIN = Id.minecraft("hoglin");
  private static final Id FUNGUS = Id.minecraft("crimson_fungus");
  private static final Set<Id> TYPES = Set.of(HOGLIN);

  public HoglinTamer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
    requires(TamingWildEmpathy.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().maxByLevel, level), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> BondedBeasts.follow(player,
            BondedBeasts.near(player, getConfig().followRadius, TYPES), getConfig().followGap, getConfig().followSpeed));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    EntityRef clicked = e.clicked();
    Id food = HOGLIN.equals(clicked.type()) ? FUNGUS : null;
    if (e.hand() != Hand.MAIN_HAND || food == null || !food.equals(player.inventory().mainHand().type())
        || !(clicked instanceof MobRef) || BondedBeasts.owner(clicked) != null || getActiveLevel(player) <= 0
        || PetEvents.level(TamingWildEmpathy.ID, player) <= 0) {
      return;
    }
    fire(player, null, clicked.location(), false, e);
  }

  /** Spends one of the food in the player's hand. */
  private static void spend(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    hand.setAmount(hand.amount() - 1);
    player.inventory().setMainHand(hand.amount() <= 0 ? AdaptApi.platform().host().items().empty() : hand);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    UUID owner = BondedBeasts.owner(e.entity());
    if (owner != null && e.target() != null && (owner.equals(e.target().uuid()) || owner.equals(e.target().tameOwner()))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    EntityRef source = e.damager() instanceof ProjectileRef shot && shot.shooter() != null ? shot.shooter() : e.damager();
    if (e.entity() instanceof PlayerRef hurt && source instanceof LivingRef attacker && attacker != hurt && getActiveLevel(hurt) > 0) {
      send(hurt, attacker);
    } else if (source instanceof PlayerRef hitter && e.entity() instanceof LivingRef struck && getActiveLevel(hitter) > 0
        && !hitter.uuid().equals(BondedBeasts.owner(struck))) {
      send(hitter, struck);
    }
  }

  private void send(PlayerRef owner, LivingRef target) {
    if (target instanceof PlayerRef || PetEvents.ownedBy(target, owner)) {
      return;
    }
    BondedBeasts.defend(owner, target, BondedBeasts.near(owner, getConfig().followRadius, TYPES));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(e.clicked() instanceof MobRef hoglin)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    if (BondedBeasts.near(player, getConfig().countRadius, TYPES).size() >= byLevel(getConfig().maxByLevel, use.level())) {
      return Outcome.MISSED;
    }
    spend(player);
    if (ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      cue(hoglin.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_HOGLIN_REFUSE,
              FxArgs.builder().vector("direction", hoglin.location().direction()).build()),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.burst(Particles.SMOKE, 6, 0.3D));
      return Outcome.INSTANT;
    }
    BondedBeasts.bond(hoglin, player);
    LoseTarget.drop(hoglin);
    hoglin.setPersistent(true);
    cue(hoglin.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_HOGLIN_BOND, FxArgs.EMPTY),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.HEART, 6, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Crimson fungus bonds hoglins to you; they follow and fight for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance one fungus bonds the hoglin at levels 1, 2 and 3.", impact = "Higher values bond sooner.")
    double[] chanceByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Most bonded hoglins near you at levels 1, 2 and 3.", impact = "Higher values allow a bigger herd.")
    int[] maxByLevel = {1, 2, 3};
    @ConfigDoc(value = "Radius in which your bonded hoglins are counted, in blocks.", impact = "Higher values count farther hoglins.")
    double countRadius = 64D;
    @ConfigDoc(value = "Radius around you in which bonded creatures follow, in blocks.", impact = "Higher values keep farther creatures following.")
    double followRadius = 32D;
    @ConfigDoc(value = "Distance from you past which a bonded creature walks back, in blocks.", impact = "Lower values keep them closer.")
    double followGap = 6D;
    @ConfigDoc(value = "Walking speed of a following creature.", impact = "Higher values keep up better.")
    double followSpeed = 1.2D;
  }
}
