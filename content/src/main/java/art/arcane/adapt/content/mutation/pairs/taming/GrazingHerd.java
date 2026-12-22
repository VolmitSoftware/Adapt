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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Herbalism, second ability: each Wildgrowth pulse ages the young animals in its reach and cuts the
 * breeding wait of the adults, and animals bred inside the aura can come as twins.
 */
public final class GrazingHerd extends PairAbility<GrazingHerd.Config> {
  private static final int TICKS_PER_SECOND = 20;
  /** The farmed-mob stamp MobOrigin keeps, so a twin pays no kill XP or drops from abilities. */
  private static final DataKey<Byte> FARMED = DataKey.adapt("xp-farmed-mob", DataCodecs.BYTE);

  /** Marks a fire as a Wildgrowth pulse, carrying the level the pulse ran at. */
  private record Pulse(int wildgrowthLevel) {
  }

  private Subscription pulseHook = Subscription.NONE;

  public GrazingHerd(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
    requires(Wildgrowth.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().ageSecondsByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().twinChanceByLevel, level), 0), 2);
    statLore(v, getConfig().herdCap, 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    pulseHook = Wildgrowth.onPulse((PlayerRef owner, Integer level) -> {
      if (getActiveLevel(owner) > 0 && requirementsMet(owner)) {
        fire(owner, null, owner.location(), false, new Pulse(level));
      }
    });
  }

  @Override
  public void unregister() {
    pulseHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityBreedEvent e) {
    if (!e.isCancelled() && e.breeder() instanceof PlayerRef owner && getActiveLevel(owner) > 0
        && requirementsMet(owner)) {
      fire(owner, null, e.child().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Wildgrowth wildgrowth = owned(Wildgrowth.ID, Wildgrowth.class);
    if (wildgrowth == null || !wildgrowth.isEnabled()) {
      return Outcome.MISSED;
    }
    EntityBreedEvent breed = context(EntityBreedEvent.class);
    if (breed != null) {
      return twin(use.player(), use.level(), wildgrowth, breed) ? Outcome.QUIET : Outcome.MISSED;
    }
    Pulse pulse = context(Pulse.class);
    return pulse != null && graze(use.player(), use.level(), wildgrowth.getRadius(pulse.wildgrowthLevel()))
        ? Outcome.QUIET : Outcome.MISSED;
  }

  /** Ages the animals in {@code radius} of {@code owner}; false when none changed or the herd is at its cap. */
  private boolean graze(PlayerRef owner, int level, double radius) {
    List<LivingRef> animals = animalsNear(owner, Math.max(radius, getConfig().herdRadius));
    if (crowded(owner, animals)) {
      return false;
    }
    AnimalOps ops = AdaptApi.platform().host().animals();
    int ticks = (int) Math.round(byLevel(getConfig().ageSecondsByLevel, level) * TICKS_PER_SECOND);
    int touched = 0;
    for (LivingRef animal : animals) {
      if (!reaches(owner, animal, radius) || !mayTouch(owner, animal) || !shift(ops, animal, ticks)) {
        continue;
      }
      if (touched++ < getConfig().cueCap) {
        cue(owner, animal, "age");
      }
    }
    return touched > 0;
  }

  /** Moves a baby toward adulthood or an adult toward ready to breed by {@code ticks}; false when it was neither. */
  private static boolean shift(AnimalOps ops, LivingRef animal, int ticks) {
    int age = ops.age(animal);
    if (age < 0) {
      ops.setAge(animal, Math.min(0, age + ticks));
      return true;
    }
    if (age > 0) {
      ops.setAge(animal, Math.max(0, age - ticks));
      return true;
    }
    return false;
  }

  /** Spawns a second baby beside a bred one, inside the aura and under the herd cap, at the level's chance. */
  private boolean twin(PlayerRef owner, int level, Wildgrowth wildgrowth, EntityBreedEvent breed) {
    int wildLevel = wildgrowth.getActiveLevel(owner);
    LivingRef child = breed.child();
    double radius = wildgrowth.getRadius(wildLevel);
    if (!wildgrowth.active(owner) || !reaches(owner, child, radius) || !canInteract(owner, child.location())
        || !mayTouch(owner, breed.mother()) || !mayTouch(owner, breed.father())
        || crowded(owner, animalsNear(owner, getConfig().herdRadius))
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().twinChanceByLevel, level)) {
      return false;
    }
    Loc at = child.location();
    EntityRef spawned = at.world().spawn(child.type(), at, (EntityRef entity) -> entity.data().set(FARMED, (byte) 1));
    if (!(spawned instanceof LivingRef twin)) {
      if (spawned != null) {
        spawned.remove();
      }
      return false;
    }
    AdaptApi.platform().host().animals().setAge(twin, getConfig().babyAgeTicks);
    cue(owner, twin, "twin");
    return true;
  }

  /** Whether {@code animals} hold the cap or more within the herd radius of {@code owner}. */
  private boolean crowded(PlayerRef owner, List<LivingRef> animals) {
    int herd = 0;
    double reach = getConfig().herdRadius * getConfig().herdRadius;
    for (LivingRef animal : animals) {
      if (animal.location().distanceSquared(owner.location()) <= reach && ++herd >= getConfig().herdCap) {
        return true;
      }
    }
    return false;
  }

  private List<LivingRef> animalsNear(PlayerRef owner, double radius) {
    List<LivingRef> animals = new ArrayList<>();
    for (EntityRef entity : owner.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof LivingRef living && living.has(EntityTrait.ANIMAL) && !living.has(EntityTrait.ENEMY)
          && living.isValid() && !living.isDead()) {
        animals.add(living);
      }
    }
    return animals;
  }

  private static boolean reaches(PlayerRef owner, LivingRef animal, double radius) {
    return animal.location().sameWorld(owner.location())
        && animal.location().distanceSquared(owner.location()) <= radius * radius;
  }

  /** Untamed animals you may interact with at their spot, and your own tamed ones; never another player's. */
  private boolean mayTouch(PlayerRef owner, LivingRef animal) {
    boolean tamed = AdaptApi.platform().host().animals().isTamed(animal);
    return tamed ? TamePets.isOwnedPet(animal, owner.uuid()) : canInteract(owner, animal.location());
  }

  private void cue(PlayerRef owner, LivingRef animal, String kind) {
    cue(animal.location().add(0D, animal.height() * 0.5D, 0D), new FxCue(TamingDeclarations.CUE_GRAZING_HERD,
            FxArgs.builder().text("kind", kind).number("tall", animal.height()).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> {
          fallback.burst(Particles.HAPPY_VILLAGER, "twin".equals(kind) ? 5 : 2, 0.4D);
        });
  }

  @ConfigDescription("Wildgrowth pulses age young animals and shorten breeding waits; animals bred in the aura can come as twins.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds each pulse ages a baby and takes off an adult's breeding wait, at levels 1, 2 and 3.", impact = "Higher values grow herds faster.")
    double[] ageSecondsByLevel = {20D, 40D, 60D};
    @ConfigDoc(value = "Chance an animal bred inside your aura comes with a twin, at levels 1, 2 and 3.", impact = "Higher values breed bigger litters.")
    double[] twinChanceByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Animals within the herd radius at which the ability stops working.", impact = "Lower values keep farms smaller.")
    int herdCap = 24;
    @ConfigDoc(value = "Radius around you in which animals count toward the herd cap, in blocks.", impact = "Higher values count a wider herd.")
    double herdRadius = 16D;
    @ConfigDoc(value = "Age a twin is born with, in ticks; negative is a baby.", impact = "Closer to zero means a shorter childhood.")
    int babyAgeTicks = -24000;
    @ConfigDoc(value = "Most animals that show the growth cue per pulse.", impact = "Higher values draw more at once in a large herd.")
    int cueCap = 8;
  }
}
