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
import art.arcane.adapt.content.adaptation.taming.TamingWildEmpathy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Seaborne, second ability: Wild Empathy also bonds axolotls with a bucket of tropical fish and turtles
 * with seagrass, and they follow you in water. They cannot be vanilla pets, so the bond lives in their data.
 */
public final class TideEmpathy extends PairAbility<TideEmpathy.Config> {
  private static final Id AXOLOTL = Id.minecraft("axolotl");
  private static final Id TURTLE = Id.minecraft("turtle");
  private static final Set<Id> TYPES = Set.of(AXOLOTL, TURTLE);
  private static final Map<Id, Id> FOODS = Map.of(AXOLOTL, Id.minecraft("tropical_fish_bucket"), TURTLE, Id.minecraft("seagrass"));

  public TideEmpathy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tropical_fish_bucket"));
    requires(TamingWildEmpathy.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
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
    Id food = FOODS.get(clicked.type());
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

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(e.clicked() instanceof MobRef creature)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    if (AXOLOTL.equals(creature.type())) {
      player.inventory().setMainHand(AdaptApi.platform().host().items().create(Id.minecraft("water_bucket"), 1));
    } else {
      spend(player);
    }
    if (ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      cue(creature.location().add(0, 0.5D, 0), new FxCue(TamingDeclarations.CUE_TIDE_REFUSE, FxArgs.EMPTY),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.burst(Particles.BUBBLE, 6, 0.3D));
      return Outcome.INSTANT;
    }
    BondedBeasts.bond(creature, player);
    creature.setPersistent(true);
    cue(creature.location().add(0, 0.5D, 0), new FxCue(TamingDeclarations.CUE_TIDE_BOND, FxArgs.EMPTY),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.HEART, 6, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Tropical fish bond axolotls and seagrass bonds turtles; they follow you in water.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance one feeding bonds the creature at levels 1, 2 and 3.", impact = "Higher values bond sooner.")
    double[] chanceByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Radius around you in which bonded creatures follow, in blocks.", impact = "Higher values keep farther creatures following.")
    double followRadius = 32D;
    @ConfigDoc(value = "Distance from you past which a bonded creature walks back, in blocks.", impact = "Lower values keep them closer.")
    double followGap = 6D;
    @ConfigDoc(value = "Walking speed of a following creature.", impact = "Higher values keep up better.")
    double followSpeed = 1.2D;
  }
}
