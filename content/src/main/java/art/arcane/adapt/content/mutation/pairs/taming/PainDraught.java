package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;

/** Taming leading Brewing, second ability: Shared Pain hurts a pet less while it carries a helpful effect. */
public final class PainDraught extends PairAbility<PainDraught.Config> {
  private static final Rgb DRAUGHT = Rgb.of(0x7FD36B);
  private final SharedPainWatch watch = new SharedPainWatch();

  public PainDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    requires(BloodBond.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef owner && getActiveLevel(owner) > 0) {
      watch.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef owner)) {
      return;
    }
    Map<LivingRef, Double> losses = watch.after(e);
    if (!losses.isEmpty() && !e.isCancelled()) {
      fire(owner, null, owner.location(), false, new Losses(losses));
    }
  }

  private record Losses(Map<LivingRef, Double> byPet) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Losses losses = context(Losses.class);
    if (losses == null) {
      return Outcome.MISSED;
    }
    double cut = byLevel(getConfig().cutByLevel, use.level());
    int eased = 0;
    for (Map.Entry<LivingRef, Double> loss : losses.byPet().entrySet()) {
      LivingRef pet = loss.getKey();
      if (helped(pet)) {
        pet.heal(loss.getValue() * cut);
        GuardFx.tether(this, use.player(), pet, TamingDeclarations.CUE_TETHER, DRAUGHT, use.player(), (FxEmitter none) -> {
        });
        eased++;
      }
    }
    return eased > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean helped(LivingRef pet) {
    for (EffectInstance effect : pet.effects()) {
      if (AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.BENEFICIAL) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Shared Pain hurts pets less while they carry a helpful effect.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the shared damage taken off a helped pet at levels 1, 2 and 3.", impact = "Higher values spare buffed pets more.")
    double[] cutByLevel = {0.2D, 0.35D, 0.5D};
  }
}
