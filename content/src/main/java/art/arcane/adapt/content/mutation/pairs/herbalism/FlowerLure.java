package art.arcane.adapt.content.mutation.pairs.herbalism;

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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGoals;
import art.arcane.adapt.content.adaptation.taming.TamingWildEmpathy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Taming, third ability: holding a flower, wild animals nearby follow you, and with a flower in the
 * off hand Wild Empathy's instant tame gets a second chance.
 */
public final class FlowerLure extends PairAbility<FlowerLure.Config> {
  private static final int TEMPT_TICKS = 60;
  private static final double FOLLOW_GAP = 2.5D;

  public FlowerLure(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("poppy"));
    requires(TamingWildEmpathy.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, "+" + Format.pc(byLevel(getConfig().tameBonusByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> lure(player));
      }
    }
  }

  private void lure(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    boolean flower = HerbalismParts.holdsFlower(player);
    ItemRef feed = player.inventory().mainHand();
    if (!flower && feed.isEmpty()) {
      return;
    }
    double radius = byLevel(getConfig().radiusByLevel, level);
    AnimalOps animals = AdaptApi.platform().host().animals();
    int led = 0;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (led >= getConfig().maxAnimals) {
        break;
      }
      if (entity instanceof MobRef animal && entity.has(EntityTrait.ANIMAL) && !animal.isDead()
          && entity.tameOwner() == null && !animals.isTamed(entity)
          && (flower || animals.isBreedItem(animal, feed.type()))
          && animal.location().distance(player.location()) > FOLLOW_GAP
          && animal.location().distance(player.location()) <= radius) {
        if (!HerbalismGoals.go(animal, HerbalismGoals.TEMPT, () -> player.location(), 1.0D, FOLLOW_GAP,
            TEMPT_TICKS)) {
          animal.pathTo(player.location(), 1.0D);
        }
        led++;
      }
    }
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.hand() != Hand.MAIN_HAND || !(e.clicked() instanceof LivingRef target) || !target.has(EntityTrait.TAMEABLE)
        || getActiveLevel(player) <= 0 || !HerbalismParts.flower(player.inventory().offHand())
        || HerbalismParts.level(TamingWildEmpathy.ID, player) <= 0
        || target.tameOwner() != null || AdaptApi.platform().host().animals().isTamed(target)) {
      return;
    }
    ItemRef food = player.inventory().mainHand();
    TamingWildEmpathy empathy = PairAbility.owned(TamingWildEmpathy.ID, TamingWildEmpathy.class);
    if (food == null || food.isEmpty() || empathy == null || !empathy.isTameFood(target.type(), food.type())
        || empathy.tameChance(player, target.type()) <= 0D) {
      return;
    }
    if (fire(player, target, target.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (e == null || target == null
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().tameBonusByLevel, use.level())
        || !AdaptApi.platform().host().animals().tame(target, player)) {
      return Outcome.MISSED;
    }
    ItemRef food = player.inventory().mainHand();
    if (food != null && !food.isEmpty()) {
      player.inventory().removeSimilar(food, 1);
    }
    cue(target.location().add(0D, target.height(), 0D), new FxCue(Id.adapt("herbalism/flower_lure"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .burst(Particles.HEART, 4, 0.2D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A flower draws a herd of wild animals. Carry breeding food to lead only the animals that eat it. An off-hand flower gives Wild Empathy a second chance to tame, guaranteed at top rank.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach animals follow you from at levels 1, 2 and 3, in blocks.", impact = "Higher values lead animals from further off.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Chance of a second instant tame when Wild Empathy's own roll fails, at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values tame wild animals more easily.")
    double[] tameBonusByLevel = {0.25D, 0.5D, 1D};
    @ConfigDoc(value = "Most animals led at once.", impact = "Lower values keep each pass's work small.")
    int maxAnimals = 8;
  }
}
