package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Tragoul, second ability: a pet that dies with Last Breath spent rises as one of your Skeletal Servants
 * for a short while, still fighting at your side.
 */
public final class BoneCollar extends PairAbility<BoneCollar.Config> {
  private static final Rgb COLLAR = Rgb.of(0xC0503A);
  private final Map<UUID, Long> rose = new ConcurrentHashMap<>();

  public BoneCollar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(BloodBond.ID, TragoulSkeletalServant.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().riseTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  public void unregister() {
    rose.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef pet = e.entity();
    if (e.platformCancelled() || !pet.has(EntityTrait.TAMEABLE) || pet.tameOwner() == null) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(pet.tameOwner());
    BloodBond bond = PetEvents.bloodBond();
    if (owner == null || !owner.isOnline() || getActiveLevel(owner) <= 0 || bond == null || !bond.saveSpent(owner, pet)
        || PetEvents.level(TragoulSkeletalServant.ID, owner) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    rose.values().removeIf((Long last) -> now - last >= getConfig().petGapMillis);
    if (!rose.containsKey(pet.uuid())) {
      fire(owner, null, pet.location(), false, pet);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    TragoulSkeletalServant servants = PairAbility.owned(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    PlayerRef owner = use.player();
    if (pet == null || servants == null) {
      return Outcome.MISSED;
    }
    MobRef servant = servants.raise(owner, pet.location(), Math.max(1, PetEvents.level(TragoulSkeletalServant.ID, owner)),
        byLevel(getConfig().riseTicksByLevel, use.level()));
    if (servant == null) {
      return Outcome.MISSED;
    }
    rose.put(pet.uuid(), System.currentTimeMillis());
    PetFx.collar(servant, COLLAR);
    GuardFx.cue(this, pet.location().add(0, 1, 0), TamingDeclarations.CUE_ASSEMBLE,
        FxArgs.builder().entity("servant", servant.uuid()).build(), FxPriority.TRANSITION, owner,
        (FxEmitter emitter) -> emitter.burst(Particles.SOUL, 12, 0.5D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A pet that dies with Last Breath spent rises as a Skeletal Servant for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the risen servant lasts at levels 1, 2 and 3.", impact = "Higher values keep it fighting longer.")
    int[] riseTicksByLevel = {600, 900, 1200};
    @ConfigDoc(value = "Time before the same pet can rise again, in milliseconds.", impact = "Lower values let it rise more often.")
    long petGapMillis = 600_000L;
  }
}
