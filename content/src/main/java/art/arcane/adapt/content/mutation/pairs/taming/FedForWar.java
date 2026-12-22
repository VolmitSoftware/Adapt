package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Herbalism, third ability: every meal you eat heals the pets near you by twice its hunger value and
 * gives them Strength and Speed.
 */
public final class FedForWar extends PairAbility<FedForWar.Config> {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");
  private static final int PRUNE_AT = 512;

  private final Map<UUID, Long> fedAt = new ConcurrentHashMap<>();

  public FedForWar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carrot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().healMultiplier, 1), 1);
    statLore(v, byLevel(getConfig().strengthByLevel, level) + 1, 2);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50L, 0), 3);
    statLore(v, Format.duration(byLevel(getConfig().petGapMillisByLevel, level), 0), 4);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    fedAt.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef owner = e.player();
    if (!e.isCancelled() && getActiveLevel(owner) > 0 && requirementsMet(owner)
        && HerbalismHungryHippo.isFood(e.item().type())) {
      fire(owner, null, owner.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    PlayerRef owner = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    Id food = e.item().type();
    double heal = HerbalismHungryHippo.nutrition(food) * getConfig().healMultiplier;
    long now = System.currentTimeMillis();
    long gap = byLevel(getConfig().petGapMillisByLevel, use.level());
    int fed = 0;
    for (LivingRef pet : TamePets.near(owner, getConfig().radius)) {
      Long last = fedAt.get(pet.uuid());
      if (!pet.isValid() || pet.isDead() || (last != null && now - last < gap)) {
        continue;
      }
      fedAt.put(pet.uuid(), now);
      feed(owner, pet, food, heal, use.level());
      fed++;
    }
    if (fedAt.size() > PRUNE_AT) {
      fedAt.values().removeIf((Long at) -> now - at > gap);
    }
    return fed > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  private void feed(PlayerRef owner, LivingRef pet, Id food, double heal, int level) {
    pet.heal(heal);
    int ticks = (int) byLevel(getConfig().durationTicksByLevel, level);
    refresh(pet, STRENGTH, ticks, byLevel(getConfig().strengthByLevel, level));
    refresh(pet, SPEED, ticks, getConfig().speedAmplifier);
    Loc at = pet.location().add(0D, pet.height() * 0.5D, 0D);
    cue(at, new FxCue(TamingDeclarations.CUE_FED_FOR_WAR, FxArgs.builder().id("item", food)
            .vector("from", owner.location().add(0D, getConfig().mouthHeight, 0D).position()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> {
          fallback.burst(Particles.HAPPY_VILLAGER, 3, 0.3D);
          fallback.sound(Sounds.ENTITY_GENERIC_EAT, 0.4F, 1.2F);
        });
  }

  /** Gives the effect, or lengthens the one the pet has; a stronger effect already on it stays. */
  private static void refresh(LivingRef pet, Id type, int ticks, int amplifier) {
    EffectInstance active = pet.effect(type);
    if (active != null && (active.amplifier() > amplifier
        || (active.amplifier() == amplifier && active.durationTicks() >= ticks))) {
      return;
    }
    pet.removeEffect(type);
    pet.addEffect(EffectInstance.of(type, ticks, amplifier));
  }

  @ConfigDescription("Food you eat heals the pets near you and gives them Strength and Speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health a pet gets per point of the food's hunger value.", impact = "Higher values heal pets more per meal.")
    double healMultiplier = 2D;
    @ConfigDoc(value = "Strength amplifier at levels 1, 2 and 3; 0 is Strength I, 1 is Strength II.", impact = "Higher values hit harder.")
    int[] strengthByLevel = {0, 1, 1};
    @ConfigDoc(value = "Amplifier of the Speed effect; 0 is Speed I.", impact = "Higher values run faster.")
    int speedAmplifier = 0;
    @ConfigDoc(value = "How long the effects last at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the pack buffed longer.")
    int[] durationTicksByLevel = {400, 600, 900};
    @ConfigDoc(value = "Time before the same pet is fed again, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let quick meals feed pets more often.")
    long[] petGapMillisByLevel = {10_000L, 8_000L, 6_000L};
    @ConfigDoc(value = "Farthest a pet can be from you when you eat, in blocks.", impact = "Higher values feed pets farther away.")
    double radius = 24D;
    @ConfigDoc(value = "Height above your feet the crumbs start from, in blocks.", impact = "Changes only where the crumbs leave you.")
    double mouthHeight = 1.4D;
  }
}
