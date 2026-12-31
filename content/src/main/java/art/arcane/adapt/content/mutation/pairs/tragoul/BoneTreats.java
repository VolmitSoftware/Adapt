package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** TragOul leading Taming, second ability: a bone Marrow Armor spends goes to your nearest wolf, which heals. */
public final class BoneTreats extends PairAbility<BoneTreats.Config> {
  private static final Id WOLF = Id.minecraft("wolf");
  private static final Id BONE = Id.minecraft("bone");

  private final MarrowSpends spends = new MarrowSpends();

  public BoneTreats(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("beef"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 1), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && MarrowSpends.level(player) > 0) {
      spends.before(player, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && spends.after(player, e) > 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef wolf = nearestWolf(player);
    if (wolf == null) {
      return Outcome.MISSED;
    }
    double missing = wolf.maxHealth() - wolf.health();
    wolf.setHealth(wolf.health() + Math.min(missing, byLevel(getConfig().healByLevel, use.level())));
    TragoulCues.flyIn(AdaptApi.platform().host().items().create(BONE), player.location().add(0D, 1.2D, 0D), wolf);
    TragoulCues.play(this, wolf.location().add(0D, wolf.height() * 0.8D, 0D), TragOulDeclarations.CUE_BONE_TREAT,
        FxArgs.builder().vector("direction", wolf.location().direction()).build(), FxPriority.GAMEPLAY, player,
        (FxEmitter fx) -> fx
            .burst(Particles.HEART, 3, 0.3D)
            .sound(Sounds.ENTITY_WOLF_PANT, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  private @Nullable LivingRef nearestWolf(PlayerRef player) {
    double reach = getConfig().reach;
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (!(entity instanceof LivingRef wolf) || !WOLF.equals(wolf.type()) || wolf.isDead()
          || !player.uuid().equals(wolf.tameOwner()) || wolf.health() >= wolf.maxHealth()) {
        continue;
      }
      double distance = wolf.location().distanceSquared(player.location());
      if (distance < best) {
        best = distance;
        nearest = wolf;
      }
    }
    return nearest;
  }

  @ConfigDescription("A bone Marrow Armor spends heals your nearest hurt wolf.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health the wolf gets back at levels 1, 2 and 3.", impact = "Higher values keep wolves healthier.")
    double[] healByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Blocks around you a wolf can be to get the bone.", impact = "Higher values reach wolves farther off.")
    double reach = 16D;
  }
}
