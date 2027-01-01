package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/** Unarmed leading Ranged, second ability: an arrow that flies at you from the front while your main hand is empty is caught. */
public final class ArrowCatch extends PairAbility<ArrowCatch.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));

  public ArrowCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cooldownMillis(level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef arrow)
        || !ARROWS.contains(arrow.type()) || ItemKinds.isItem(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || !RangedProjectiles.catchable(arrow) || !fromFront(player, arrow)) {
      return;
    }
    boolean farmedShooter = arrow.shooter() instanceof LivingRef shooter && Mutations.farmed(player, shooter);
    fire(player, arrow, arrow.location(), false, new Caught(e, arrow, farmedShooter));
  }

  private boolean fromFront(PlayerRef player, ProjectileRef arrow) {
    Vec3 flight = arrow.velocity();
    return flight.lengthSquared() > 1.0E-6D
        && player.location().direction().normalize().dot(flight.normalize().multiply(-1D)) >= getConfig().coneDot;
  }

  /** The hit the catch stops; a farmed mob's shot is stopped without giving its arrow. */
  private record Caught(EntityDamageByEntityEvent hit, ProjectileRef arrow, boolean farmedShooter) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Caught caught = context(Caught.class);
    if (caught == null || !RangedProjectiles.catchable(caught.arrow())) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = caught.arrow();
    PlayerRef player = use.player();
    caught.hit().setCancelled(true);
    if (!caught.farmedShooter()) {
      ItemRef item = arrow.item() == null || arrow.item().isEmpty()
          ? AdaptApi.platform().host().items().create(arrow.type(), 1) : arrow.item().copyWithAmount(1);
      UnarmedFx.flyIn(item, arrow.location(), player);
      for (ItemRef rest : player.inventory().addItem(item)) {
        player.world().dropItem(player.location().position(), rest);
      }
    }
    arrow.remove();
    cue(player, FxCue.of(UnarmedDeclarations.cue("catch")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(Sounds.ENTITY_ITEM_PICKUP, 0.8F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An arrow that flies at you from the front while your main hand is empty is caught bare-handed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Look dot the arrow's flight must come from to be caught.", impact = "Lower values catch arrows from farther off to the side.")
    double coneDot = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
