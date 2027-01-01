package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Herbalism leading Ranged, third ability: an arrow Hungry Shield takes into your food can land in your inventory. */
public final class FedQuiver extends PairAbility<FedQuiver.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));
  private final HerbalismG3Parts.Absorbs absorbs = new HerbalismG3Parts.Absorbs();

  public FedQuiver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    requires(HerbalismHungryShield.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void before(EntityDamageEvent e) {
    if (e instanceof EntityDamageByEntityEvent hit && hit.damager() instanceof ProjectileRef arrow
        && ARROWS.contains(arrow.type()) && e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0
        && HerbalismParts.level(HerbalismHungryShield.ID, player) > 0) {
      absorbs.before(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent hit) || !(hit.damager() instanceof ProjectileRef arrow)
        || !(e.entity() instanceof PlayerRef player) || absorbs.absorbed(player, e) <= 0D) {
      return;
    }
    fire(player, null, player.location(), false, arrow);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    absorbs.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = context(ProjectileRef.class);
    PlayerRef player = use.player();
    if (arrow == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef item = arrow.item();
    ItemRef caught = item == null || item.isEmpty() ? AdaptApi.platform().host().items().create(arrow.type(), 1) : item.copyWithAmount(1);
    boolean flown = ExcavationFidelity.flyIn(caught, arrow.location(), player, Sounds.ENTITY_ITEM_PICKUP);
    for (ItemRef rest : player.inventory().addItem(caught)) {
      player.world().dropItem(player.location().position(), rest);
    }
    arrow.remove();
    if (!flown) {
      fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_ITEM_PICKUP, 0.5F, 1.4F);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Arrows Hungry Shield takes into your food can drop into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the arrow is caught at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values refill your quiver from enemy archers more often.")
    double[] chanceByLevel = {0.5D, 0.75D, 1D};
  }
}
